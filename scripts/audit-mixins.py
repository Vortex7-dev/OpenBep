#!/usr/bin/env python3
"""Audits every mixin of every OpenBep version module against the real game jars.

For each module (v1_21_11, v1_21_8, ...) this resolves the effective source tree
(src/common/<track> plus the module overrides, minus exclude.txt), extracts each
@Mixin target and every @At/method= member reference, and checks that the target
class and member exist in the Minecraft or Meteor jar of that version (following
superclasses and interfaces). Exit code 1 when something cannot be resolved.

Run from anywhere: python3 scripts/audit-mixins.py
"""
import glob
import json
import os
import re
import struct
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODULES = ["v1_21_11", "v1_21_8", "v1_21_5", "v1_21_4", "v26_2", "v26_3"]
LOOM = os.path.join(os.path.expanduser("~"), ".gradle", "caches", "fabric-loom", "minecraftMaven", "net", "minecraft")
MODULES_CACHE = os.path.join(os.path.expanduser("~"), ".gradle", "caches", "modules-2", "files-2.1", "meteordevelopment", "meteor-client")

# ---------------------------------------------------------------- jar lookup

def find_mc_jar(mc_version, mappings=None):
    hits = glob.glob(os.path.join(LOOM, "minecraft-merged*", "*", "*.jar"))
    exact = []
    for h in hits:
        name = os.path.basename(h)
        if "intermediary" in name:
            continue
        if f"-{mc_version}-" in name or name.endswith(f"-{mc_version}.jar"):
            exact.append((h, mappings is not None and mappings in name))
    # prefer the jar built with this module's own mappings (a yarn jar over a layered one)
    exact.sort(key=lambda x: not x[1])
    return exact[0][0] if exact else None

def find_meteor_jar(mc_version):
    hits = glob.glob(os.path.join(MODULES_CACHE, f"{mc_version}-SNAPSHOT", "*", "*.jar"))
    hits = [h for h in hits if "sources" not in h]
    return hits[0] if hits else None

_names = {}
def jar_names(jar):
    if jar not in _names:
        with zipfile.ZipFile(jar) as z:
            _names[jar] = set(z.namelist())
    return _names[jar]

def entries(fqcn):
    parts = fqcn.split(".")
    out = []
    for split in range(len(parts), 0, -1):
        pkg = ".".join(parts[:split - 1])
        simple = "$".join(parts[split - 1:])
        out.append((pkg.replace(".", "/") + "/" if pkg else "") + simple + ".class")
    return out

def find_entry(fqcn, jars):
    for e in entries(fqcn):
        for jar in jars:
            if jar and e in jar_names(jar):
                return jar, e
    return None, None

# ------------------------------------------------------- class file parsing

def read_cp(data):
    o = 8
    n = struct.unpack(">H", data[o:o + 2])[0]
    o += 2
    i = 1
    cp = {}
    while i < n:
        tag = data[o]
        o += 1
        if tag == 1:
            ln = struct.unpack(">H", data[o:o + 2])[0]
            o += 2
            cp[i] = data[o:o + ln].decode("utf-8", "replace")
            o += ln
        elif tag in (7, 8, 16, 19, 20):
            cp[i] = ("ref", struct.unpack(">H", data[o:o + 2])[0])
            o += 2
        elif tag == 15:
            o += 3
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            o += 4
        elif tag in (5, 6):
            o += 8
            i += 1
        i += 1
    return cp, o

def text(cp, idx):
    v = cp.get(idx)
    if isinstance(v, tuple):
        return cp.get(v[1], "")
    return v or ""

def class_info(data):
    cp, o = read_cp(data)
    o += 2
    o += 2
    sup = struct.unpack(">H", data[o:o + 2])[0]
    o += 2
    ic = struct.unpack(">H", data[o:o + 2])[0]
    o += 2
    ifaces = [text(cp, struct.unpack(">H", data[o + 2 * k:o + 2 * k + 2])[0]).replace("/", ".") for k in range(ic)]
    o += 2 * ic
    def members(o):
        count = struct.unpack(">H", data[o:o + 2])[0]
        o += 2
        out = set()
        for _ in range(count):
            o += 2
            name = struct.unpack(">H", data[o:o + 2])[0]
            o += 4
            attrs = struct.unpack(">H", data[o:o + 2])[0]
            o += 2
            for _ in range(attrs):
                o += 2
                ln = struct.unpack(">I", data[o:o + 4])[0]
                o += 4 + ln
            out.add(text(cp, name))
        return out, o
    fields, o = members(o)
    methods, o = members(o)
    return text(cp, sup).replace("/", "."), ifaces, fields, methods

_info = {}
def members_of(fqcn, jars):
    jar, entry = find_entry(fqcn, jars)
    if not jar:
        return None
    key = (jar, entry)
    if key not in _info:
        _info[key] = class_info(zipfile.ZipFile(jar).read(entry))
    return _info[key]

def has_member(fqcn, name, jars, depth=0, seen=None):
    seen = seen or set()
    if depth > 8 or fqcn in seen:
        return False
    seen.add(fqcn)
    info = members_of(fqcn, jars)
    if info is None:
        return False
    sup, ifaces, fields, methods = info
    if name in fields or name in methods:
        return True
    for parent in ([sup] if sup else []) + ifaces:
        if parent and not parent.startswith("java.") and parent != "java.lang.Object":
            if has_member(parent, name, jars, depth + 1, seen):
                return True
    return False

# ------------------------------------------------------------ source tree

def effective_files(module):
    track = "mojang" if module.startswith("v26") else "yarn"
    roots = [os.path.join(ROOT, "src", "common", "shared", "java"),
             os.path.join(ROOT, "src", "common", track, "java"),
             os.path.join(ROOT, module, "src", "main", "java")]
    excl_file = os.path.join(ROOT, module, "exclude.txt")
    excl = set()
    if os.path.exists(excl_file):
        for line in open(excl_file, encoding="utf-8"):
            line = line.strip()
            if line and not line.startswith("#"):
                excl.add(line.removeprefix("java/"))
    files = {}
    for root in roots:  # module root last: an override wins
        if not os.path.isdir(root):
            continue
        for dirpath, _, names in os.walk(root):
            for n in names:
                if n.endswith(".java"):
                    rel = os.path.relpath(os.path.join(dirpath, n), root).replace("\\", "/")
                    if rel not in excl:
                        files[rel] = os.path.join(dirpath, n)
    return files

def module_property(module, key):
    props = os.path.join(ROOT, module, "gradle.properties")
    for line in open(props, encoding="utf-8"):
        if line.startswith(key + "="):
            return line.split("=", 1)[1].strip()
    return None

def module_mc_version(module):
    return module_property(module, "mc")

def mixin_targets(src, rel):
    pkg = os.path.dirname(rel).replace("/", ".")
    imports = {}
    for full in re.findall(r'import\s+(?:static\s+)?([\w.]+);', src):
        imports[full.split(".")[-1]] = full
    raw = set()
    for m in re.finditer(r'@Mixin\(\s*(?:value\s*=\s*)?\{?([^)]*?)\}?\s*\)', src):
        for cls in re.findall(r'([A-Za-z_][\w.]*\.class)', m.group(1)):
            raw.add(cls[:-6])
    for m in re.finditer(r'targets\s*=\s*\{?([^}]*)\}?', src):
        for s in re.findall(r'"([^"]+)"', m.group(1)):
            raw.add(s)
    out = []
    for t in raw:
        if "/" in t:
            full = t.replace("/", ".")
        elif "." in t and t[0].islower():
            full = t
        else:
            outer = t.split("$")[0].split(".")[0]
            full = (imports.get(outer) or f"{pkg}.{outer}") + t[len(outer):]
        out.append(full)
    return out

# ------------------------------------------------------------------- audit

def audit(module):
    mc = module_mc_version(module)
    mappings = module_property(module, "mappings")
    jars = [find_mc_jar(mc, mappings if mappings and mappings != "mojang" else None), find_meteor_jar(mc)]
    if not jars[0]:
        return [("module", module, "no Minecraft jar found for", mc)]
    jars += glob.glob(os.path.join(ROOT, "libs", "mojang" if module.startswith("v26") else "yarn", "*.jar"))
    problems = []
    checked = 0
    for rel, path in sorted(effective_files(module).items()):
        src = open(path, encoding="utf-8", errors="replace").read()
        if "@Mixin" not in src:
            continue
        targets = mixin_targets(src, rel)
        primary = [t for t in targets if members_of(t, jars) is not None]
        for m in re.finditer(r'target\s*=\s*"L([\w/$]+);([\w<>$]+)', src):
            cls, meth = m.group(1).replace("/", "."), m.group(2)
            checked += 1
            if members_of(cls, jars) is None:
                continue  # optional third-party class not shipped locally
            if not has_member(cls, meth, jars):
                problems.append((module, rel, "missing member", f"{cls}.{meth}"))
        for m in re.finditer(r'@(?:Inject|Redirect|ModifyVariable|ModifyArg|ModifyArgs|ModifyConstant|WrapOperation|WrapWithCondition|ModifyExpressionValue)\s*\(', src):
            frag = src[m.end():]
            close = frag.find(")")
            head = frag[:close] if close >= 0 else frag
            for meth in re.findall(r'method\s*=\s*"([^"]+)"', head):
                checked += 1
                if not any(has_member(t, meth, jars) for t in primary):
                    problems.append((module, rel, "missing method", meth))
        for sm in re.finditer(r'@(?:Shadow|Final|Mutable)\b[^\n;{(]*\b(\w+)\s*(?:;|\()', src):
            name = sm.group(1)
            if name in ("final", "private", "protected", "public", "static", "class"):
                continue
            checked += 1
            if not any(has_member(t, name, jars) for t in primary):
                problems.append((module, rel, "missing shadow", name))
    print(f"{module}: {checked} member references checked, {len(problems)} unresolved")
    return problems

def main():
    all_problems = []
    for module in MODULES:
        all_problems += audit(module)
    for p in all_problems:
        print("  ", p)
    if all_problems:
        print(f"\n{len(all_problems)} unresolved mixin references")
        return 1
    print("\nall mixin targets and member references resolve")
    return 0

if __name__ == "__main__":
    sys.exit(main())

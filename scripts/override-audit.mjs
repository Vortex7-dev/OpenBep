#!/usr/bin/env node
// Measures how much of every version target is a copy of the shared trunk.
//
// The trunk is src/common/shared (mapping-independent files) plus src/common/<track>
// (yarn or mojang). A target file "shadows" the trunk when the same relative path exists
// in the target's track; that copy is what has to be re-checked on every trunk change, so
// the numbers below are the inventory the crew rules ask for, not a style metric.
//
// A shadowing copy is classified as
//   identical  - byte for byte the trunk file (nothing to maintain, it should not exist);
//   rename     - the two files have the same lines once comments are stripped and the
//                per-mapping API names are normalised (getEntityPos/getPos, world/level,
//                isGliding/isFallFlying, swing(hand) with the 26.3 animation arguments,
//                getYaw/getYRot, getProfile().name()/getName(), moved Meteor imports);
//   override   - anything else, a real per-target difference that must be read by hand.
//
// Usage: node scripts/override-audit.mjs [--json] [--list]
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const TARGETS = ['v1_21_11', 'v1_21_8', 'v1_21_5', 'v1_21_4', 'v26_2', 'v26_3'];
const TRACKS = ['yarn', 'mojang'];
const SHARED = path.join(ROOT, 'src/common/shared/java');
const TRUNK = Object.fromEntries(TRACKS.map((t) => [t, path.join(ROOT, 'src/common', t, 'java')]));

const trackOf = (target) => (target.startsWith('v26') ? 'mojang' : 'yarn');

function walk(dir, base = dir, out = []) {
  if (!fs.existsSync(dir)) return out;
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) walk(p, base, out);
    else out.push(path.relative(base, p).split(path.sep).join('/'));
  }
  return out;
}

// ---------------------------------------------------------- java normalisation

// One entry per API family that differs only by mapping. Both spellings normalise to the
// same token, so a file whose only differences are these renames compares equal. Order
// matters: a compound call has to be collapsed before the accessor it is built from.
const RENAMES = [
  [/\bgetProfile\(\)\s*\.\s*(?:name|getName)\(\)/g, 'PROFILENAME'],
  [/\bgetProfile\(\)\s*\.\s*(?:id|getId)\(\)/g, 'PROFILEID'],
  [/\bgetGameProfile\(\)\s*\.\s*(?:name|getName)\(\)/g, 'PROFILENAME'],
  [/\bgetGameProfile\(\)\s*\.\s*(?:id|getId)\(\)/g, 'PROFILEID'],
  [/\bgetGameProfile\(\)/g, 'GAMEPROFILE()'],
  // accessors that only differ by the mapping family's name for the same member
  [/\bgetEntityPos\(\)/g, 'POS()'],
  [/\bgetPos\(\)/g, 'POS()'],
  [/\bisGliding\(\)/g, 'GLIDING()'],
  [/\bisFallFlying\(\)/g, 'GLIDING()'],
  [/\bgetYaw\(\)/g, 'YAW()'],
  [/\bgetYRot\(\)/g, 'YAW()'],
  [/\bgetPitch\(\)/g, 'PITCH()'],
  [/\bgetXRot\(\)/g, 'PITCH()'],
  [/\bsetYaw\(/g, 'SETYAW('],
  [/\bsetYRot\(/g, 'SETYAW('],
  [/\bsetPitch\(/g, 'SETPITCH('],
  [/\bsetXRot\(/g, 'SETPITCH('],
  [/\bsetAngles\(/g, 'SETANGLES('],
  [/\bsetRotation\(/g, 'SETANGLES('],
  [/\bsetStackInHand\(/g, 'SETHANDITEM('],
  [/\bsetItemInHand\(/g, 'SETHANDITEM('],
  [/\bgetMainHandStack\(\)/g, 'MAINHAND()'],
  [/\bgetMainHandItem\(\)/g, 'MAINHAND()'],
  [/\bgetStackInHand\(/g, 'HANDITEM('],
  [/\bgetItemInHand\(/g, 'HANDITEM('],
  [/\bswingHand\(/g, 'SWING('],
  [/\bswing\(/g, 'SWING('],
  [/\bgetEntityWorld\(\)/g, 'GETWORLD()'],
  [/\bgetWorld\(\)/g, 'GETWORLD()'],
  [/\bgetLevel\(\)/g, 'GETWORLD()'],
  [/\bgetServerWorld\(\)/g, 'GETSERVER()'],
  [/\bgetServer\(\)/g, 'GETSERVER()'],
  [/\bgetUuidAsString\(\)/g, 'UUID()'],
  [/\bgetUuidOrNull\(\)/g, 'UUID()'],
  [/\bgetUuid\(\)/g, 'UUID()'],
  [/\bgetName\(\)/g, 'PROFILENAME'],
  [/\bgetId\(\)/g, 'PROFILEID'],
  // the same API under the two mapping families' spelling
  [/\baddParticleClient\(/g, 'ADDPARTICLE('],
  [/\baddParticle\(/g, 'ADDPARTICLE('],
  [/\bPositionedSoundInstance\.master\(/g, 'SOUNDINSTANCE('],
  [/\bPositionedSoundInstance\.ui\(/g, 'SOUNDINSTANCE('],
  [/\bsendChatMessage\(/g, 'SENDMESSAGE('],
  [/\bsendChatCommand\(/g, 'SENDCOMMAND('],
  [/\bsendMessage\(/g, 'SENDMESSAGE('],
  [/\bsendCommand\(/g, 'SENDCOMMAND('],
];

// The trunk calls the API families below through bep.hax.util.BepCompat, the one place a target
// cannot spell a call the way the trunk does. Rewriting a seam call into the member it stands for
// before the table below runs keeps "a target copy that still calls the member directly" in the
// rename class, where a reader can delete it, instead of the override class.
const SEAM = [
  [/\bBepCompat\s*\.\s*pos\s*\(\s*([^()]*?)\s*\)/g, '$1.getPos()'],
  [/\bBepCompat\s*\.\s*world\s*\(\s*([^()]*?)\s*\)/g, '$1.getWorld()'],
  [/\bBepCompat\s*\.\s*profileName\s*\(\s*([^()]*?)\s*\)/g, '$1.name()'],
  [/\bBepCompat\s*\.\s*profileId\s*\(\s*([^()]*?)\s*\)/g, '$1.id()'],
  [/\bBepCompat\s*\.\s*ui\s*\(/g, 'PositionedSoundInstance.ui('],
  [/\bBepCompat\s*\.\s*swing\s*\(\s*([^,()]+?)\s*,\s*([^()]+?)\s*\)/g, '$1.swing($2)'],
  [/\bBepCompat\s*\.\s*particle\s*\(/g, 'ADDPARTICLE('],
];

// Identifiers whose *name* changes with the mapping family (`world`/`level`, `player`/
// `localPlayer`), normalised on word boundaries so a qualified field reads the same.
const IDENTIFIERS = [
  [/\bworld\b/g, 'WORLD'],
  [/\blevel\b/g, 'WORLD'],
  [/\bgetWorld\b/g, 'WORLD'],
  [/\bmc\b/g, 'MC'],
  [/\bminecraft\b/g, 'MC'],
  [/\bMinecraftClient\b/g, 'MC'],
];

// Comments go, string and char literals stay (they can hold "//"). The string alternatives
// are matched before any comment can start inside them because the scan takes the earliest
// match, and a literal's opening quote always precedes what it contains.
const COMMENT_OR_LITERAL = /\/\/[^\n]*|\/\*[\s\S]*?\*\/|"(?:[^"\\\n]|\\.)*"|'(?:[^'\\\n]|\\.)*'/g;

function stripComments(src) {
  return src.replace(COMMENT_OR_LITERAL, (m) => (m.startsWith('//') || m.startsWith('/*') ? '' : m));
}

// 26.3 passes an animation and a swing flag to swing(); the Yarn targets do not. Cutting
// those two arguments makes the call sites compare equal across the mapping families.
const SWING_ARGS = /\.swing\(\s*([^,()]+?)\s*,\s*[A-Za-z_][\w.]*SwingAnimation\.[A-Z_]+\s*,\s*(?:true|false)\s*\)/g;

// A line reduced to what the mapping family cannot change: comments and indentation go,
// and import lines compare on the names they bring in, because the mapping family moves
// Meteor's nested types between packages.
const DROPPED_LINE = new Set(['{', '}', '};', '});', ');', '});']);

function normalisedLines(src) {
  let s = stripComments(src).replace(SWING_ARGS, '.swing($1)');
  for (const [re, to] of SEAM) s = s.replace(re, to);
  for (const [re, to] of RENAMES) s = s.replace(re, to);
  for (const [re, to] of IDENTIFIERS) s = s.replace(re, to);
  const lines = [];
  for (const raw of s.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || DROPPED_LINE.has(line)) continue;
    if (line.startsWith('import ')) {
      const names = line.replace(/^import\s+(static\s+)?/, '').replace(/;\s*$/, '').split('.');
      lines.push('import ' + names.slice(-2).join('.'));
      continue;
    }
    lines.push(line.replace(/\s+/g, ''));
  }
  return lines;
}

// Same multiset of normalised lines, ignoring order and duplicates: the two files differ
// by nothing but the API names above. Both sides are cached because one trunk file can be
// compared against up to three target copies.
const normalisedCache = new Map();
function normalised(pathname) {
  if (!normalisedCache.has(pathname)) {
    normalisedCache.set(pathname, normalisedLines(fs.readFileSync(pathname, 'utf8')).sort());
  }
  return normalisedCache.get(pathname);
}

function sameProgram(a, b) {
  const A = normalised(a);
  const B = normalised(b);
  if (A.length !== B.length) return false;
  for (let i = 0; i < A.length; i++) if (A[i] !== B[i]) return false;
  return true;
}

// How far apart the two files are in raw source, so a reader can tell a one-token rename
// from a rewritten method without opening the diff.
function rawDistance(a, b) {
  const count = (text) => {
    const m = new Map();
    for (const line of stripComments(text).split(/\r?\n/)) {
      const t = line.trim();
      if (t) m.set(t, (m.get(t) ?? 0) + 1);
    }
    return m;
  };
  const A = count(fs.readFileSync(a, 'utf8'));
  const B = count(fs.readFileSync(b, 'utf8'));
  let distance = 0;
  for (const [line, n] of A) distance += Math.max(0, n - (B.get(line) ?? 0));
  for (const [line, n] of B) distance += Math.max(0, n - (A.get(line) ?? 0));
  return distance;
}

// ------------------------------------------------------------------- audit

const sharedFiles = walk(SHARED);
const trunk = {};
for (const t of TRACKS) {
  const files = walk(TRUNK[t]);
  trunk[t] = new Map([
    ...files.map((f) => [f, path.join(TRUNK[t], f)]),
    ...sharedFiles.map((f) => [f, path.join(SHARED, f)]),
  ]);
}

// Files that live in both mapping tracks: a file in src/common/shared counts as being in
// both, because either track compiles it. The two figures below therefore read the same
// before and after a file is moved into the shared set -- the point of the measurement is
// to show what is left to reconcile, not where a file happens to sit.
const yarnSet = new Set(walk(TRUNK.yarn));
const mojangSet = new Set(walk(TRUNK.mojang));
const inTracks = [...yarnSet].filter((f) => mojangSet.has(f)).sort();
const identicalTrunks = inTracks.filter((f) =>
  fs.readFileSync(path.join(TRUNK.yarn, f)).equals(fs.readFileSync(path.join(TRUNK.mojang, f))));
const sharedSet = new Set(sharedFiles);
const inBoth = [...new Set([...inTracks, ...sharedSet])].sort();
const sharedLines = sharedFiles.reduce((n, f) =>
  n + fs.readFileSync(path.join(SHARED, f), 'utf8').split(/\r?\n/).length, 0);

const rows = [];
let totals = { copied: 0, identical: 0, rename: 0, override: 0 };
for (const target of TARGETS) {
  const track = trackOf(target);
  const dir = path.join(ROOT, target, 'src/main/java');
  const counts = { target, track, copied: 0, identical: 0, rename: 0, override: 0, files: [] };
  for (const rel of walk(dir)) {
    const trunkPath = trunk[track].get(rel);
    if (!trunkPath) continue;
    const mine = path.join(dir, rel);
    const a = fs.readFileSync(mine);
    const b = fs.readFileSync(trunkPath);
    let kind;
    if (a.equals(b)) kind = 'identical';
    else if (sameProgram(mine, trunkPath)) kind = 'rename';
    else kind = 'override';
    counts[kind]++;
    counts.copied++;
    counts.files.push({ rel, kind, lines: kind === 'identical' ? 0 : rawDistance(mine, trunkPath) });
  }
  counts.files.sort((x, y) => x.rel.localeCompare(y.rel));
  for (const k of ['copied', 'identical', 'rename', 'override']) totals[k] += counts[k];
  rows.push(counts);
}

const distinctRename = new Set();
for (const r of rows) for (const f of r.files) if (f.kind === 'rename') distinctRename.add(f.rel);

const args = process.argv.slice(2);
const result = {
  trunk: {
    yarnJava: yarnSet.size,
    mojangJava: mojangSet.size,
    shared: sharedFiles.length,
    sharedLines,
    inBoth: inBoth.length,
    identicalLeftInTracks: identicalTrunks.length,
  },
  targets: rows.map(({ files, ...rest }) => rest),
  total: { ...totals, distinctRenameFiles: distinctRename.size },
};

if (args.includes('--json')) {
  console.log(JSON.stringify({ ...result, files: rows }, null, 2));
} else {
  const t = result.trunk;
  console.log(`trunk   ${t.yarnJava} yarn + ${t.mojangJava} mojang java files, ` +
    `${t.inBoth} in both tracks, ${t.shared} of them in src/common/shared ` +
    `(${t.sharedLines} lines), ${t.identicalLeftInTracks} still duplicated inside the tracks\n`);
  console.log('target       track   copied  identical  rename  override');
  for (const r of result.targets) {
    console.log(`${r.target.padEnd(12)} ${r.track.padEnd(7)} ${String(r.copied).padStart(6)}` +
      ` ${String(r.identical).padStart(10)} ${String(r.rename).padStart(7)} ${String(r.override).padStart(9)}`);
  }
  console.log(`${'total'.padEnd(12)} ${''.padEnd(7)} ${String(totals.copied).padStart(6)}` +
    ` ${String(totals.identical).padStart(10)} ${String(totals.rename).padStart(7)}` +
    ` ${String(totals.override).padStart(9)}`);
  console.log(`\n${totals.rename} pure-rename copies over ${distinctRename.size} distinct files`);
  if (args.includes('--list')) {
    for (const r of rows) {
      for (const f of r.files) console.log(`  ${r.target} ${f.kind.padEnd(9)} ${f.rel}`);
    }
  }
}

// A target copy identical to the trunk or differing only by mapping names is dead weight:
// the trunk should be the winner. The number is informational, so the exit code only
// fails when a module directory is missing (a moved target must not be silently skipped).
if (TARGETS.some((t) => !fs.existsSync(path.join(ROOT, t)))) {
  console.error('\nmissing target directory');
  process.exit(1);
}

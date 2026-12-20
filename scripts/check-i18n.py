#!/usr/bin/env python3
"""Check the translation catalogs against each other.

Every catalog under assets/bephax/i18n is compared to the union of all keys:
a language may be missing a key (Lang falls back to the English text), but a
language must never regress below its recorded baseline. Add the translation,
or lower the baseline on purpose when a new English key ships untranslated.
"""

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
# The catalogs live in the shared source trees (one per mapping track); the
# English source of truth is the Yarn track.
I18N_DIRS = [ROOT / "src/common/yarn/resources/assets/bephax/i18n"]

# Highest missing-key count each language is allowed to have. Lower it when a
# language catches up; raise it only with a translation debt you accept.
BASELINE = {
    "de_de": 146,
    "es_es": 111,
    "fr_fr": 146,
    "ja_jp": 33,
    "pl_pl": 65,
    "pt_br": 104,
    "ru_ru": 18,
    "tr_tr": 53,
    "uk_ua": 27,
    "zh_cn": 22,
}


def main() -> int:
    catalogs = {}
    for i18n in I18N_DIRS:
        for p in sorted(i18n.glob("*.json")):
            catalogs[p.stem] = json.loads(p.read_text(encoding="utf-8"))
    if not catalogs:
        print(f"no catalog found in {', '.join(str(d) for d in I18N_DIRS)}")
        return 1

    union = set().union(*(set(c) for c in catalogs.values()))
    failed = False
    for language, catalog in sorted(catalogs.items()):
        missing = len(union - set(catalog))
        allowed = BASELINE.get(language)
        status = "ok"
        if allowed is not None and missing > allowed:
            status = f"REGRESSION (+{missing - allowed} over baseline {allowed})"
            failed = True
        print(f"{language}: {len(catalog)} keys, {missing} missing vs union -> {status}")

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())

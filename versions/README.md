# Multi-version layout

All supported Minecraft targets live in this one repository, on one branch (`main`),
instead of one long-lived branch per version. `main` is the 1.21.11 source; every other
target is stored as a complete patch against it (or against the previous Mojang-mapped
target for 26.3).

| Target  | Base for the patch | Branch (source of truth) | Verified commit |
|---------|--------------------|--------------------------|-----------------|
| 1.21.8  | main               | `1.21.8`                 | `4b67b318cf0620d4b18b70580809e133071d6801` |
| 1.21.4  | main               | `1.21.4`                 | `0b401854b352516d76d9c49b9ca10a964bc339a6` |
| 1.21.5  | main               | `1.21.5`                 | `408d0bd9bc723563cdfd087cf258d20d0bfca198` |
| 26.2    | main               | `26.2`                   | `27e2cf8adeb96412fbfbaecd47999b2c5eacd0a0` |
| 26.3    | 26.2               | `26.3`                   | `fa7ba16545adb37b41b4ff2b3ca0e2e6ab7d7581` |

Each row is a target that was built and verified (`./gradlew build -x test` succeeds)
on its branch. The patches in `versions/` reproduce those exact trees.

## Switching a checkout to a target

```sh
# 1.21.8 / 1.21.4 / 1.21.5 / 26.2
git stash -u 2>/dev/null || true
git checkout main
gzip -dc versions/<target>.patch.gz | git apply
# 26.3: 26.2 first, then the 26.3 delta
gzip -dc versions/26.2.patch.gz | git apply
gzip -dc versions/26.3.patch.gz | git apply
```

`gradle.properties` is part of every patch, so the Minecraft, Yarn, Meteor and
Baritone versions switch with it.

## Verifying a target

```sh
export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-25/jdk-25.0.1+8"
./gradlew build -x test
```

## Keeping it in sync

When a fix lands on a version branch, regenerate that patch from `main`:

```sh
git diff --binary main <branch> | gzip -9 > versions/<target>.patch.gz
```

The library targets use Yarn mappings; the 26.x targets use Mojang mappings, which is
why their patch against `main` is large (the whole source tree is remapped). 26.3 is
therefore stored as a delta on 26.2.

# OPEN-34 — R2 : le seam de compatibilité retire 107 des 109 copies de renommage

## Verdict

Sur les 463 copies de surcharge que compte l'inventaire, **109 n'étaient pas des surcharges** : c'était le même programme que le tronc, avec un nom d'API réécrit pour une version plus ancienne de Minecraft. Elles portent sur **46 fichiers du tronc** et pèsent **80 429 lignes**.

Elles sont remplacées par **deux classes de tronc** — `BepCompat` piste yarn et `BepCompat` piste mojang — et **quatre fichiers d'ombre**, un par cible qui a besoin d'une autre graphie. **120 sites d'appel** dans ces 46 fichiers passent désormais par le seam.

Après : `node scripts/override-audit.mjs` compte **2** copies de renommage au lieu de 109 — les deux mixins dont la *chaîne* d'injecteur diffère, §4 — et 107 copies / 80 429 lignes en moins. Les vraies surcharges ne bougent pas : **354 → 358**, l'écart de 4 étant exactement les quatre nouvelles ombres, un fichier chacune.

Ce rapport est une preuve **par le code et par les jars** : `javap` sur les jars Loom des six cibles (§1), et normalisation des 107 fichiers supprimés contre leur équivalent de tronc (§3.2). **Rien n'a été testé en jeu** — aucun client ni serveur n'a jamais été lancé sur ce projet (§6).

## 1. Les cinq renommages, prouvés sur les jars

La même API, deux graphies selon la cible. Chaque ligne est vérifiée par `javap -p` sur `minecraft-merged-<version>.jar` du cache Loom (les jars 26.x vivent sous `minecraft-merged-deobf/<version>/`).

| famille | tronc (1.21.11 / 26.2) | cibles qui divergent | preuve javap |
|---|---|---|---|
| position | `Entity.getEntityPos()` | 1.21.4/5/8 : `getPos()` | `getEntityPos()` (1.21.11) et `getPos()` (1.21.4) ont le **même corps** : `getfield pos; areturn`. `getX()` est `getfield pos; getfield x`. Le seam n'a donc besoin d'aucune ombre : `new Vec3d(getX(), getY(), getZ())` construit le même `Vec3d` depuis le même champ. |
| monde | `Entity.getEntityWorld()` | 1.21.8 : `getWorld()` | `getEntityWorld()` absent de 1.21.8, `getWorld()` absent de 1.21.11 : pas de graphie commune, d'où une ombre `v1_21_8`. |
| profil | `GameProfile.name()` / `id()` | 1.21.4/5/8 : `getName()` / `getId()` | `authlib` embarquée : 1.21.4 → 6.0.57, 1.21.5 → 6.0.58, 1.21.8 → 6.0.58 (`getId()`/`getName()`) ; 1.21.11 → 7.0.61, 26.2 → 9.0.75, 26.3 → 10.0.77 (`id()`/`name()`, record). |
| son | `PositionedSoundInstance.ui(SoundEvent, float, float)` | 1.21.4/5/8 : `master(...)` | même signature à trois arguments des deux côtés : `master(SoundEvent, float, float)` sur 1.21.4, `ui(SoundEvent, float, float)` sur 1.21.11. Ordre identique : son, pitch, volume. |
| particules | `ClientWorld.addParticleClient(ParticleEffect, boolean, boolean, double×6)` | 1.21.4 : `addParticle(...)` | `addParticle(ParticleEffect, boolean, boolean, double, double, double, double, double, double)` sur 1.21.4 ; `addParticleClient(...)` de même forme sur 1.21.5/8/11. Noms des paramètres relevés dans les mappings yarn : `effect, force, canSpawnOnMinimal, x, y, z, velocityX, velocityY, velocityZ`. |
| swing | `LivingEntity.swing(Hand)` (26.2) | 26.3 : `swing(Hand, SwingAnimation, boolean)` | `swing(InteractionHand)` de 26.2 se réduit à `swing(hand, false)` (`iconst_0; invokevirtual swing:(Hand;Z)V`). 26.3 n'a plus que la forme à trois arguments ; le booléen est bien `resetAttackStrength`, `swingAndResetAttackStrength` le passant tel quel. La durée d'animation était déjà lue depuis l'objet en 26.2 (`ItemStack.getSwingAnimation().duration()`, modulée par célérité/fatigue), d'où `SwingAnimation.DEFAULT` (`WHACK`, 6 ticks) côté 26.3. |

## 2. Le seam

### 2.1 Deux classes de tronc, quatre ombres

| fichier | rôle |
|---|---|
| `src/common/yarn/java/bep/hax/util/BepCompat.java:26` | piste yarn : `pos`, `world`, `profileName`, `profileId`, `ui`, `particle` |
| `src/common/mojang/java/bep/hax/util/BepCompat.java:12` | piste mojang : `swing` |
| `v1_21_4/src/main/java/bep/hax/util/BepCompat.java:35` | `profileName`/`profileId` → `getName`/`getId`, `ui` → `master`, `particle` → `addParticle` |
| `v1_21_5/src/main/java/bep/hax/util/BepCompat.java:35` | `profileName`/`profileId` → `getName`/`getId`, `ui` → `master` |
| `v1_21_8/src/main/java/bep/hax/util/BepCompat.java:31` | `profileName`/`profileId`, `ui` → `master`, et `world` → `getWorld` |
| `v26_3/src/main/java/bep/hax/util/BepCompat.java:13` | `swing` → `swing(hand, SwingAnimation.DEFAULT, false)` |

Les quatre ombres ne remplacent **que** les lignes concernées : sur `v1_21_5`, `pos` et `particle` restent le corps du tronc. Le mécanisme est celui de R1 — `gradle/openbep.gradle:140` (`overlapping`) retire de la source set la copie du tronc dès qu'un module porte le même chemin — donc **aucune entrée `exclude.txt`** et aucun changement côté build.

Une seule classe par piste plutôt qu'une par famille : quatre ombres au lieu de neuf, et un seul endroit à lire pour savoir ce que 1.21.x ne sait pas épeler.

### 2.2 Ce que le seam ne fait pas

Il ne change **pas** l'ordre des arguments, ne réordonne rien, et ne prend aucune décision : chaque méthode statique rend exactement la valeur que la copie supprimée rendait, avec les mêmes arguments dans le même ordre. Les deux booléens de `particle` restent exposés (`force`, `canSpawnOnMinimal`) pour que le site d'appel reste littéral.

## 3. Ce que ça retire

### 3.1 Par cible

Mesure `node scripts/override-audit.mjs`, même outil avant (`main` `cfc88e9`, arbre de travail séparé) et après.

| cible | copies avant → après | renommages avant → après | surcharges avant → après |
|---|---|---|---|
| v1_21_4 | 174 → 149 | 26 → 0 | 148 → 149 |
| v1_21_5 | 127 → 93 | 36 → 1 | 91 → 92 |
| v1_21_8 | 108 → 69 | 41 → 1 | 67 → 68 |
| v1_21_11 | 1 → 1 | 0 → 0 | 1 → 1 |
| v26_2 | 1 → 1 | 0 → 0 | 1 → 1 |
| v26_3 | 52 → 47 | 6 → 0 | 46 → 47 |
| **total** | **463 → 360** | **109 → 2** | **354 → 358** |

Les quatre surcharges en plus sont les quatre ombres du seam, et les deux renommages restants sont les deux mixins de §4 : l'arithmétique tombe juste, `463 − 107 + 4 = 360` et `109 − 107 = 2`.

### 3.2 Par famille

Un fichier qui traverse plusieurs familles compte dans chacune des lignes ; le total dédoublonné est celui du §3.1.

| famille | membres | fichiers du tronc | sites d'appel | copies avant → après |
|---|---|---:|---:|---:|
| position | `pos` | 27 | 92 | 88 → 21 |
| monde | `world` | 2 | 4 | 6 → 2 |
| profil | `profileName`, `profileId` | 12 | 14 | 37 → 5 |
| son | `ui` | 3 | 3 | 9 → 4 |
| particules | `particle` | 1 | 1 | 3 → 0 |
| swing | `swing` | 6 | 6 | 20 → 12 |

Les copies qui restent dans ces lignes ne sont pas des renommages : ce sont les surcharges réelles (`StashFinder` de 1.21.5, `VisualRangeNotifier`, `ControlFly` de 26.3, …) qui divergent par autre chose que l'API, et qui n'ont pas été touchées.

### 3.3 La preuve que chaque copie supprimée était le même programme

`~/.capy/work/verify-deletions.mjs` compare, pour chacun des 107 fichiers supprimés, la copie de la cible et le fichier de tronc correspondant, après normalisation des seules familles ci-dessus (imports et indentation ignorés) : **107/107 identiques**, aucune ligne de logique perdue. C'est ce même critère que l'audit applique désormais, via la table `SEAM` de `scripts/override-audit.mjs:99` appliquée en `:140` : si une future copie rappelle le membre brut de la cible sans passer par le seam, l'audit la classe toujours « renommage » et la variation reste visible.

## 4. Les deux copies qui restent, et pourquoi

`v1_21_5` et `v1_21_8` gardent chacune une copie de `bep/hax/mixin/ClientWorldParticleMixin.java`. Elles diffèrent du tronc par une seule chose, et c'est une **chaîne dans une annotation** :

- tronc `src/common/yarn/java/bep/hax/mixin/ClientWorldParticleMixin.java:17` : `method = "addParticle(…)"` ;
- `v1_21_5/src/main/java/bep/hax/mixin/ClientWorldParticleMixin.java:19` et `v1_21_8/…:19` : `method = "addParticleClient(…)"`.

Une valeur d'annotation doit être une constante de compilation : aucune méthode ne peut la produire, donc aucun seam ne peut l'absorber. Ces deux copies sont acceptées comme non supprimables et restent dans le compte des renommages (2).

## 5. Grim : aucun delta de paquet ni de mouvement

Le seam ne touche ni aux paquets, ni au timer, ni à la rotation, ni au placement : aucun de ces sites n'écrit un paquet de position, et `ClientWorld.addParticleClient` est un appel **client**, jamais envoyé au serveur. Les cinq familles se répartissent ainsi, en termes de ce que le serveur voit :

- `pos`, `world`, `profileName`, `profileId` : lectures pures, même valeur (même champ `pos` pour `pos`, même instance pour `world`, même chaîne et même `UUID` pour le profil). Aucun octet sur le réseau.
- `ui` : construit l'instance sonore jouée **localement** par le `SoundManager` du client ; le paquet de son reste celui du serveur.
- `particle` : appel client `ClientWorld.addParticleClient` — particules locales, rien n'est envoyé.
- `swing` : les six sites sont des appels sur `mc.player` côté client. Dans le corps vanilla, l'envoi de paquet est gardé par `level instanceof ServerLevel` (`LivingEntity.swing` 26.2 comme 26.3) : côté client il n'y a **pas** de paquet émis par cet appel, seulement l'animation locale et — quand `resetAttackStrength` est vrai — la remise à zéro du cooldown. Le seam passe `false`, exactement ce que faisait `swing(hand)` en 26.2.

Autrement dit, pour les checks Grim qui regardent les paquets (Predictions, BadPackets, Post, `AimDuplicateLook`, `MultiActions`), la trame émise est identique avant et après : le seam change des noms, pas des octets. Aucune analyse Grim supplémentaire n'est donc requise ici — ce n'est pas un changement de comportement, c'est un changement de vocabulaire.

Réserve cosmétique, la seule : côté 26.3, la durée de l'animation locale du bras vient de l'animation passée (`SwingAnimation.DEFAULT`, `WHACK`/6 ticks) alors que 26.2 la lisait sur l'objet tenu. Un objet déclarant une animation non standard pourrait donc animer le bras un ou deux ticks différemment sur 26.3 — **visuel, client, sans paquet**. Le drapeau qui compte (`resetAttackStrength`) est identique.

## 6. Vérification et réserves

- **Prouvé par le code et les jars** : les six signatures du §1 (`javap` sur les jars Loom des six cibles, versions `authlib` lues dans `mojang_minecraft_info.json` de chaque cache), la réduction des 107 copies au même programme (§3.3), les comptes avant/après de l'audit (§3.1) et les sites d'appel (§3.2).
- **Prouvé par la compilation** : `:v1_21_4/5/8/11:compileJava`, puis `:v26_2:build` et `:v26_3:build` passent sur cette branche, chaque cible compilant l'ombre ou le corps du tronc qui la concerne.
- **Audit mixin, avant et après, sur un `build/` chaud** (`~/.capy/work/audit_mixins.mjs`, membre par membre, six cibles) : **29 références non résolues dans les deux cas, et le même ensemble exactement** — v1_21_11 5, v1_21_8 5, v1_21_5 5, v1_21_4 5, v26_2 4, v26_3 5. Aucune n'est apparue avec ce lot : ce sont les mods absents du classpath (Xaero, ViaVersion), le shadow de `BepServerEntryMixin` que l'audit ne résout pas, et `HighwayBuilderMixin` sur 26.3 dont le `LocalPlayer.swing` visé n'existe plus dans le `tickDoubleMine` de Meteor 26.3 — trois catégories présentes à l'identique sur `main` `cfc88e9`. Aucune annotation de mixin n'est touchée par ce lot : `@Inject`/`@WrapWithCondition` gardent leurs cibles, seuls des corps de méthode changent.
- **À vérifier en jeu** : rien de fonctionnel ne dépend de ce lot, mais aucune des branches d'exécution n'a été parcourue pour de vrai. En particulier, `v1_21_5` est la seule cible dont la graphie `PositionedSoundInstance.master` n'a pas été recoupée membre par membre sur son propre jar (elle est identique à 1.21.4 et 1.21.8, et la compilation la valide).
- **Réserve explicite** : aucun client ni serveur n'a jamais été lancé sur ce projet. Le verdict « prouvé » porte sur la compilation, les signatures et l'équivalence de programme — pas sur un comportement observé.

## 7. Ce que ce lot ne fait pas

Les 354 surcharges réelles restent en place, y compris celles qui ne diffèrent que de quelques lignes : les replier demanderait de décider, famille par famille, si l'écart est un défaut de parité ou une vraie différence de comportement, ce qui n'est pas le sujet de R2. Les clés i18n, l'accesswidener, les `exclude.txt` et la mécanique `overlapping`/`shadowed` de `gradle/openbep.gradle` ne sont pas touchés.

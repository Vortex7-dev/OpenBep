# OPEN-32 — ElytraFly « 2b2t » : vol entretenu prédit

## Verdict

Le module `grim-elytra-fly` entretient un vol plané à la roquette en ne décidant que **l'angle qui part sur le réseau**. Il ne forge aucun paquet de position, il n'ajoute aucun mixin et ne modifie aucun fichier partagé : l'alignement de la roquette est structurel, parce que l'impulsion vanilla part de `getLookAngle()`, la même valeur que celle qui part dans le paquet de mouvement.

Le vol est tenu dans la fenêtre que Grim prédit : pitch de croisière à −1° (1,231 b/t, 24,6 m/s), roquette relancée avant extinction (1,665 b/t, 33,3 m/s, `vy ≈ 0`), et un asservissement de pitch qui redresse dès que la vitesse dépasse la cible. Les deux troncs (yarn 1.21.x, mojang 26.x) portent le même comportement, les réglages sont tous explicites et le module est **off par défaut**.

Deux comportements reposent en plus sur une porte ouverte de la config Grim par défaut, et sont donc livrés comme des réglages **séparés, off** : `sprint-jump` (l'impulsion que `exploit.allow-sprint-jumping-when-using-elytra: true` laisse passer) et `start-without-elytra` (le démarrage sans élytre que `experimental-checks: false` laisse invisible). Ce qui est prouvé par le code et ce qui reste à confirmer en jeu est détaillé en §2 et §2.1.

Ce rapport est une preuve **par le code** : prévision Grim reproduite, chemins de rotation et de roquette lus dans les deux troncs. **Rien n'a été testé en jeu** — aucun client ni serveur n'a jamais été lancé sur ce projet.

## 1. Ce que le serveur simule pendant un vol entretenu

Grim ne simule pas « un joueur qui vole » : il simule la trajectoire que produisent **le yaw et le pitch du dernier paquet de regard**. `MovementCheckRunner.java:100-101` construit le pas avec `PredictionEngineElytra.getElytraMovement(player, start.clone(), ReachUtils.getLook(player, player.yaw, player.pitch))` ; dans `PredictionEngineElytra.java`, `:20` lit `player.pitch` (celui du paquet), `:49` applique la gravité corrigée de la portance, `:53-56` le ralentissement en descente, `:59-62` l'accélération en piqué, `:65-67` l'alignement horizontal, et `:117` la friction finale `(0.99, 0.98, 0.99)`.

En régime établi, cette récurrence converge vers un couple (vitesse horizontale, vitesse verticale) qui ne dépend que du pitch — et de la présence d'une roquette. Table reproduite en simulant exactement le code ci-dessus (`elytra_sim.mjs`, 800 ticks, gravité 0,08, `look` vanilla) :

| pitch | plané b/t | plané m/s | plané vy | roquette b/t | roquette m/s | roquette vy |
|---:|---:|---:|---:|---:|---:|---:|
| 0° | 1,510 | 30,2 | −0,150 | 1,673 | 33,5 | −0,032 |
| −1° | 1,231 | 24,6 | −0,127 | 1,665 | 33,3 | −0,002 |
| −2° | 1,042 | 20,8 | −0,112 | 1,661 | 33,2 | +0,033 |
| −5° | 0,723 | 14,4 | −0,087 | 1,650 | 33,0 | +0,139 |
| −10° | 0,503 | 10,1 | −0,073 | 1,621 | 32,4 | +0,312 |
| −20° | 0,370 | 7,4 | −0,077 | 1,528 | 30,6 | +0,638 |
| −30° | 0,344 | 6,9 | −0,108 | 1,393 | 27,9 | +0,926 |
| −45° | 0,349 | 7,0 | −0,226 | 1,120 | 22,4 | +1,261 |

Trois lectures, et c'est toute la conception du module :

1. **Sans roquette, le pitch choisit la vitesse** : de 1,23 b/t à −1° à 0,50 b/t à −10°, soit ≈ 12,5° par bloc/tick. C'est la pente de l'asservissement (`SERVO_SLOPE = 12.5`, `GrimElytraFly.java:44`).
2. **Avec une roquette, ce n'est plus le pitch qui décide** : entre −1° et −5° la vitesse reste à 1,65 b/t (33 m/s) et `vy` reste au voisinage de 0. La roquette de `CompensatedFireworks.java:26-31` (`velocity += look*0.1 + (look*1.5 − velocity)*0.5`) écrase la dépendance au pitch. D'où la règle du module : l'asservissement de vitesse est **suspendu tant qu'une roquette est attachée** (`GrimElytraFly.java:326`).
3. **Le vol « 2b2t » plat et rapide, c'est −1° + roquette** : 33 m/s, altitude tenue. C'est la valeur par défaut de `cruise-pitch`.

Le pitch négatif n'est pas qu'une assiette : `:59-62` accélère encore le joueur quand le pitch est négatif, et `:53-56` le freine quand il descend. Le module ne cherche donc pas à « compenser » la physique, il choisit l'entrée de la physique.

## 2. Ce que Grim vérifie, et pourquoi le module passe

| Check | Ce qu'il regarde | Ce que voit le serveur avec le module |
|---|---|---|
| `prediction/OffsetHandler` (`:105` seuil 0,001 ; `:106` setback immédiat 0,1) | l'écart entre le pas prédit et le pas reçu | le pas prédit est calculé **depuis le pitch envoyé** : le module envoie d'abord l'angle, puis laisse vanilla produire le mouvement. L'écart reste l'erreur d'arrondi normale, pas un décalage construit. |
| `PredictionEngineElytra` (`:19-117`) | voir §1 | l'entrée est exactement celle que le module a choisie : aucune position, aucun delta de vitesse n'est écrit à la main. |
| `elytra/ElytraFrequency` (`:35-47`) | deux `START_FLYING_WITH_ELYTRA` dans le même tick ou deux ticks consécutifs → flag, et setback si `!canSkipTicks()` (`:39-45`) | le module **ne relance jamais** la glisse : il ne fait que la tenir. La seule relance possible est le réglage `sprint-jump`, off par défaut, qui ne force qu'un tick de saut au sol (§4). |
| `elytra/ElytraInput` (`:33-34`, `:49`) | `START_FLYING_WITH_ELYTRA` sans `knownInput.jump()` | même raison : pas de relance initiée par le module, donc rien à justifier. |
| `elytra/GroundElytra` (`:32`) | glisse commencée en se déclarant au sol | idem : le module ne commence pas la glisse. |
| `aim/AimDuplicateLook` (`:29-30`) | `oldYaw == newYaw && oldPitch == newPitch` sur deux regards consécutifs | le pitch change dès que la physique change, et `jitter` (1° par défaut, alterné, `GrimElytraFly.java:271-274`) garantit qu'aucun yaw envoyé n'est identique au précédent. Le jitter reste dans la valeur **envoyée**, donc la prédiction porte sur le même nombre que le check. |
| `exploit.allow-sprint-jumping-when-using-elytra` (`config/en.yml:195`, lu à `MovementCheckRunner.java:773`) | quand il est `false`, Grim réécrit la position connue bonne par `0.6*0.91` (`:675`) | avec la valeur **par défaut `true`**, l'impulsion de sprint-jump est laissée intacte et la friction 0,99 la porte. C'est ce que documente le réglage `sprint-jump`, et il est **off par défaut** parce que la relance qu'il suppose touche `ElytraFrequency`. |

Aucun de ces checks n'est contourné : le module n'émet **aucun paquet de position**, ne touche ni au timer ni au placement, et la seule chose qu'il décide est le contenu du regard, qui est précisément l'entrée publique de la simulation.

### 2.1 Le second levier, et il est par défaut : `experimental-checks: false`

Tout ce qui précède décrit un vol **légal** : élytre équipée, glisse déjà en cours. Le vol entretenu ne dépend donc pas d'un check d'élytre pour fonctionner. Mais il y a une seconde famille, celle du **démarrage**, et elle repose entièrement sur une porte ouverte de la config Grim — établie par OPEN-26 (`handoffs/OPEN-26/grim-bypasses.md` §0.1) sur le même clone `6cedb68` :

- `ExperimentalChecksFeature.java:30` lit `config.getBooleanElse("experimental-checks", false)` et `en.yml` ne le passe jamais à `true` : **tous** les checks marqués `experimental = true` sont inertes sur une install' par défaut ;
- `elytra/MissingElytra.java:14` est de ceux-là : démarrer un vol plané **sans élytre** (`!player.canGlide()`) n'est pas flaggé. Idem `WaterElytra.java:14` (dans l'eau), `VehicleElytra.java:14` (en véhicule), `LevitationElytra.java:15` (sous lévitation), `FlyingElytra.java:14` (vol créatif).

C'est **prouvé par le code** en tant que chemin : Grim ne voit pas ces départs. Ce qui reste **à confirmer en jeu**, et qui n'appartient pas à ce client, c'est la seconde moitié : est-ce que le serveur accepte lui-même le `START_FALL_FLYING` sans élytre ? Grim n'est pas le serveur, et un `START_FALL_FLYING` refusé par le serveur retombe côté client. Le module ne peut pas répondre à cette question : il envoie, il ne force rien.

D'où la séparation demandée : le **démarrage sans élytre** est un réglage à part, `start-without-elytra`, **off par défaut**, dans son propre groupe `Start`, avec `start-interval` (10 ticks). Sa cadence n'est pas cosmétique : `ElytraFrequency.java:35-47` flague deux `START_FLYING_WITH_ELYTRA` dans le même tick ou deux ticks consécutifs, et `start-interval` est borné à ≥ 2 ticks pour ne jamais tomber dans cette fenêtre. Le module n'envoie le départ que si l'emplacement de poitrine est **vide** d'élytre, ce qui exclut tout doublon avec le départ que vanilla envoie lui-même quand l'élytre est là.

## 3. Le module, tick par tick

Ce que voit le serveur pour un tick de croisière :

1. `TickEvent.Pre` (priorité 100, `:235-236`) : si le joueur glisse, n'est pas passager, est vivant, et que `ElytraBounce` ne possède pas la glisse (`:301-304`), le module calcule `yaw` (caméra, ou yaw verrouillé si `follow-camera` est off) et `pitch` (`cruise-pitch`, `climb-pitch` si saut, `descend-pitch` si accroupi).
2. Saut seul, sans touche de déplacement : le cap est retourné de 180° (`:265-267`), pour que la montée reste verticale au lieu de partir en arrière — même logique que zio (`NewGrimElytraFlyHandler.java:172-176`).
3. Le pitch passe dans l'asservissement (`:325-337`) : si une roquette est attachée, on ne touche à rien ; sinon, au-delà de `target-speed` (1,2 b/t ≈ 24 m/s), le pitch se redresse de `12.5°` par bloc/tick d'excès, borné à −30°.
4. Le regard part dans `RotationUtils.setRotationFull(this, 0, yaw, pitch, turn-speed)` (`:276`) — **la forme synchronisée**, la seule qui survive en vol : `RotationUtils.java:201-230` abandonne une visée non synchronisée quand le joueur glisse, et `MixinEntity.java:119-135` redirige `getYaw()`/`getPitch()` **à l'intérieur de** `getRotationVector()` vers `getMovementYaw()`/`getMovementPitch()`, qui ne renvoient une valeur que si `syncMovement` (`RotationUtils.java:590`, `:598`).
5. La roquette : `RocketBoost.earliestDeath(rocket)` (`Utils.java:826`) donne l'expiration la plus précoce de la roquette attachée ; à `rocket-lead` (2 ticks) près, `Utils.firework(mc, true)` (`Utils.java:144`) en allume une nouvelle. Le cooldown d'un tick évite deux tentatives sur le même tick.
6. `TickEvent.Post` (priorité −200, `:286-289`) : l'override de la touche saut, s'il a servi, est relâché.

**Pourquoi la roquette est alignée sans toucher à l'entité roquette** : vanilla applique l'impulsion d'une roquette attachée le long de `attachedToEntity.getLookAngle()` (prouvé par la cible du mixin de référence zio, `mixin/FireworkRocketEntityMixin.java`, qui vise `Lnet/minecraft/world/entity/LivingEntity;getLookAngle()`). `getLookAngle()` passe par `getRotationVector()`, donc par la redirection ci-dessus, donc par **exactement le yaw/pitch qui partent dans le paquet** (`getSentYaw() == currentYaw`, `getSentPitch() == currentPitch`, `RotationUtils.java:629`). Côté serveur, Grim prévoit le boost avec la même valeur (`CompensatedFireworks.java:42`, `ReachUtils.getLook(player, player.yaw, player.pitch)`). La réécriture de l'entité roquette que fait zio (`NewGrimElytraFlyHandler.java:67-71`) est donc inutile ici : rien ne peut désaligner l'impulsion locale de l'impulsion prédite, puisqu'elles lisent la même source.

**Anti-setback** : à la réception d'un `PlayerPositionLookS2CPacket` (yarn) / `ClientboundPlayerPositionPacket` (mojang), le module relâche la visée et gèle la direction pendant `setback-pause` ticks (20 par défaut, `:227-233`, `:249-253`). Après un setback, la position serveur et la position locale divergent : continuer à pousser dans la même direction ne fait qu'empirer l'écart. Le module rend la main et laisse le joueur se resynchroniser.

## 4. Réglages

Groupe principal : `cruise-pitch` (−1°), `climb-pitch` (−45°), `descend-pitch` (45°), `follow-camera` (on), `jitter` (1°), `turn-speed` (45°/tick). Groupe *Rocket* : `auto-rocket` (on), `rocket-lead` (2 ticks). Groupe *Limits* : `target-speed` (1,2 b/t), `speed-servo` (on), `setback-pause` (20 ticks). Groupe *Sprint Jump* : `sprint-jump` (**off**). Groupe *Start*, séparé du vol : `start-without-elytra` (**off**), `start-interval` (10 ticks, borné à ≥ 2 pour rester hors de la fenêtre d'`ElytraFrequency`).

Les deux limites demandées par le brief sont donc explicites et réglables : `target-speed` borne la vitesse tenue par l'asservissement, `setback-pause` est le garde anti-flag (0 le désactive). Les deux réglages qui touchent une porte ouverte de Grim (`sprint-jump` pour `exploit.allow-sprint-jumping-when-using-elytra`, `start-without-elytra` pour `experimental-checks: false`) sont isolés chacun dans leur groupe, éteints, et décrits avec le risque serveur qui reste hors de portée du client.

Les deux limites demandées par le brief sont donc explicites et réglables : `target-speed` borne la vitesse tenue par l'asservissement, `setback-pause` est le garde anti-flag (0 le désactive). `sprint-jump` est isolé dans son propre groupe et éteint, conformément à la règle du propriétaire : un comportement dont la justification dépend d'un réglage serveur (`exploit.allow-sprint-jumping-when-using-elytra`) ne s'active pas par défaut.

## 5. Non-duplication : la réponse honnête

- **`ElytraBounce` (2 624 lignes)** : il possède la relance au contact du sol (`shouldAutoJump()`) et c'est pour cela que le module lui **cède la glisse** quand elle est active (`:301-304`) ; il n'y a pas de recouvrement sur le vol entretenu, qui n'existe chez lui que pendant le rebond.
- **`ControlFly` (2 112 lignes)** : il fait déjà du vol plané tenu au pitch (`hover-pitch`, `ControlFly.java:743`, `:1308`), avec un asservissement vertical (`hoverServoPitch()`, `:1379-1387`) et un yaw anti-dérive (`:1389-1397`). **C'est un vrai recouvrement et je ne le cache pas.** Ce que ce module apporte de distinct : un asservissement sur la **vitesse horizontale** (pas sur `vy`), calé sur la table de prédiction Grim ; la suspension automatique quand une roquette brûle (parce que la roquette fixe la vitesse, §1) ; la relance de roquette à l'expiration la plus précoce ; et le gel après setback. Le réglage `sprint-jump` comme porte explicite vers l'impulsion que Grim laisse passer par défaut.
- **`GrimFireworkCharge` / `RocketBoost` / `ChestSwapGlide`** : réutilisés tels quels, aucune copie, aucun fichier partagé modifié (`Utils.firework`, `RocketBoost.earliestDeath`, `ChestSwapGlide.rawJumpDown`, `InputJumpOverride`).

Aucun fichier partagé n'a été touché : la PR ne modifie que les deux nouveaux modules, les deux `Bep.java` (une ligne d'enregistrement), `README.md` et les vingt catalogues i18n.

## 6. Ce que le module ne fait pas, volontairement

- **Pas de décollage automatique sur élytre.** `ElytraInput.java:33-34` exige `knownInput.jump()` sur un `START_FLYING_WITH_ELYTRA`, `GroundElytra.java:32` refuse une glisse commencée en se déclarant au sol, et `ElytraFrequency.java:35-47` compte les relances : un décollage initié par le client est la partie fragile du domaine, et c'est déjà le travail de `ControlFly` (déploiement auto) et d'`ElytraBounce`. Par défaut, le module ne prend donc le relais que sur une glisse **déjà en cours**. La seule exception est le groupe `Start` : `start-without-elytra`, off, qui envoie le départ lui-même quand l'emplacement de poitrine est vide d'élytre — c'est la variante « démarrage sans élytre » de §2.1, séparée du vol entretenu parce que son risque n'est pas le même (elle dépend de `experimental-checks: false`, et de la validation du serveur qui, elle, n'est pas acquise).
- **Pas de paquet de position forgé**, pas de téléport, pas de modification de timer.
- **Pas de boucle de rebond.** Avec `sprint-jump` allumé, le module ne force qu'un tick de saut au sol ; une vraie boucle de rebond re-armant la glisse à chaque tick se ferait prendre par `ElytraFrequency` (deux relances dans le même tick ou deux ticks consécutifs). Cette boucle reste le travail d'`ElytraBounce`, qui gère déjà le rythme. C'est une limite assumée, documentée dans la description du réglage.

## 7. Vérifications

**Compilation.** JDK 25 (`C:/Program Files/Eclipse Adoptium/jdk-25/jdk-25.0.1+8`), Gradle 9.8.0, Loom 1.19.7, `BUILD SUCCESSFUL` sur les six cibles :

| Cible | Tâche | Résultat |
|---|---|---|
| yarn 1.21.4 | `:v1_21_4:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.5 | `:v1_21_5:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.8 | `:v1_21_8:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.11 | `:v1_21_11:compileJava` | BUILD SUCCESSFUL |
| mojang 26.2 | `:v26_2:build` (compileJava, jar, validateAccessWidener) | BUILD SUCCESSFUL |
| mojang 26.3 | `:v26_3:build` (compileJava, jar, validateAccessWidener) | BUILD SUCCESSFUL |

**Surcharges de version.** Le module est un fichier neuf : `git ls-files '*GrimElytraFly.java'` ne renvoie que les deux nouveaux fichiers, il n'y a donc aucune copie à reporter dans `v1_21_4/5/8/11`, `v26_2` ou `v26_3`. Les fichiers partagés que le module appelle (`Utils.firework`, `RocketBoost.earliestDeath`, `ChestSwapGlide.rawJumpDown`, `RotationUtils`, `InputJumpOverride`, `ElytraBounce`) n'ont pas été modifiés.

**Audit mixins** (`~/.capy/work/audit_mixins.mjs`, cache Loom chaud dans les deux cas) :

| Cible | `main` @ 2c6df52 | branche |
|---|---|---|
| v1_21_11 | 654 références, 5 non résolues | 654, 5 |
| v1_21_8 | 642, 5 | 642, 5 |
| v1_21_5 | 627, 5 | 627, 5 |
| v1_21_4 | 626, 5 | 626, 5 |
| v26_2 / v26_3 | `no jar` (pas de jar Loom 26.x sur cette machine) | `no jar` |

Avant == après, à la référence près : la PR n'ajoute aucun mixin et n'en modifie aucun. Les 22 non résolues au total sont préexistantes et sans rapport (stubs optionnels `XaeroGuiMapCoordsMixin` et `ViaClientVehicleStorageMixin`, résolus contre `libs/`). La décompilation des mixins n'a pas lieu d'être ici : rien de ce qui touche la chaîne de mixins ne change.

**i18n.** 15 clés (le module, ses douze réglages d'origine, les deux du groupe `Start`) × 20 catalogues = 300 entrées, vérifiées présentes et non vides dans chacun, JSON revalidé après écriture, **ajouts seuls** (les seules lignes modifiées sont la virgule finale de l'ancienne dernière entrée).

## 8. Réserves

- **Rien n'a été testé en jeu.** Aucun client ni serveur Minecraft n'a été lancé sur ce projet ; toute la démonstration ci-dessus est une lecture de code (Grim 6cedb68, et les deux troncs du dépôt) plus une reproduction numérique de la récurrence de `PredictionEngineElytra`.
- Les valeurs de la table supposent une gravité de joueur de 0,08 et l'absence d'effet (lévitation, slow falling, stuck speed) : le cas slow-falling, traité par Grim (`PredictionEngineElytra.java:45-47`), n'est pas couvert par la table.
- Le point qui reste **à vérifier en jeu** : le comportement réel de `setRotationFull` sur un tick où le joueur rate le paquet de mouvement (le `turn-speed` de 45°/tick est une borne confortable, mais elle n'a pas été mesurée contre un serveur).
- L'alignement de la roquette est argumenté par la cible du mixin de zio (`LivingEntity;getLookAngle()`), pas par une lecture directe des sources vanilla (elles ne sont pas dans ce dépôt) : la formulation exacte est « l'axe de l'impulsion est le regard du joueur, que notre redirection contrôle ».

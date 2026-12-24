# OPEN-32 — ElytraFly « 2b2t » : vol entretenu prédit, dans `ControlFly`

## Verdict

Le vol entretenu à la roquette n'est **pas** un module séparé : il vit dans `ControlFly`, sous un groupe de réglages dédié `Grim Glide`, **off par défaut**. Le mode ne décide que **l'angle qui part sur le réseau** ; il ne forge aucun paquet de position, n'ajoute aucun mixin et ne modifie aucun fichier partagé. L'alignement de la roquette est structurel, parce que l'impulsion vanilla part de `getLookAngle()`, la même valeur que celle qui part dans le paquet de mouvement.

Quand `grim-glide` est éteint, `ControlFly` se comporte **exactement** comme avant : une seule branche ajoutée dans la boucle de tick, gardée par le réglage, et un compteur de setback qui ne fait qu'alimenter cette branche (`ControlFly.java:861`).

Le vol est tenu dans la fenêtre que Grim prédit : pitch de croisière à −1° (1,231 b/t, 24,6 m/s), roquette relancée avant extinction (1,665 b/t, 33,3 m/s, `vy ≈ 0`), et un asservissement de pitch qui redresse dès que la vitesse dépasse la cible. Le comportement est identique sur les **six** copies de `ControlFly` : `src/common/yarn`, `src/common/mojang`, `v1_21_4`, `v1_21_5`, `v1_21_8` (API `getPos()`) et `v26_3`.

Deux comportements reposent en plus sur une porte ouverte de la config Grim par défaut, et sont donc livrés comme des réglages **séparés, off** : `grim-sprint-jump` (l'impulsion que `exploit.allow-sprint-jumping-when-using-elytra: true` laisse passer) et `grim-start-without-elytra` (le démarrage sans élytre que `experimental-checks: false` laisse invisible). Ce qui est prouvé par le code et ce qui reste à confirmer en jeu est détaillé en §2 et §2.1.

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

Trois lectures, et c'est toute la conception du mode :

1. **Sans roquette, le pitch choisit la vitesse** : de 1,23 b/t à −1° à 0,50 b/t à −10°, soit ≈ 12,5° par bloc/tick. C'est la pente de l'asservissement (`GRIM_SERVO_SLOPE = 12.5`, `ControlFly.java:519`).
2. **Avec une roquette, ce n'est plus le pitch qui décide** : entre −1° et −5° la vitesse reste à 1,65 b/t (33 m/s) et `vy` reste au voisinage de 0. La roquette de `CompensatedFireworks.java:26-31` (`velocity += look*0.1 + (look*1.5 − velocity)*0.5`) écrase la dépendance au pitch. D'où la règle : l'asservissement de vitesse est **suspendu tant qu'une roquette est attachée** (`ControlFly.java:1675-1677`).
3. **Le vol « 2b2t » plat et rapide, c'est −1° + roquette** : 33 m/s, altitude tenue. C'est la valeur par défaut de `grim-cruise-pitch`.

Le pitch négatif n'est pas qu'une assiette : `:59-62` accélère encore le joueur quand le pitch est négatif, et `:53-56` le freine quand il descend. Le mode ne cherche donc pas à « compenser » la physique, il choisit l'entrée de la physique.

## 2. Ce que Grim vérifie, et pourquoi le mode passe

| Check | Ce qu'il regarde | Ce que voit le serveur avec le mode |
|---|---|---|
| `prediction/OffsetHandler` (`:105` seuil 0,001 ; `:106` setback immédiat 0,1) | l'écart entre le pas prédit et le pas reçu | le pas prédit est calculé **depuis le pitch envoyé** : le mode envoie d'abord l'angle, puis laisse vanilla produire le mouvement. L'écart reste l'erreur d'arrondi normale, pas un décalage construit. |
| `PredictionEngineElytra` (`:19-117`) | voir §1 | l'entrée est exactement celle que le mode a choisie : aucune position, aucun delta de vitesse n'est écrit à la main. |
| `elytra/ElytraFrequency` (`:35-47`) | deux `START_FLYING_WITH_ELYTRA` dans le même tick ou deux ticks consécutifs → flag, et setback si `!canSkipTicks()` (`:39-45`) | le mode **ne relance jamais** la glisse : il ne fait que la tenir. La seule relance possible est `grim-sprint-jump`, off par défaut, qui ne force qu'un tick de saut au sol (§4). Le départ du groupe `Start` est borné à ≥ 2 ticks d'intervalle pour rester hors de cette fenêtre, et il exige un appui neuf sur saut (§2.1). |
| `elytra/ElytraInput` (`:32-34`, `:48-49` ; non expérimental) | `[no release]` si le dernier paquet d'entrée connu a `jump = true` quand arrive le `START_FLYING_WITH_ELYTRA` ; `[no jump]` si le paquet de mise à jour suivant ne porte pas `jump = true` | pas de relance initiée par le mode dans le vol entretenu. Le seul départ envoyé (`grim-start-without-elytra`, off) exige un **appui neuf sur saut** : le dernier paquet d'entrée envoyé avait `jump = false`, la touche est tenue à l'envoi, et le paquet d'entrée du tick part après le départ et avant le mouvement avec `jump = true`. C'est l'ordre d'un vrai départ ; détail et cas écartés dans `reports/OPEN-38.md` §3.2. |
| `elytra/GroundElytra` (`:32`) | glisse commencée en se déclarant au sol | `tickStartGlide()` sort immédiatement si `onGround()` (`GrimGlide.java:554-590`, déplacé depuis `ControlFly`). |
| `aim/AimDuplicateLook` (`:29-30`) | `oldYaw == newYaw && oldPitch == newPitch` sur deux regards consécutifs | le pitch change dès que la physique change, et `grim-jitter` (1° par défaut, alterné, `ControlFly.java:1631-1633`) garantit qu'aucun yaw envoyé n'est identique au précédent. Le jitter reste dans la valeur **envoyée**, donc la prédiction porte sur le même nombre que le check. |
| `exploit.allow-sprint-jumping-when-using-elytra` (`config/en.yml:195`, lu à `MovementCheckRunner.java:773`) | quand il est `false`, Grim réécrit la position connue bonne par `0.6*0.91` (`:675`) | avec la valeur **par défaut `true`**, l'impulsion de sprint-jump est laissée intacte et la friction 0,99 la porte. C'est ce que documente `grim-sprint-jump`, **off par défaut** parce que la relance qu'il suppose touche `ElytraFrequency`. |

Aucun de ces checks n'est contourné : le mode n'émet **aucun paquet de position**, ne touche ni au timer ni au placement, et la seule chose qu'il décide est le contenu du regard, qui est précisément l'entrée publique de la simulation.

### 2.1 Le second levier, et il est par défaut : `experimental-checks: false`

Tout ce qui précède décrit un vol **légal** : élytre équipée, glisse déjà en cours. Le vol entretenu ne dépend donc pas d'un check d'élytre pour fonctionner. Mais il y a une seconde famille, celle du **démarrage**, et elle repose entièrement sur une porte ouverte de la config Grim — établie par OPEN-26 (`handoffs/OPEN-26/grim-bypasses.md` §0.1) sur le même clone `6cedb68` :

- `ExperimentalChecksFeature.java:30` lit `config.getBooleanElse("experimental-checks", false)` et `en.yml` ne le passe jamais à `true` : **tous** les checks marqués `experimental = true` sont inertes sur une install' par défaut ;
- `elytra/MissingElytra.java:14` est de ceux-là : démarrer un vol plané **sans élytre** (`!player.canGlide()`) n'est pas flaggé. Idem `WaterElytra.java:14` (dans l'eau), `VehicleElytra.java:14` (en véhicule), `LevitationElytra.java:15` (sous lévitation), `FlyingElytra.java:14` (vol créatif).

C'est **prouvé par le code** en tant que chemin : ces départs ne déclenchent aucun check **expérimental** de Grim. Attention toutefois : `elytra/ElytraInput` n'est **pas** expérimental et regarde, lui, la gestuelle du départ — `[no release]` si le dernier paquet d'entrée connu a `jump = true` au moment du `START_FLYING_WITH_ELYTRA` (`ElytraInput.java:32-34`), `[no jump]` si le paquet de mise à jour suivant n'a pas `jump = true` (`:48-49`). Le départ du module exige donc un appui neuf sur saut en l'air : le dernier paquet d'entrée envoyé avait `jump = false`, la touche est tenue à l'envoi, et le paquet d'entrée du tick, parti après le départ et avant le mouvement, porte `jump = true` (`reports/OPEN-38.md` §3.2). Ce qui reste **à confirmer en jeu**, et qui n'appartient pas à ce client, c'est la seconde moitié : est-ce que le serveur accepte lui-même le `START_FALL_FLYING` sans élytre ? Grim n'est pas le serveur, et un `START_FALL_FLYING` refusé par le serveur retombe côté client. Le mode ne peut pas répondre à cette question : il envoie, il ne force rien.

D'où la séparation demandée : le **démarrage sans élytre** est un réglage à part, `grim-start-without-elytra`, **off par défaut**, dans le même groupe mais distinct du vol, avec `grim-start-interval` (10 ticks, borné à ≥ 2 ticks par construction du réglage). Sa cadence n'est pas cosmétique : `ElytraFrequency.java:35-47` flague deux `START_FLYING_WITH_ELYTRA` dans le même tick ou deux ticks consécutifs. Le mode n'envoie le départ que si l'emplacement de poitrine est **vide** d'élytre, que le joueur est en l'air et qu'il vient d'appuyer sur saut (dernier paquet d'entrée avec `jump = false`, touche tenue) ; ces conditions excluent tout doublon avec le départ que vanilla envoie lui-même quand l'élytre est là, et l'appui neuf satisfait `ElytraInput` (`GrimGlide.java:554-590`, déplacé depuis `ControlFly`).

## 3. Ce que `ControlFly` faisait déjà, et ce que le groupe ajoute

C'est la question que le propriétaire a posée en refusant un second module, et la réponse est dans le fichier.

**Déjà là, avant cette PR** (`ControlFly` fait 2 112 lignes sur `main`) :

- un vol plané tenu au pitch : `hover-pitch` (`ControlFly.java:94`) consommé par `hoverServoPitch()` (`:1789-1796`), un asservissement **vertical** qui ramène `vy` vers 0 ;
- un yaw anti-dérive `antiDriftYaw()` (`:1797-1805`), qui oppose la dérive horizontale pour converger vers un arrêt, utilisé aux deux points d'hover (`:1515`, `:1532`) ;
- une cadence de roquette (`auto-firework`, `refreshRocketObservation`, `handleFirework`) et tout le harnais de vol (porpoise, garde-fou, park, chest swap, takeoff).

**Ajouté par le groupe `Grim Glide`** (aucun réglage existant renommé, aucune valeur par défaut changée) :

- un asservissement sur la **vitesse horizontale**, pas sur `vy` : la table de §1 est une fonction du pitch, donc c'est le pitch qui tient la vitesse (`grimServoed()`, `ControlFly.java:1675-1687`) ;
- la **suspension automatique** de cet asservissement quand une roquette brûle, parce que la roquette fixe la vitesse (`:1676`) ;
- la relance de roquette **à l'expiration la plus précoce** (`grimTickRocket()`, `:1694-1704`, via `RocketBoost.earliestDeath(FireworkRocketEntity)`) ;
- un pitch de montée / de descente par touches (saut −45°, accroupissement +45°) avec **cap retourné quand on monte sans touche de déplacement**, pour ne pas partir en arrière ;
- le **gel après setback** (`grim-setback-pause`), compté dans le bloc `PlayerPositionLookS2CPacket` / `ClientboundPlayerPositionPacket` déjà présent (`:1216-1218`) ;
- le jitter de yaw et la variante `grim-sprint-jump` / `grim-start-without-elytra`.

Le point de recouvrement est donc **réel mais pas total** : `ControlFly` tenait l'altitude, le groupe tient la **vitesse au pitch prédit** et la continuité de la poussée. C'est exactement la dette mesurée par OPEN-27, et c'est pourquoi le code est ici et pas ailleurs.

## 4. Le mode, tick par tick

Ce que voit le serveur pour un tick de croisière (la branche est unique : `ControlFly.java:861`) :

1. `TickEvent.Pre` : si `grim-glide` est allumé et que `grimCanHold()` passe (joueur présent, glisse en cours, vivant, pas passager, pas spectateur, ni `diveOwnsFlight()` ni `bounceOwnsGlide()`, pas de reprise `ElytraRecast`), `tickGrimGlide()` prend la main (`:1582-1644`) et **retourne** : les chemins hover / porpoise / park de `ControlFly` ne s'exécutent pas ce tick-là.
2. Le cap : celui de la caméra si `grim-follow-camera`, sinon celui verrouillé à l'activation. Saut seul sans touche de déplacement : cap retourné de 180° (`:1626-1628`), même logique que zio (`NewGrimElytraFlyHandler.java:172-176`).
3. Le pitch : `grim-cruise-pitch` / `grim-climb-pitch` / `grim-descend-pitch`, puis l'asservissement (`:1630`) qui, au-delà de `grim-target-speed` (1,2 b/t ≈ 24 m/s), redresse de 12,5° par bloc/tick d'excès, borné à −30° (`:1686`).
4. Le regard part dans `RotationUtils.setRotationFull(this, 0, yaw, pitch, grim-turn-speed)` (`:1636`) — **la forme synchronisée**, la seule qui survive en vol : `RotationUtils.java:201-230` abandonne une visée non synchronisée quand le joueur glisse, et `MixinEntity.java:119-135` redirige `getYaw()`/`getPitch()` **à l'intérieur de** `getRotationVector()` vers `getMovementYaw()`/`getMovementPitch()`, qui ne renvoient une valeur que si `syncMovement` (`RotationUtils.java:590`, `:598`).
5. La roquette : `RocketBoost.earliestDeath(rocket)` donne l'expiration la plus précoce de la roquette attachée ; à `grim-rocket-lead` (2 ticks) près, `ControlFly.handleFirework(Utils.prepareFirework(mc))` en allume une nouvelle. Un cooldown d'un tick évite deux tentatives sur le même tick (`:1694-1704`). Le mode ne crée donc jamais de roquette hors du chemin déjà emprunté par `ControlFly`.
6. `TickEvent.Post` : l'override de la touche saut, s'il a servi, est relâché au début du post-tick (`:1280-1285`) ; `resetGrim()` est appelé par `resetFlight()`, donc tout arrêt du module rend la main proprement.

**Pourquoi la roquette est alignée sans toucher à l'entité roquette** : vanilla applique l'impulsion d'une roquette attachée le long de `attachedToEntity.getLookAngle()` (prouvé par la cible du mixin de référence zio, `mixin/FireworkRocketEntityMixin.java`, qui vise `Lnet/minecraft/world/entity/LivingEntity;getLookAngle()`). `getLookAngle()` passe par `getRotationVector()`, donc par la redirection ci-dessus, donc par **exactement le yaw/pitch qui partent dans le paquet** (`getSentYaw() == currentYaw`, `getSentPitch() == currentPitch`, `RotationUtils.java:629`). Côté serveur, Grim prévoit le boost avec la même valeur (`CompensatedFireworks.java:42`, `ReachUtils.getLook(player, player.yaw, player.pitch)`). La réécriture de l'entité roquette que fait zio (`NewGrimElytraFlyHandler.java:67-71`) est donc inutile ici : rien ne peut désaligner l'impulsion locale de l'impulsion prédite, puisqu'elles lisent la même source.

**Anti-setback** : à la réception d'un `PlayerPositionLookS2CPacket` (yarn) / `ClientboundPlayerPositionPacket` (mojang), le compteur de pause est armé (`ControlFly.java:1216-1218`) ; pendant `grim-setback-pause` ticks (20 par défaut) la branche ne fait que relâcher la visée et rendre la main (`:1608-1612`). Après un setback, la position serveur et la position locale divergent : continuer à pousser dans la même direction ne fait qu'empirer l'écart.

## 5. Réglages

Tous les réglages du mode sont dans le groupe **`Grim Glide`** (`ControlFly.java:74`), et **tous** sont masqués tant que `grim-glide` est éteint (`.visible(this.grimGlide::get)`) :

| Réglage | Défaut | Rôle |
|---|---:|---|
| `grim-glide` | **off** | interrupteur maître du mode |
| `grim-cruise-pitch` | −1° | pitch de croisière, l'angle que Grim prédit presque à plat |
| `grim-climb-pitch` | −45° | pitch quand le saut est tenu (cap retourné si aucune touche de déplacement) |
| `grim-descend-pitch` | 45° | pitch quand l'accroupissement est tenu |
| `grim-follow-camera` | on | cap pris sur la caméra chaque tick ; off = cap verrouillé à l'activation |
| `grim-jitter` | 1° | degrés alternés ajoutés au yaw envoyé (`AimDuplicateLook`) |
| `grim-turn-speed` | 45°/tick | vitesse angulaire maximale de la visée |
| `grim-auto-rocket` | on | relance de roquette avant extinction |
| `grim-rocket-lead` | 2 ticks | avance sur l'expiration la plus précoce |
| `grim-target-speed` | 1,2 b/t | vitesse horizontale tenue par l'asservissement (≈ 24 m/s) |
| `grim-speed-servo` | on | redresse le pitch au-delà de la cible, suspendu sous roquette |
| `grim-setback-pause` | 20 ticks | gel après un déplacement serveur (0 le désactive) |
| `grim-sprint-jump` | **off** | un tick de saut au sol pour relancer la glisse (porte `exploit.allow-sprint-jumping-when-using-elytra`) |
| `grim-start-without-elytra` | **off** | envoie soi-même le départ quand la poitrine est vide d'élytre |
| `grim-start-interval` | 10 ticks | cadence des tentatives de départ (plancher 2 ticks : hors fenêtre `ElytraFrequency`) |

Les deux limites demandées par le brief sont donc explicites et réglables : `grim-target-speed` borne la vitesse tenue par l'asservissement, `grim-setback-pause` est le garde anti-flag (0 le désactive). Les deux réglages qui touchent une porte ouverte de Grim (`grim-sprint-jump` pour `exploit.allow-sprint-jumping-when-using-elytra`, `grim-start-without-elytra` pour `experimental-checks: false`) sont éteints et décrits avec le risque serveur qui reste hors de portée du client.

Le préfixe `grim-` n'est pas décoratif : il garantit qu'aucun réglage existant de `ControlFly` n'est renommé ni ne change de valeur par défaut, et que la recherche d'un réglage « grim » isole exactement ce mode dans l'interface.

## 6. Non-duplication : ce qui a été supprimé

- **Le module `grim-elytra-fly` n'existe plus.** `GrimElytraFly.java` (474 lignes yarn, 473 mojang), ses deux enregistrements dans `Bep.java`, sa ligne dans `README.md` et sa clé de description i18n ont été retirés de cette branche. Le commit initial de la PR les avait introduits, la branche les annule.
- **`ElytraBounce` (2 624 lignes)** : il possède la relance au contact du sol (`shouldAutoJump()`) et c'est pour cela que le mode lui **cède la glisse** quand elle est active (`ControlFly.java:1654`) ; il n'y a pas de recouvrement sur le vol entretenu, qui n'existe chez lui que pendant le rebond.
- **`ControlFly`** : c'est le logement choisi, cf. §3. Le recouvrement partiel est assumé et la partie propre au mode est isolée dans ses méthodes `grim*` (`:1582-1775`), plus une branche unique dans la boucle de tick (`:861`).
- **`GrimFireworkCharge` / `RocketBoost` / `ChestSwapGlide` / `RotationUtils` / `InputJumpOverride`** : réutilisés tels quels, aucune copie, aucun fichier partagé modifié.

Fichiers touchés par la PR : six copies de `ControlFly.java`, les vingt catalogues i18n, les deux `Bep.java` (retrait), `README.md` (retrait), la suppression de `GrimElytraFly.java` dans les deux troncs, et `reports/OPEN-32.md`.

## 7. Ce que le mode ne fait pas, volontairement

- **Pas de décollage automatique sur élytre.** `ElytraInput.java:32-34, 48-49` exige le saut relâché avant le `START_FLYING_WITH_ELYTRA` et tenu sur le paquet de mise à jour suivant, `GroundElytra.java:32` refuse une glisse commencée en se déclarant au sol, et `ElytraFrequency.java:35-47` compte les relances : un décollage initié par le client est la partie fragile du domaine, et c'est déjà le travail du déploiement auto de `ControlFly` et d'`ElytraBounce`. Par défaut, le mode ne prend donc le relais que sur une glisse **déjà en cours**. La seule exception est `grim-start-without-elytra`, off, la variante « démarrage sans élytre » de §2.1, séparée du vol entretenu parce que son risque n'est pas le même : elle n'envoie son départ que sur un appui neuf sur saut en l'air, pour passer `ElytraInput`.
- **Pas de paquet de position forgé**, pas de téléport, pas de modification de timer.
- **Pas de boucle de rebond.** Avec `grim-sprint-jump` allumé, le mode ne force qu'un tick de saut au sol ; une vraie boucle de rebond re-armant la glisse à chaque tick se ferait prendre par `ElytraFrequency`. Cette boucle reste le travail d'`ElytraBounce`, qui gère déjà le rythme.
- **Pas de réglage existant renommé, pas de défaut changé.** Le groupe est additif et son maître est éteint : hors activation, `ControlFly` est bit pour bit le module de `main`.

## 8. Vérifications

**Compilation.** JDK 25 (`C:/Program Files/Eclipse Adoptium/jdk-25/jdk-25.0.1+8`), Gradle 9.8.0, Loom 1.19.7, `BUILD SUCCESSFUL` sur les six cibles :

| Cible | Tâche | Résultat |
|---|---|---|
| yarn 1.21.4 | `:v1_21_4:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.5 | `:v1_21_5:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.8 | `:v1_21_8:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.11 | `:v1_21_11:compileJava` | BUILD SUCCESSFUL |
| mojang 26.2 | `:v26_2:build` (compileJava, jar, validateAccessWidener) | BUILD SUCCESSFUL |
| mojang 26.3 | `:v26_3:build` (compileJava, jar, validateAccessWidener) | BUILD SUCCESSFUL |

**Surcharges de version.** `git ls-files '*ControlFly.java'` renvoie six fichiers, et les six portent le groupe : `src/common/yarn`, `src/common/mojang`, `v1_21_4`, `v1_21_5`, `v1_21_8`, `v26_3`. Les trois copies `v1_21_4/5/8` diffèrent du tronc yarn **uniquement** par `getPos()` au lieu de `getEntityPos()` (trois sites, hors du code ajouté) ; `v26_3` diffère du tronc mojang **uniquement** par `player.swing(hand, SwingAnimation.DEFAULT, false)` au lieu de `ServerboundSwingPacket`. Le port mojang adapte les seuls noms d'API : `isFallFlying()`, `isPassenger()`, `onGround()`, `isInWater()`, `getYRot()`, `getDeltaMovement()`, `lengthSqr()`, `Mth.wrapDegrees`/`Mth.clamp`, `mc.level.entitiesForRendering()`, `getInventory().getItem(38).is(Items.ELYTRA)` et `ServerboundPlayerCommandPacket.Action.START_FALL_FLYING`.

**Audit mixins** (`~/.capy/work/audit_mixins.mjs`, cache Loom chaud dans les deux cas) :

| Cible | `main` @ 2c6df52 | branche |
|---|---|---|
| v1_21_11 | 654 références, 5 non résolues | 654, 5 |
| v1_21_8 | 642, 5 | 642, 5 |
| v1_21_5 | 627, 5 | 627, 5 |
| v1_21_4 | 626, 5 | 626, 5 |
| v26_2 / v26_3 | `no jar` (pas de jar Loom 26.x sur cette machine) | `no jar` |

Avant == après, à la référence près : la PR n'ajoute aucun mixin et n'en modifie aucun. Les 22 non résolues au total sont préexistantes et sans rapport (stubs optionnels `XaeroGuiMapCoordsMixin` et `ViaClientVehicleStorageMixin`, résolus contre `libs/`).

**i18n.** `scripts/check-i18n.py` (la vérification de la CI) passe pour les dix langues : les comptes de clés manquantes restent à leur base (`ja_jp` 33, `pl_pl` 65, `zh_cn` 22, etc.), le groupe n'ajoutant à chaque catalogue que ses propres descriptions.

**i18n (détail).** Le groupe ajoute **une** clé, sa description maître (`Drive the glide from the pitch Grim predicts…`), présente dans les vingt catalogues et traduite (fr, de, es, ja, pl, pt, ru, tr, uk, zh). La clé de description du module supprimé a été retirée des vingt catalogues ; aucune autre clé n'a été touchée, JSON revalidé après écriture, ajouts seuls pour le reste. Les descriptions détaillées de `ControlFly` restent individuelles et regroupées visuellement par le groupe.

## 9. Réserves

- **Rien n'a été testé en jeu.** Aucun client ni serveur Minecraft n'a été lancé sur ce projet ; toute la démonstration ci-dessus est une lecture de code (Grim `6cedb68`, et les deux troncs du dépôt) plus une reproduction numérique de la récurrence de `PredictionEngineElytra`.
- Les valeurs de la table supposent une gravité de joueur de 0,08 et l'absence d'effet (lévitation, slow falling, stuck speed) : le cas slow-falling, traité par Grim (`PredictionEngineElytra.java:45-47`), n'est pas couvert par la table.
- Le point qui reste **à vérifier en jeu** : le comportement réel de `setRotationFull` sur un tick où le joueur rate le paquet de mouvement (le `grim-turn-speed` de 45°/tick est une borne confortable, mais elle n'a pas été mesurée contre un serveur), et la coexistence du mode avec les chemins hover / porpoise de `ControlFly` quand le joueur bascule d'une touche à l'autre.
- L'alignement de la roquette est argumenté par la cible du mixin de zio (`LivingEntity;getLookAngle()`), pas par une lecture directe des sources vanilla (elles ne sont pas dans ce dépôt) : la formulation exacte est « l'axe de l'impulsion est le regard du joueur, que notre redirection contrôle ».

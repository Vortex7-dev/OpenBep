# OPEN-38 — `GrimGlide` : module dédié, réglage `swap`, utilitaires partagés

## Verdict

Le mode Grim de `ControlFly` est **sorti dans son propre module**, `GrimGlide`, off par défaut, disponible sur les six cibles (`src/common/yarn`, `src/common/mojang`, `v1_21_4`, `v1_21_5`, `v1_21_8`, `v26_3`). Il porte les **14 réglages** du groupe `Grim Glide` avec **exactement les mêmes noms et les mêmes valeurs par défaut**, plus un réglage neuf, **`swap`** (défaut `true`), qui branche le `ChestSwapGlide` du module sur `BepSettings::chestSwapInterval`.

`ControlFly` perd **exactement** ces 15 réglages (14 + le maître `grim-glide`) et **rien d'autre** : les 28 réglages restants gardent leur nom et leur défaut (relevé comparé ligne à ligne, §4). Aucun réglage n'a été renommé ni re-défaulté, et l'extraction ne change pas le comportement du vol : sur les dix méthodes déplacées, **10/20 paires sont byte-identiques** entre l'ancien `ControlFly` et le nouveau `GrimGlide`, et les cinq différences restantes sont chacune un ajout identifié et motivé (§5).

Le module **s'efface** quand `ControlFly` est allumé : `ControlFly` continue d'appeler la même méthode, à la même place dans son tick (`ControlFly.java:667`), et `GrimGlide` ne se conduit plus lui-même. Tout seul, il se conduit depuis son propre `TickEvent.Pre` (`GrimGlide.java:261-291`), donc **l'activier à la main suffit** — c'est l'interrupteur du module qui est le maître, il n'y a pas de réglage `grim-glide` en double.

Ce rapport est une preuve **par le code et par le bytecode**. **Rien n'a été lancé en jeu** : ni client, ni serveur, sur aucune des six cibles.

## 1. Où sont les choses maintenant

| Rôle | Avant | Après |
|---|---|---|
| Décision d'angle + roquette + départ | `ControlFly` (groupe `Grim Glide`) | `GrimGlide` |
| Tick | `ControlFly.onTick` → `tickGrimGlide()` | `ControlFly.onTick` → `grim.tick(...)` (identique), ou `GrimGlide.onTick` en autonome |
| Réglages | `sgGrim` (15) | 5 groupes : `General`, `Rocket`, `Limits`, `Sprint Jump`, `Start` |
| Serveur de vol pour `ControlFly` | champs privés | `glideYielded()` / `glideBlocked()` / `lightFireworkForGrim()` (`ControlFly.java:1196-1213`) |

Le module ne décide toujours **que l'angle qui part sur le réseau** : `RotationUtils.setRotationFull(this, 0, yaw, pitch, grim-turn-speed)` (`GrimGlide.java:384`). Il ne forge aucun paquet de position, n'ajoute aucun mixin, ne touche à aucun fichier partagé en dehors des deux utilitaires neufs et du partage de `Utils`.

## 2. Le réglage `swap`

`swap` (booléen, défaut `true`, groupe `Rocket`) arme le `ChestSwapGlide` du module :

```java
this.glideSwap.tick((Boolean)this.grimSwap.get() && !this.mc.player.isOnGround());   // GrimGlide.java:350
```

- Même machinerie que `ControlFly` : `new ChestSwapGlide(this, BepSettings::chestSwapInterval, this::flightContext)` (`GrimGlide.java:202`), donc le même intervalle (`chest-swap-interval`, onglet BepHax) et les mêmes paquets silencieux.
- Le départ sans élytre **défère** au swap : `this.glideSwap.isEngaged()` figure dans la garde de `tickStartGlide()` (`GrimGlide.java:564`), on ne démarre jamais une glisse pendant que le swap cache l'élytre.
- `ChestSwapGlide` s'auto-arbitre sur un singleton (`instance = this` à l'engagement, `instance = null` à la restitution, `ChestSwapGlide.java:688` / `:833`) : deux instances ne peuvent pas s'engager en même temps. C'est ce qui rend inoffensif le fait que `ControlFly` et `GrimGlide` en possèdent chacun une — mais **ce n'est pas vérifié en jeu** (§7).
- Le swap est **relâché** dès que le module ne tient plus la glisse : `glideSwap.tick(false)` est appelé quand la glisse s'arrête (joueur mort, véhicule, plus de vol plané), quand `grimCanHold()` devient faux, quand un autre module tient la visée, et quand `ControlFly` conduit hors condition de vol (`GrimGlide.onTick` / `tick`).
- Côté affichage, le son d'armure passe par `ControlFly.mutesElytraSound()`, qui exige `ControlFly.isActive()` et lit `mute-elytra-sound` (`ControlFly.java:1215`) : couplage assumé, aucun réglage ajouté, et le module ne coupe rien quand `ControlFly` est éteint.

i18n : **deux** clés ajoutées, la description du module et celle de `swap`, dans les **20** catalogues (10 par arbre), en ajout seul (§6).

## 3. Ce que le serveur voit, tick par tick

### 3.1 L'angle

Grim ne simule pas « un joueur qui vole », il simule la trajectoire que produisent **le yaw et le pitch du dernier paquet de regard** :

- `predictionengine/MovementCheckRunner` construit le pas avec `PredictionEngineElytra.getElytraMovement(player, start, ReachUtils.getLook(player, player.yaw, player.pitch))`.
- `PredictionEngineElytra.java:20` lit `player.pitch`, `:36-70` en dérive portance, gravité, freinage, piqué et alignement horizontal, `:79` relit `getLook(player, player.yaw, player.pitch)`.

Le module ne fait donc que choisir **l'entrée** de cette physique : une requête de rotation par tick, comme le faisait le groupe dans `ControlFly`. Le pitch envoyé est borné par les plages des réglages (`[-90, 90]`, `[-90, 0]`, `[0, 90]`), ce qui exclut le seul check de rotation brut de Grim :

- `checks/impl/badpackets/BadPacketsD.java:12` — « Sent an invalid rotation pitch outside the -90 to 90 range », testé à `:26`.
- `checks/impl/aim/AimDuplicateLook.java:29-31` — flag si `oldYaw == newYaw && oldPitch == newPitch`. C'est exactement la raison d'être de `grim-jitter` (`GrimGlide.java:97-107`) : deux regards consécutifs ne sont jamais identiques. Défaut 1°, alterné.

L'ordre des paquets n'est pas touché : la rotation part par le même chemin que le reste des modules (`RotationUtils`), c'est-à-dire dans le paquet de déplacement vanilla, pas dans un paquet séparé.

### 3.2 Le départ de glisse (`grim-start-without-elytra`, off par défaut)

`tickStartGlide()` (`GrimGlide.java:554-590`) envoie `START_FALL_FLYING` au plus une fois tous les `grim-start-interval` ticks (défaut 10, plancher 2), seulement en l'air, jamais avec un véhicule, jamais dans l'eau, jamais au sol, jamais pendant le swap, jamais avec un écran ouvert, jamais en spectateur ni sous l'effet Lévitation.

**Chaque départ exige un nouvel appui sur saut en l'air.** Grim `e3201a0` a le check `checks/impl/elytra/ElytraInput.java` (non expérimental, actif par défaut sur les clients 1.21.2+) : sur `START_FLYING_WITH_ELYTRA`, il flague `[no release]` si son `knownInput.jump()` est vrai, sinon il attend le prochain paquet de mise à jour (mouvement, fin de tick ou transaction) et flague `[no jump]` si `knownInput.jump()` n'est pas vrai. L'ordre vanilla correspond : `LocalPlayer.tick()` appelle `super.tick()` (dont `aiStep()` envoie le départ quand le saut est neuf) **avant** d'envoyer le paquet d'entrée (`ServerboundPlayerInputPacket` / `PlayerInputC2SPacket`, seulement quand l'entrée change) et avant le paquet de mouvement. Le module reproduit cet ordre au `Pre` : il n'envoie le départ que si le dernier paquet d'entrée envoyé avait `jump = false` (`InventoryManager.getInstance().getServerInput().jump()`, lu sur le paquet réellement parti), si la touche de saut est tenue maintenant (`ChestSwapGlide.rawJumpDown()`) et si aucune autre mécanique ne force le saut à faux pour ce tick (`InputJumpOverride.get()` différent de `FALSE`). Le paquet d'entrée du tick, envoyé plus tard par vanilla, porte alors `jump = true` après notre départ et avant le mouvement. Un saut déjà maintenu ne déclenche rien : il faut relâcher puis rappuyer, comme pour un vrai départ.

- `checks/impl/elytra/ElytraFrequency.java:33-41` — deux `START_FLYING_WITH_ELYTRA` dans le même tick ou deux ticks consécutifs = flag, avec annulation du paquet. D'où le plancher de 2 ticks et le défaut à 10.
- `checks/impl/elytra/MissingElytra.java:14` — « Started gliding without an elytra », **`experimental = true`**. Le check n'est armé que si les checks expérimentaux sont activés (`ExperimentalChecksFeature` → `config.getBooleanElse("experimental-checks", false)`), donc invisible sur une config Grim par défaut. C'est la porte ouverte sur laquelle repose ce réglage, et **elle ne dépend pas de nous** : seul le serveur peut refuser le départ. Le réglage reste **off par défaut** pour cette raison.
- `checks/impl/elytra/GroundElytra.java:28`, `FlyingElytra.java:14` (`experimental`), `ElytraAlreadyGliding.java:11` — les trois autres portes du même paquet ; les gardes (`isGliding`, `isOnGround`, `isTouchingWater`, `hasVehicle`) les referment côté client. La Lévitation est aussi gardée (`LevitationElytra`, expérimental).

### 3.3 La roquette

Aucun paquet n'est ajouté : allumer une fusée passe par le chemin vanilla déjà utilisé par `ControlFly` (interaction main + swing), soit `ControlFly.handleFirework(...)` via `lightFireworkForGrim()` (`ControlFly.java:1211`) quand `ControlFly` conduit, soit `Utils.firework(mc, false)` en autonome (`GrimGlide.java:511`). Le `swingHand` de `Utils.lightFirework` **n'est pas** fusionné avec `lightRocket` : les deux chemins diffèrent (`v26_3` utilise `player.swing(hand, SwingAnimation.DEFAULT, false)`), et les fusionner changerait l'animation.

L'alignement de la roquette est structurel, il n'y a rien à envoyer :

- `utils/latency/CompensatedFireworks.java:26-31` — `boost(velocity, look)` : l'impulsion est calculée depuis **le regard reçu**. Le pitch envoyé est donc aussi le pitch de la poussée.
- `CompensatedFireworks.java:20` / `:50` — l'ensemble `activeFireworks` est exactement ce que `AttachedFirework.collect(...)` observe côté client (une fusée vivante dont `getAttachedToEntity() == player`), et `RocketLaunchTracker` (partagé `src/common/shared`) compte dessus pour sa cadence.

Un raté d'allumage ne part pas en boucle : `lightRocket()` arme `grimRocketCooldown = 5` (`GrimGlide.java:515`), la même temporisation que `fireworkRetryTicks = 5` dans `ControlFly`.

### 3.4 L'échange d'élytres (`swap`)

C'est la machinerie `ChestSwapGlide` déjà livrée : clics d'inventaire silencieux, intervalle `chest-swap-interval`. Checks concernés, tous **expérimentaux** sauf le dernier :

- `checks/impl/multiactions/MultiActionsC.java:14` — « Clicked in inventory while moving » (`experimental = true`).
- `checks/impl/packetorder/PacketOrderK.java:17` — ordre ouverture/clic/fermeture d'inventaire.
- `checks/impl/packetorder/PacketOrderG.java:18` — gestion de barre d'action pendant une autre action.
- `checks/impl/inventory/…` — cohérence des clics (aucun nouveau type de clic n'est introduit).

Le module n'ajoute aucun paquet à ce chemin : `swap` ne fait qu'appeler `tick(armed)` sur la même classe, avec le même intervalle.

## 4. Les réglages : rien de renommé, rien de re-défaulté

Relevé automatique (nom → défaut) des réglages de `v26_3/…/ControlFly.java` avant/après, et de `GrimGlide` :

| | avant | après |
|---|---:|---:|
| réglages de `ControlFly` | 43 | 28 |
| retirés | — | exactement les 15 `grim-*` |
| ajoutés | — | aucun |
| modifiés | — | aucun (`mute-elytra-sound` est un artefact du parseur : son bloc n'apparaît dans aucun hunk du diff) |

Les 14 réglages repris dans `GrimGlide` ont tous **le défaut d'origine** (−1.0, −45.0, 45.0, true, 1.0, 45.0, true, 2, 1.2, true, 20, false, false, 10) ; `swap` est le seul neuf (`true`). Le groupe `Grim Glide` de `ControlFly` disparaît, remplacé par cinq groupes dans le module.

## 5. Compatibilité de comportement, prouvée sur le bytecode

Méthode : `javap -c -p` sur les classes compilées **avant** (arbre à `HEAD`, `:v26_3:build` + `:v1_21_8:compileJava`, classes archivées) et **après** (arbre courant). Les indices de pool de constantes sont normalisés, les commentaires de symboles ignorés. Même résultat sur les deux familles de mappings.

| `ControlFly` (avant) | `GrimGlide` (après) | instructions | verdict |
|---|---|---|---|
| `grimBasePitch(boolean, boolean)` | idem | 22 → 22 | **identiques** |
| `grimServoed(float)` | idem | 41 → 41 | **identiques** |
| `grimHorizontalSpeed()` | idem | 19 → 19 | **identiques** |
| `grimRocketRemaining()` | idem | 11 → 11 | **identiques** |
| `grimTickSprintJump()` | idem | 23 → 23 | **identiques** |
| `tickGrimGlide()` | `tick(Set<Integer>)` | 204 → 209 | 5 instructions en plus (mesuré sur l'extraction initiale ; les appels de libération du swap ajoutés en §8 ajoutent quelques instructions) |
| `grimCanHold()` | idem | 56 → 54 | 2 en moins |
| `grimTickRocket()` | idem | 44 → 41 | 3 en moins |
| `grimAttachedRocket()` | idem | 45 → 9 | 36 en moins |
| `grimTickStartGlide()` | `tickStartGlide()` | 92 → 93 | 1 en plus (mesuré sur l'extraction ; le contrôle d'entrée ajouté depuis, §3.2, ajoute des instructions) |

Les cinq écarts, un par un :

1. **`tick` (+5)** : la garde `isActive()` en tête (indispensable pour tourner seul), puis `yieldTo()` qui remplace la séquence « j'éteins le pilotage de `ControlFly` » (`clearGuarded` / `clearPark` / `porpoise*` / `glideSwap.tick(false)`, déplacée dans `ControlFly.glideYielded()`, `ControlFly.java:1196`), et `blocked(reason)` qui remplace l'écriture directe de `controlBlocked`. Le corps de décision (pitch, jitter, lacet inversé, `setRotationFull`, roquette, sprint-jump) est instruction pour instruction le même.
2. **`grimCanHold` (−2)** : `GlideOwnership.bounceOwnsGlide()` / `diveOwnsFlight()` remplacent les deux lookups de modules inline ; la séquence de prédicats est la même, seules les cibles de saut changent.
3. **`grimTickRocket` (−3)** : extraction de `lightRocket()`.
4. **`grimAttachedRocket` (−36)** : délégation à `AttachedFirework.first(...)` (dédoublonnage, §6).
5. **`tickStartGlide` (+1)** : `isActive()` remplace la lecture du réglage `grim-glide` supprimé ; le contrôle d'entrée ajouté depuis (§3.2 : dernier paquet d'entrée, touche tenue, écran, spectateur, Lévitation) s'ajoute à la garde.

## 6. Dédoublonnage : seulement ce qui a deux appelants réels

| utilitaire | appelants | contenu |
|---|---|---|
| `bep.hax.util.AttachedFirework` | **`ControlFly`** (`refreshRocketObservation`, `ControlFly.java:1065`) + **`GrimGlide`** (`collect` et `first`) | la même boucle « fusées vivantes attachées au joueur » |
| `bep.hax.util.GlideOwnership` | `ControlFly` (2 délégations) + `GrimGlide` (`grimCanHold`) | `bounceOwnsGlide()` / `diveOwnsFlight()` |
| `bep.hax.util.InputKeys` | `ControlFly` (`movementKeys` supprimée, 2 appels) + `GrimGlide` (`movement(...)`) | les 4 touches de déplacement projetées sur un yaw |
| `ChestPieces.usableGlider` (existant) | `ControlFly`, `ElytraRecast`, `ChestSwapGlide` (tous arbres) | remplace le doublon `usableElytra` de `ControlFly` |

Volontairement **non** fusionnés, et pourquoi :

- **Le servo de pitch** (`grimServoed`) n'a qu'un appelant.
- **`RocketBoost.findAttachedRocket()`** (`RocketBoost.java:807-822`) choisit la fusée **dont l'expiration est la plus tardive**, alors que `AttachedFirework.first` renvoie la première rencontrée : ce ne sont pas les mêmes fonctions, `RocketBoost` garde la sienne.
- **`ControlFly.lightRocket` vs `Utils.lightFirework`** : le second porte le `swingHand` et la garde d'item, et `v26_3` utilise `player.swing(hand, SwingAnimation.DEFAULT, false)`. Fusionner changerait l'animation et les paquets.

## 7. Vérification, et ce qui reste non vérifié

**Compilation** (JDK 25, verrou partagé, `~/.capy/work/gradle-locked.sh`) :

| cible | commande | résultat |
|---|---|---|
| `v26_3` | `:v26_3:build` | ✅ `BUILD SUCCESSFUL` |
| `v26_2` | `:v26_2:build` | ✅ `BUILD SUCCESSFUL` |
| `v1_21_4` | `:v1_21_4:compileJava` | ✅ |
| `v1_21_5` | `:v1_21_5:compileJava` | ✅ |
| `v1_21_8` | `:v1_21_8:compileJava` | ✅ |
| `v1_21_11` | `:v1_21_11:compileJava` | ✅ |

Les six cibles compilent, `v1_21_11` compris : la CI GitHub (`Build`) était verte sur la tête `bc831ef` (branche réécrite sans les pieds de commit Freebuff), et les six cibles ont été recompilées en local (JDK 25) sur la tête de ce passage.

**i18n** : la description de `grim-start-without-elytra` est réécrite dans les **20** catalogues (une ligne remplacée par catalogue : nouvelle clé anglaise, traduction dans les dix langues, même ordre de clés, valeurs des autres clés inchangées), et `python3 scripts/check-i18n.py` sort à **0**. Les ajouts antérieurs restent ceux de la PR : description du module, de `swap` et des réglages de `Start`, en ajout seul.

**Réserve explicite** : aucun client ni serveur n'a été lancé. Quatre points ne sont donc **pas** prouvés en jeu et sont à vérifier au premier vol :

1. **L'arbitrage des deux `ChestSwapGlide`** (`ControlFly` + `GrimGlide`) quand les deux modules sont allumés : le singleton doit éviter l'engagement simultané, mais personne ne l'a observé.
2. **Le couplage du son** : `GrimGlide` coupe les sons d'armure via le réglage `mute-elytra-sound` de `ControlFly`, donc il ne coupe rien quand `ControlFly` est éteint.
3. **Le mode réellement autonome** (module seul, `ControlFly` off) : la rotation est émise par `GrimGlide` lui-même, donc elle change de propriétaire dans `RotationUtils` ; aucune autre boucle ne doit la révoquer.
4. **Le départ sans élytre** : il dépend maintenant d'un appui neuf sur saut (dernier paquet d'entrée avec `jump = false`, touche tenue) ; l'ordre `START_FALL_FLYING` → paquet d'entrée → mouvement qui doit passer `ElytraInput` n'a pas été observé sur un vrai serveur, ni par le chemin `ControlFly` ni par le chemin autonome.

## 8. Mises à jour après la revue

- **Fusion de `main`** : la branche est mise à jour sur `main` par un commit de fusion. Le conflit `modify/delete` sur `v1_21_4`, `v1_21_5` et `v1_21_8` `ControlFly.java` est résolu en acceptant leur suppression, déjà faite par #30 ; le seam `BepCompat` couvre ces cibles. Les copies restantes sont `src/common/yarn`, `src/common/mojang` et `v26_3`.
- **Swap libéré** : `GrimGlide` appelle `glideSwap.tick(false)` dès qu'il ne tient plus la glisse (fin de glisse, mort, véhicule, `grimCanHold()` faux, visée prise par un autre module, ou `ControlFly` actif hors condition de vol).
- **Son** : `ControlFly.mutesElytraSound()` exige maintenant `ControlFly.isActive()` ; `GrimGlide` seul ne coupe plus les sons d'armure.
- **i18n** : description du module ajoutée aux 20 catalogues (traduite dans les 10 langues), en plus de celle de `swap`.
- **Predicate partagé** : `ControlFly.drivesGrimGlide()` (yarn, mojang, `v26_3`) porte la condition exacte qui appelle `grim.tick(...)` ; `GrimGlide` s'en sert pour savoir s'il doit libérer son swap. Les deux côtés ne peuvent plus diverger.
- **README** : ligne `grim-glide` déplacée du tableau BepHunt vers le tableau Bephax, sa vraie catégorie (`Bep.CATEGORY`). Après fusion de `main` (#31, `SpearLunge`), compteurs remis à jour : 77 modules (54 lignes Bephax / 23 lignes BepHunt), 76 sur 1.21.4, 1.21.5 et 1.21.8, 73 sur 26.x.
- **Références de lignes** : remises sur la tête actuelle (`GrimGlide.java` et `ControlFly.java`, arbre yarn).
- **Grim `e3201a0`** : `tickStartGlide()` exige un appui neuf sur saut (dernier paquet d'entrée avec `jump = false`, touche tenue, pas d'override à `FALSE`) pour passer `ElytraInput` (non expérimental), et garde en plus le spectateur, les écrans ouverts et la Lévitation (`LevitationElytra`, expérimental). Description du réglage réécrite dans les 20 catalogues.
- **`v1_21_11`** : la ligne « déjà cassée » était fausse ; la cible compile (CI verte et compilation locale des six cibles sur la branche fusionnée).

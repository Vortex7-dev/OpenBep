# OPEN-36 — Lunge de lance : le dash que le serveur calcule, dans `TridentFly`

## Verdict

Le dash d'une **lance enchantée Lunge** n'est pas une vélocité client : le client n'envoie que le **STAB vanilla** (`ServerboundPlayerActionPacket.Action.STAB`), et le serveur en tire l'impulsion à partir du **regard qu'il détient déjà** et du **niveau d'enchantement**. Le groupe de réglages `Spear Lunge`, **off par défaut**, ajouté à `TridentFly` sur le tronc mojang, ne fabrique donc rien : il attend que la charge serveur soit pleine, met un regard **à plat** sur le réseau au tick du stab, envoie le STAB au `Post` (donc après le paquet de mouvement de ce tick), puis le swing que vanilla 26.2 envoie lui-même après le stab. Le dash arrive ensuite comme un `ENTITY_VELOCITY` du serveur, exactement comme pour un joueur vanilla.

Preuves lues dans les jars Loom des deux cibles (`26.2`, `26.3`) et dans Grim `6cedb68` :

- `net/minecraft/client/Minecraft.startAttack()` (26.2) : `getItemInHand(MAIN_HAND)` → `isItemEnabled` → **`cannotAttackWithItem(stack, 0)`** → `get(DataComponents.PIERCING_WEAPON)` → `gameMode.piercingAttack(...)` → **`player.swing(MAIN_HAND)`**. Le swing part **après** le STAB, et c'est ce que reproduit `StabSwing`.
- `net/minecraft/client/multiplayer/MultiPlayerGameMode.piercingAttack(...)` : 26.2 = `ensureHasSentCarriedItem`, envoi du STAB, `player.onAttack()`, `player.postPiercingAttack()`, `piercingWeapon.makeSound(player)` — **aucun swing** ; 26.3 = la même chose **plus** `player.swing(MAIN_HAND, SwingAnimation, false)`. Sur 26.3, `ServerboundSwingPacket` n'existe plus dans le jar (0 entrée, contre 1 sur 26.2) : l'animation part du serveur.
- `net/minecraft/world/item/Item$Properties.spear(...)` : `MINIMUM_ATTACK_CHARGE = 1.0f` (offset 211-218 : `DataComponents.MINIMUM_ATTACK_CHARGE` puis `fconst_1`), **identique sur 26.2 et 26.3**. Avec `Player.cannotAttackWithItem(stack, 0)` = `min = getOrDefault(MINIMUM_ATTACK_CHARGE, 0); progress = (attackStrengthTicker + 0) / getCurrentItemAttackStrengthDelay(); return min > 0 && progress < min`, une lance ne peut être frappée qu'à **charge pleine**.
- `data/minecraft/enchantment/lunge.json` : l'effet `post_piercing_attack` liste `change_item_damage 1`, `apply_exhaustion` (`base 4.0`, `per_level_above_first 4.0`), **`apply_impulse`** avec `direction [0,0,1]`, **`coordinate_scale [1,0,1]`**, `magnitude` (`base 0.458`, `per_level_above_first 0.458`), un son ; conditions : pas de véhicule, `is_fall_flying: false`, `is_in_water: false`, créatif **ou** faim ≥ 7 ; `max_level: 3`, `slots: ["hand"]`.
- `net/minecraft/world/item/enchantment/effects/ApplyEntityImpulse.apply(...)` : `entity.getLookAngle()` → `addLocalCoordinates(direction)` → `multiply(coordinateScale)` → `scale(magnitude.calculate(level))` → `addDeltaMovement(...)`, puis `hurtMarked = true` et `needsSync = true` : c'est le serveur qui pousse et qui synchronise. L'axe Y de `coordinate_scale` vaut **0**, donc l'impulsion est **horizontale**, et sa longueur est celle de la composante horizontale du regard — maximale à pitch 0. C'est toute la justification du réglage `lunge-level-pitch`.

Ce rapport est une preuve **par le code** : bytecode des deux jars, données vanilla, et lecture de Grim. **Rien n'a été testé en jeu** — aucun client ni serveur Minecraft n'a jamais été lancé sur ce projet.

## 1. Pourquoi un regard à plat, et pourquoi au `Post`

`ApplyEntityImpulse` projette l'impulsion sur le plan horizontal (`coordinate_scale [1,0,1]`) mais prend sa direction dans `getLookAngle()`, qui vaut `(−sin(yaw)·cos(pitch), −sin(pitch), cos(yaw)·cos(pitch))`. À pitch 0 la composante horizontale vaut exactement 1 : le dash reçoit `0,458 × niveau` bloc/tick (niveau 3 : **+1,374 b/t**, soit ≈ 27,5 m/s ajoutés d'un coup avant la friction). À −30° il n'en reste que `cos(30°) ≈ 0,87`. Le pitch n'est donc pas cosmétique : c'est un facteur multiplicatif sur le dash.

Le regard doit en plus être **déjà parti** quand le serveur traite le STAB. D'où l'ordre retenu, qui est la règle OPEN-8/9 du dépôt (« rotation N, action N+1 ») :

1. au `TickEvent.Pre`, le tick de tir demande une rotation silencieuse `(yaw serveur, pitch 0)` à priorité 15 ;
2. le paquet de mouvement de ce tick part avec ce pitch (le joueur ne voit rien : la rotation est silencieuse) ;
3. au `TickEvent.Post`, le STAB part — donc **après** le mouvement du même tick ;
4. le serveur calcule l'impulsion avec le regard nivelé qu'il détient, et renvoie la vélocité.

Le tir est abandonné si `sentPitch` (la valeur réellement partie sur le fil, enregistrée par `onSent`, `TridentFly.java:1126-1131`) n'est pas dans **±0,5°** (`lungeWireLevel`, `TridentFly.java:1618-1621`) : on ne parie pas sur un pitch supposé.

## 2. Le groupe `Spear Lunge`, off par défaut

`TridentFly.java:80` crée le groupe ; les quatre réglages sont `TridentFly.java:232-270`. Aucun réglage existant n'est renommé, aucune valeur par défaut ne change : quand `spear-lunge` est éteint, la branche est un `if` qui rend la main immédiatement (`tickSpearLunge` → `TridentFly.java:1530-1534`) et le module se comporte **bit pour bit** comme `main`.

| Réglage | Défaut | Ce qu'il décide |
|---|---|---|
| `spear-lunge` | **false** | le maître ; lève aussi le masquage des trois sous-réglages |
| `lunge-amount` | 1 (1..4) | combien de lunges par séjour en l'air, compteur remis à zéro au sol |
| `lunge-swap` | true | va chercher la lance dans la barre et rend l'emplacement après le stab |
| `lunge-level-pitch` | true | met le regard à plat sur le fil pour le tick du stab, puis rend la caméra |

Constantes : `LUNGE_MIN_INTERVAL = 4` ticks entre deux stabs (`:289`), `SPEAR_MIN_FOOD = 7` (`:291`, la valeur des conditions vanilla), `LUNGE_WIRE_PITCH = 0.5F` (`:293`), `LUNGE_AIM_PRIORITY = 15` (`:295`, sous KillAura 20 / Surround 25 / CrystalAura 30 / AutoTrap 35).

## 3. Le tick, dans l'ordre

1. **`TickEvent.Pre`**, tout en tête de `onPreTick` (`TridentFly.java:710-712`) : `tickSpearLunge()` passe avant la gestion de charge et de slot, et le tick qu'elle pilote **court-circuite** le reste de l'activation.
2. **Restitution d'abord** (`:1536-1539`) : si le stab précédent a emprunté un emplacement, il est rendu avant toute nouvelle décision.
3. **`lungeWanted()`** (`:1564-1579`) : saut maintenu, en l'air, pas de vol plané, pas passager, ni eau ni lave, aucun écran ouvert, hors récupération de setback (`ticks >= recoverUntilTick`), aucune charge Riptide active, et faim ≥ 7 sauf en créatif. Ce sont exactement les conditions du `lunge.json`, plus le déclencheur (saut maintenu, en l'air) que zio documente (`LongJumpModule.java:98-170`).
4. **Cadence** (`:1546`) : `lunge-amount` atteint, ou moins de 4 ticks depuis le dernier stab → rien.
5. **`lungeSpearReady()`** (`:1582-1607`) : la lance est lue **dans l'emplacement que le serveur détient** (`serverSlot`), pas dans la sélection locale ; le seul verrou de charge est `cannotAttackWithItem(lance, 0)`, le prédicat exact de `Minecraft.startAttack` et de `FastStab`. Si la lance n'est pas en main et que `lunge-swap` est actif, l'emplacement est **swappé une seule fois la charge locale pleine** (`:1599-1606`) : un swap remet la charge serveur à zéro, donc le swapper tôt ne ferait que repousser le tir.
6. **`claimLungeLook()`** (`:1609-1616`) : `setRotationSilentInstant(..., getServerYaw(), 0.0F)`. Le yaw est celui que le serveur détient (le dash garde son cap), la rotation est silencieuse (la caméra du joueur ne bouge pas).
7. **`TickEvent.Post`** (`:1249-1260`) : si `lungeFiring`, on vérifie `lungeWireLevel()` puis `sendLunge()`, sinon on relâche l'aim et on retentera.
8. **`sendLunge()`** (`:1630-1654`) : re-vérifie la lance et la charge, envoie `ServerboundPlayerActionPacket(STAB, BlockPos.ZERO, Direction.DOWN)`, puis `player.onAttack()`, `player.postPiercingAttack()`, puis `StabSwing.send(con)` — la même séquence, dans le même ordre, que `MultiPlayerGameMode.piercingAttack` + `Minecraft.startAttack` sur 26.2.
9. **Tick suivant** : `releaseLungeSlot()` (`:1657-1670`) rend l'emplacement avec `ServerboundSetCarriedItemPacket`, **uniquement si l'emplacement diffère de celui qui est sur le fil** — c'est la garde contre le doublon que flague `BadPacketsA`.
10. **Au sol** : `standDownLunge()` (`:1672-1680`) remet le compteur à zéro.

`player.onAttack()` (`Player.java`, corps : `resetOnlyAttackStrengthTicker()` + `Avatar.onAttack()`) et `player.postPiercingAttack()` (`LivingEntity`, corps : n'agit que si `level() instanceof ServerLevel`) ne produisent **aucun paquet** côté client : les appeler localement ne fait que garder l'état local aligné avec ce que vanilla fait au même endroit.

## 4. Grim : ce que chaque paquet déclenche

| Paquet ou état produit | Check | Pourquoi il passe |
|---|---|---|
| `PLAYER_DIGGING` avec `STAB` | `multiactions/MultiActionsA.java:22-25` | le check ne flague le STAB que si `isSlowedByUsingItem()` ; le chemin lunge sort quand une charge Riptide est active (`TridentFly.java:1571`), donc il n'utilise jamais d'objet. |
| la charge au moment du STAB | `combat/FastStab.java:42-50` + `manager/AttackCooldownHandler.java:73` | `FastStab` documente exactement le prédicat : « Minecraft#startAttack checks Player#cannotAttackWithItem(stack, 0) and sends nothing if the charge is short », et lit `getMaximumProgress(0)`. `AttackCooldownHandler` remet min/max à 0 sur un STAB. On n'envoie le STAB que quand `cannotAttackWithItem(lance, 0)` est faux, c'est-à-dire quand `MINIMUM_ATTACK_CHARGE = 1.0` est satisfait, plus un intervalle plancher de 4 ticks. |
| `HELD_ITEM_CHANGE` (le swap) | `misc/Post.java:100` et `:103` | `HELD_ITEM_CHANGE` et `PLAYER_DIGGING` sont explicitement exemptés du « paquet de post-attaque ». |
| `HELD_ITEM_CHANGE` en double | `badpackets/BadPacketsA.java:25` | un seul changement de slot est émis par swap, et la restitution est gardée par `slot != this.serverSlot` (`TridentFly.java:1665`), donc jamais deux fois le même slot. |
| le STAB d'un client ≤ 26.2 | `packetorder/PacketOrderB.java:59-60` → `onAttack` (`:79`) → flag (`:84-88`) | pour un client plus ancien que 26.3, un STAB passe par `onAttack`, qui flague si aucune animation n'est arrivée depuis l'attaque précédente. Vanilla 26.2 envoie le swing **après** le STAB (`Minecraft.startAttack`, offsets 170-180) : `StabSwing.send` reproduit ce paquet, dans le même ordre, sur 26.2 uniquement. |
| le regard | `aim/AimDuplicateLook.java:29-30` | l'aim ne change que le pitch ; quand la valeur envoyée est déjà à plat, `setRotationSilentInstant` ne produit aucun paquet, donc pas de regard dupliqué. Le yaw reste celui du serveur. |
| la vélocité reçue | `prediction/*` | elle ne vient pas du client : c'est l'`ENTITY_VELOCITY` que le serveur calcule lui-même (`ApplyEntityImpulse.apply` → `hurtMarked`/`needsSync`). Aucun paquet de position n'est forgé, aucun delta n'est écrit à la main, donc rien à prédire. |

Ce que le serveur voit, tick par tick, dans le cas nominal (lance déjà en main) :

- tick N : `ServerboundMovePlayerPacket` (yaw inchangé, pitch 0) puis `PLAYER_DIGGING(STAB)` puis `PUNCH` (26.2) — un joueur vanilla fait exactement ces trois paquets dans cet ordre quand il clique avec une lance chargée ;
- tick N+1 : `ClientboundSetEntityMotionPacket` (le dash) et la validation serveur de la position prédite ;
- la restitution d'emplacement, si elle a eu lieu, part au tick suivant le stab, une seule fois.

## 5. Ce que le groupe ne fait pas, volontairement

- **Pas de vélocité client.** Le dash vient du serveur ; en fabriquer un en parallèle est exactement ce qu'AntiKB/setback punit.
- **Pas de nouveau module.** La capacité ne modifie qu'une décision d'un hôte existant (`TridentFly`) et n'a aucun tick autonome : elle reste un groupe chez lui, conformément à la règle du propriétaire.
- **Pas de mixin, pas de fichier partagé modifié, pas de réglage renommé.**
- **Pas de tir sous charge Riptide** : `Charge.cancel()` envoie des paquets et n'a rien à faire dans ce chemin.
- **Pas de swap tant que la charge n'est pas pleine**, et **pas de tir** si le regard n'est pas réellement parti à plat.

## 6. Surcharges de version

`git ls-files '*TridentFly.java'` renvoie trois fichiers : `src/common/mojang` (modifié), `src/common/yarn` et `v1_21_4` (intacts — la mécanique Lunge n'existe pas sur 1.21.x). Aucune copie `v26_3` de `TridentFly` : le module n'y est pas surchargé, et tout le code ajouté n'utilise que l'API commune aux deux cibles 26.x.

La seule différence d'API entre 26.2 et 26.3 est le swing, réglé par une paire de fichiers d'un seul appelant, ce qui est un seam de version et non un utilitaire partagé :

- `src/common/mojang/java/bep/hax/util/StabSwing.java` — `send(ClientPacketListener)` envoie `new ServerboundSwingPacket(InteractionHand.MAIN_HAND)` ;
- `v26_3/src/main/java/bep/hax/util/StabSwing.java` — même signature, corps vide (26.3 fait diffuser l'animation par le serveur, et la classe `ServerboundSwingPacket` n'existe plus).

Vérifié dans les jars produits : sur 26.2, `StabSwing.send` compile en `new ServerboundSwingPacket(MAIN_HAND)` + `ClientPacketListener.send` ; sur 26.3, en un simple `return`.

## 7. Vérifications

**Compilation.** JDK 25 (`C:/Program Files/Eclipse Adoptium/jdk-25/jdk-25.0.1+8`), Gradle 9.8.0, Loom 1.19.7, sous le verrou de build partagé du crew (`~/.capy/work/gradle-locked.sh`), `BUILD SUCCESSFUL` :

| Cible | Tâche | Résultat |
|---|---|---|
| yarn 1.21.4 | `:v1_21_4:compileJava` | BUILD SUCCESSFUL (FROM-CACHE) |
| yarn 1.21.5 | `:v1_21_5:compileJava` | BUILD SUCCESSFUL (FROM-CACHE) |
| yarn 1.21.8 | `:v1_21_8:compileJava` | BUILD SUCCESSFUL (FROM-CACHE) |
| yarn 1.21.11 | `:v1_21_11:compileJava` | BUILD SUCCESSFUL |
| mojang 26.2 | `:v26_2:build` (compileJava, jar, sourcesJar, validateAccessWidener) | BUILD SUCCESSFUL |
| mojang 26.3 | `:v26_3:build` | BUILD SUCCESSFUL |

Les deux jars produits (`OpenBep-26.2-1.6.1.jar`, `OpenBep-26.3-1.6.1.jar`) contiennent le code et les catalogues de cette branche : `spear-lunge` et les quatre descriptions y sont présents, la traduction française corrigée aussi, et `StabSwing` y est bien la version paquet côté 26.2, vide côté 26.3.

**Audit mixins** (`~/.capy/work/audit_mixins.mjs`, cache Loom chaud, les six cibles résolues) :

| Cible | `main` @ cfc88e9 | branche |
|---|---|---|
| v1_21_11 | 654 références, 5 non résolues | 654, 5 |
| v1_21_8 | 642, 5 | 642, 5 |
| v1_21_5 | 627, 5 | 627, 5 |
| v1_21_4 | 626, 5 | 626, 5 |
| v26_2 | 617, 4 | 617, 4 |
| v26_3 | 620, 5 | 620, 5 |

Le nombre de **références analysées est identique sur les six cibles** : la PR n'ajoute, ne retire ni ne modifie aucun mixin, et n'ajoute aucune ancre. Les non-résolues sont les mêmes stubs optionnels préexistants (`XaeroGuiMapCoordsMixin`, `ViaClientVehicleStorageMixin`, `BepServerEntryMixin` shadow `0`, `HighwayBuilderMixin` sur 26.3), sans rapport avec ce changement. Aucune décompilation Mixin n'est fournie pour cette raison : il n'y a pas de membre visé par un mixin dans le diff.

Mesure complémentaire : le même audit lancé sur un worktree **froid** de `main` (sans cache Loom) rend 15/15/15/15/4/5 pour 654/642/627/626/617/620 références — les 10 écarts par cible yarn sont les mixins Meteor que ce cache résout, ce qui confirme que la comparaison n'est valable qu'à chaud, comme le rappelle `CREW.md`.

**Surcharges de version** (`node scripts/override-audit.mjs`) : 464 recopies (contre 463 sur `main`), 109 renommages (inchangé), 355 surcharges (contre 354). La seule variation est la copie `v26_3` de `StabSwing`, celle qui neutralise le swing sur 26.3 ; `v26_3` passe de 52 à 53 recopies, tout le reste est identique.

**i18n.** Quatre descriptions ajoutées aux **dix catalogues mojang** (`de_de`, `es_es`, `fr_fr`, `ja_jp`, `pl_pl`, `pt_br`, `ru_ru`, `tr_tr`, `uk_ua`, `zh_cn`), en ajout seul, chaque catalogue revalidé en JSON après écriture. Après la fusion de `main` @ `406556d2` (qui apporte six clés de plus par catalogue), chaque catalogue a été **reconstruit depuis `main`** puis les quatre clés re-posées : `de_de` 8402 → 8406, `es_es` 8438 → 8442, `fr_fr` 8391 → 8395, `ja_jp` 8518 → 8522, `pl_pl` 8484 → 8488, `pt_br` 8446 → 8450, `ru_ru` 8533 → 8537, `tr_tr` 8496 → 8500, `uk_ua` 8524 → 8528, `zh_cn` 8529 → 8533. Aucune clé de moins de deux caractères, aucune clé supprimée, aucun conflit résolu à la main — la fusion automatique conflit bien sur les dix catalogues, comme le prévoit `CREW.md`. Le track yarn n'est pas touché : le groupe n'existe que sur le tronc mojang, et `scripts/check-i18n.py` (qui ne lit que le track yarn et compare à l'union de ce track) reste donc à ses baselines. Le nom de groupe `Spear Lunge` n'est pas une clé de catalogue, comme les autres groupes du dépôt (`Grim Glide` n'en est pas une non plus).

**CI et fusion.** La CI est verte sur la tête fusionnée `aae782be`, et l'arbre fusionné (code de `main` @ `406556d2` + cette branche) a été reconstruit : mêmes six cibles `BUILD SUCCESSFUL`, et l'audit mixins du §7 redonne exactement les mêmes chiffres (`654/642/627/626/617/620` références, `5/5/5/5/4/5` non résolues) — la fusion n'a donc ni ajouté ni retiré de mixin.

## 8. Réserves

- **Rien n'a été testé en jeu.** Aucun client ni serveur Minecraft n'a été lancé sur ce projet ; tout ce qui précède est du bytecode, des données vanilla et de la lecture de Grim.
- **La valeur exacte du refus serveur d'un STAB trop tôt n'est pas mesurée.** `FastStab` est un check expérimental et, dans la config Grim par défaut, il est inerte ; on s'aligne malgré tout sur son prédicat (`MINIMUM_ATTACK_CHARGE = 1.0`) plutôt que sur l'absence de contrôle.
- **Le comportement de `setRotationSilentInstant` vis-à-vis des autres propriétaires de l'aim** (KillAura, Surround, CrystalAura, AutoTrap) n'a été lu que dans `RotationUtils.claim` : la priorité 15 est choisie pour céder le pas, mais la coexistence réelle n'est pas observée.
- **Le lien entre le slot tenu côté serveur et la sélection locale** repose sur `holdSlot` (`TridentFly.java:559-564`) puis sur la restitution explicite : c'est raisonné sur lecture, pas mesuré ; un serveur qui rejette le `HELD_ITEM_CHANGE` ferait tirer avec l'ancien objet, cas que le chemin ne couvre pas.
- **Le pitch à plat dépend du paquet de mouvement du tick.** Si le client ne l'envoie pas (immobile et regard inchangé), `sentPitch` conserve la valeur précédente ; le tir est alors abandonné et retenté au tick suivant, donc au pire le dash part d'un tick plus tard, jamais avec un mauvais angle.

# OPEN-36 — Lunge de lance : le module `SpearLunge`

## Verdict

Le dash d'une **lance enchantée Lunge** n'est pas une vélocité client : le client n'envoie que le **STAB vanilla**, et le serveur en tire l'impulsion à partir du **regard qu'il détient déjà** et du **niveau d'enchantement**. La capacité est maintenant un module à part entière, **`SpearLunge`** (`spear-lunge`, catégorie Bephax), enregistré sur le tronc yarn (cible 1.21.11 uniquement) et sur le tronc mojang (26.2 et 26.3). `TridentFly` est **redevenu identique à `main`** : plus aucune ligne Lunge n'y figure, et les fichiers `StabSwing` de la PR précédente sont supprimés.

Le module ne fabrique rien : il attend que la charge serveur soit pleine, met un regard **à plat** sur le réseau au tick du stab, envoie le STAB au `Post` (donc après le paquet de mouvement de ce tick), puis le swing que vanilla envoie lui-même après le stab. Le dash arrive ensuite comme une vélocité du serveur, exactement comme pour un joueur vanilla.

Preuves lues dans les jars Loom des cibles (`1.21.11`, `26.2`, `26.3`, `1.21.4`), dans les données vanilla et dans Grim `6cedb68` :

- **1.21.11** — `MinecraftClient.doAttack()` : si la main tient une pile avec `PIERCING_WEAPON` et que `interactionManager.isFlyingLocked()` est faux (spectateur), il appelle `attackWithPiercingWeapon(weapon)` puis **`player.swingHand(MAIN_HAND)`** (animation locale + `HandSwingC2SPacket`). `attackWithPiercingWeapon` : `syncSelectedSlot()`, envoi de `PlayerActionC2SPacket(Action.STAB, BlockPos.ORIGIN, Direction.DOWN)`, `player.beforePlayerAttack()`, `player.useAttackEnchantmentEffects()`, `weapon.playSound(player)`.
- **26.2** — `Minecraft.startAttack()` : `cannotAttackWithItem(stack, 0)` → `get(DataComponents.PIERCING_WEAPON)` → `gameMode.piercingAttack(weapon)` → **`player.swing(InteractionHand.MAIN_HAND)`** (animation locale + `ServerboundSwingPacket`). `piercingAttack` : `ensureHasSentCarriedItem`, STAB `ServerboundPlayerActionPacket(Action.STAB, BlockPos.ZERO, Direction.DOWN)`, `player.onAttack()`, `player.postPiercingAttack()`, `weapon.makeSound(player)`.
- **26.3** — `piercingAttack(SwingAnimation, PiercingWeapon)` : même chose **plus** `player.swing(MAIN_HAND, animation, false)` (animation locale, aucun paquet : `ServerboundSwingPacket` n'existe plus), avant `weapon.makeSound(player)`. `startAttack` lui passe `stack.getAttackAnimation()`.
- **La lance** — `Item.Settings.spear(...)` (1.21.11) pose `MINIMUM_ATTACK_CHARGE = 1.0f`, `PIERCING_WEAPON`, `SWING_ANIMATION`, et une vitesse d'attaque de **1,0** (modificateur `1.0 − 4.0`), soit un délai de **20 ticks** ; une épée est à 1,6 (12,5 ticks). `MINIMUM_ATTACK_CHARGE = 1.0f` est identique sur 26.2 et 26.3. Le prédicat de charge est `min > 0 && (ticker + offset) / délai < min` : `PlayerEntity.isBelowMinimumAttackCharge(stack, 0)` sur yarn, `Player.cannotAttackWithItem(stack, 0)` sur mojang.
- **Le serveur** — sur un STAB reçu (1.21.11, `ServerPlayNetworkHandler.onPlayerAction`), le serveur ignore les spectateurs, lit `getStackInHand(MAIN_HAND)`, puis `if (player.isBelowMinimumAttackCharge(stack, 5)) return;` (**5 ticks de tolérance**) avant `weapon.stab(player, EquipmentSlot.MAINHAND)`. Un paquet de changement d'emplacement **ne remet pas** le compteur d'attaque à zéro, ni côté serveur ni côté client.
- **`data/minecraft/enchantment/lunge.json`** — effet `post_piercing_attack` : `change_item_damage 1`, `apply_exhaustion` (`base 4.0`, `per_level_above_first 4.0`), `apply_impulse` avec `direction [0,0,1]`, **`coordinate_scale [1,0,1]`**, `magnitude` (`base 0.458`, `per_level_above_first 0.458`), un son ; `max_level: 3`, `slots: ["hand"]`. Conditions : pas de véhicule, `is_fall_flying: false`, `is_in_water: false` sur **1.21.11** ; 26.x ajoute **créatif ou faim ≥ 7**.
- **`ApplyEntityImpulse.apply(...)`** : `entity.getLookAngle()` → `addLocalCoordinates(direction)` → `multiply(coordinateScale)` → `scale(magnitude.calculate(level))` → `addDeltaMovement(...)`, puis `hurtMarked = true` et `needsSync = true` : c'est le serveur qui pousse et qui synchronise. L'axe Y de `coordinate_scale` vaut **0**, donc l'impulsion est **horizontale**, et sa longueur est celle de la composante horizontale du regard — maximale à pitch 0. C'est toute la justification du réglage `level-pitch`.

Ce rapport est une preuve **par le code** : bytecode des jars, données vanilla, et lecture de Grim. **Rien n'a été testé en jeu** — aucun client ni serveur Minecraft n'a jamais été lancé sur ce projet.

## 1. Pourquoi un regard à plat, et pourquoi au `Post`

`ApplyEntityImpulse` projette l'impulsion sur le plan horizontal (`coordinate_scale [1,0,1]`) mais prend sa direction dans `getLookAngle()`, qui vaut `(−sin(yaw)·cos(pitch), −sin(pitch), cos(yaw)·cos(pitch))`. À pitch 0 la composante horizontale vaut exactement 1 : le dash reçoit `0,458 × niveau` bloc/tick (niveau 3 : **+1,374 b/t**, soit ≈ 27,5 m/s ajoutés d'un coup avant la friction). À −30° il n'en reste que `cos(30°) ≈ 0,87`. Le pitch n'est donc pas cosmétique : c'est un facteur multiplicatif sur le dash.

Le regard doit en plus être **déjà parti** quand le serveur traite le STAB. D'où l'ordre retenu, qui est la règle OPEN-8/9 du dépôt (« rotation N, action N+1 ») :

1. au `TickEvent.Pre`, le tick de tir demande une rotation silencieuse `(yaw serveur, pitch 0)` à priorité 15 ;
2. le paquet de mouvement de ce tick part avec ce pitch (le joueur ne voit rien : la rotation est silencieuse) ;
3. au `TickEvent.Post`, le STAB part — donc **après** le mouvement du même tick ;
4. le serveur calcule l'impulsion avec le regard nivelé qu'il détient, et renvoie la vélocité.

Le tir est abandonné si `sentPitch` (la valeur réellement partie sur le fil, enregistrée par `onSent`, `SpearLunge.java:179-183` yarn / `:182-186` mojang) n'est pas dans **±0,5°** (`wireLevel`, `:250-252` yarn / `:254-256` mojang) : on ne parie pas sur un pitch supposé.

## 2. Le module et ses réglages

`SpearLunge` est un module autonome, sans état partagé avec `TridentFly` ni avec un autre module. Il est enregistré dans `Bep.java` :

- **yarn** (`Bep.java:231-232`) : `if (SpearCompat.available()) Modules.get().add(new SpearLunge());` → **76 modules sur 1.21.11**, 75 sur 1.21.4, 1.21.5 et 1.21.8 (la lance et son enchantement n'existent pas avant 1.21.11) ;
- **mojang** (`Bep.java:225`) : enregistrement inconditionnel → **72 modules sur 26.x** (76 moins les quatre modules absents du track : `coord-hider`, `farm-lag`, `grim-ghost-jump`, `logout-goal`).

Le README est à jour : `## Modules (76)`, `### Bephax — 53`, ligne `spear-lunge` dans le tableau Bephax, et le paragraphe d'en-tête donne les trois chiffres (76 / 75 / 72).

| Réglage | Défaut | Ce qu'il décide |
|---|---|---|
| `amount` | 1 (1..4) | combien de lunges par séjour en l'air, compteur remis à zéro au sol |
| `swap` | true | va chercher la lance dans la barre et rend l'emplacement après le stab |
| `level-pitch` | true | met le regard à plat sur le fil pour le tick du stab, puis rend la caméra |

Constantes : `MIN_INTERVAL = 4` ticks entre deux stabs (`:63` yarn / `:64` mojang), `WIRE_PITCH = 0.5F` (`:65` / `:66`), `AIM_PRIORITY = 15` (`:67` / `68`, sous KillAura 20 / Surround 25 / CrystalAura 30 / AutoTrap 35), et sur mojang seulement `MIN_FOOD = 7` (`:70`, la valeur des conditions 26.x).

Il n'y a **plus de réglage maître** : le module s'éteint et se rallume comme les autres. À l'arrêt (`standDown`, `:321-329` yarn / `:325-333` mojang), le compteur ne revient à zéro qu'au sol (`player.isOnGround()`), ce qui est le « par séjour en l'air » du réglage `amount`.

## 3. Le tick, dans l'ordre

1. **`onActivate`** (`:93-106` yarn / `:96-109` mojang) : compteurs à zéro, `sentPitch = NaN`, et `wireSlot` initialisé à la sélection locale — client et serveur démarrent en phase, et chaque paquet d'emplacement qui sort à partir de là corrige cette valeur.
2. **`TickEvent.Pre`** (`:115-146` / `:118-149`) : si un stab précédent a emprunté un emplacement (`restoreAfterStab`), il est rendu **avant** toute décision ; puis `wanted()`, cadence (`amount` atteint ou moins de 4 ticks depuis le dernier stab), `spearReady()`, `claimLook()`, et `firing = true`.
3. **`wanted()`** (`:185-202` / `:188-206`) : saut maintenu, en l'air, pas de vol plané, pas passager, ni eau ni lave, pas spectateur, vivant, aucun écran ouvert, **pas en train d'utiliser un objet** (`!player.isUsingItem()`), et `synced()` (voir §4). Côté mojang, la condition de faim s'ajoute : `player.isCreative() || player.getFoodData().getFoodLevel() >= 7`. Ce sont les conditions de `lunge.json` plus le déclencheur (saut maintenu, en l'air) ; la garde `isUsingItem` évite en plus de lancer un stab pendant qu'un objet se consomme ou que le bouclier se lève, et recoupe le check Grim `MultiActionsA` qui vise le STAB d'un joueur ralenti par l'usage d'un objet.
4. **`spearReady()`** (`:213-238` / `:217-242`) : la lance est lue **dans l'emplacement que le serveur détient** (`wireSlot`), pas dans la sélection locale. Si c'est une lance Lunge en main, le seul verrou est le prédicat vanilla de charge (`SpearCompat.ready` : `!isBelowMinimumAttackCharge(stack, 0)` / `!cannotAttackWithItem(stack, 0)`). Sinon, avec `swap`, le meilleur emplacement de la barre est cherché (`lungeSpearSlot`, `:331-344` / `:335-348`) puis le swap part **dans le même tick que le stab**, une seule fois, après `SpearCompat.chargedForSwap`.
5. **`claimLook()`** (`:240-248` / `:244-252`) : `setRotationSilentInstant(this, 15, getServerYaw(), 0.0F)`. Le yaw est celui que le serveur détient (le dash garde son cap), la rotation est silencieuse (la caméra ne bouge pas). Si un autre propriétaire tient déjà l'aim, le module **cède** : `standDown()` annule le swap du tick et ne tire pas.
6. **`TickEvent.Post`** (`:148-160` / `:151-163`) : si `firing`, `wireLevel()` puis `sendStab()`, sinon `standDown()` (aim relâché, emplacement rendu, tir retenté au tick suivant).
7. **`sendStab()`** (`:261-288` / `:265-292`) : relit l'emplacement **sur le fil** et la pile qu'il contient — un paquet de slot parti depuis `Pre` a le dernier mot —, revérifie la lance et la charge (prédicat vanilla si la lance est en main, `chargedForSwap` si elle vient d'être swappée), puis `SpearCompat.stab`. Ensuite : compteur, `lastStabTick`, `restoreAfterStab = swapFrom >= 0`, `dropLook()`.
8. **`SpearCompat.stab`** : la séquence vanilla du track, dans l'ordre exact — 1.21.11 : STAB, `beforePlayerAttack`, `useAttackEnchantmentEffects`, `playSound`, `swingHand(MAIN_HAND)` (`v1_21_11/.../SpearCompat.java:83-97`) ; 26.2 : STAB, `onAttack`, `postPiercingAttack`, `makeSound`, `swing(MAIN_HAND)` (`src/common/mojang/.../SpearCompat.java:83-97`) ; 26.3 : STAB, `onAttack`, `postPiercingAttack`, `swing(MAIN_HAND, getAttackAnimation(), false)`, `makeSound` (`v26_3/.../SpearCompat.java:85-99`). `syncSelectedSlot` / `ensureHasSentCarriedItem` sont omis volontairement : le module tient lui-même l'emplacement du fil, et le swap qu'il a envoyé y est déjà.
9. **Tick suivant** : `restoreSlot()` (`:307-319` / `:311-323`) rend l'emplacement avec `UpdateSelectedSlotC2SPacket` / `ServerboundSetCarriedItemPacket`, **uniquement si** notre swap est toujours celui qui possède le fil, que le joueur n'a pas déplacé sa sélection depuis, et que l'emplacement du fil diffère de celui à rendre.
10. **Au sol** : `standDown()` remet le compteur à zéro.

`player.onAttack()` / `player.beforePlayerAttack()` / `player.postPiercingAttack()` / `player.useAttackEnchantmentEffects()` ne produisent **aucun paquet** côté client : les appeler localement ne fait que garder l'état local aligné avec ce que vanilla fait au même endroit.

## 4. La resynchronisation du slot

Le module ne suppose jamais que la sélection locale est ce que le serveur tient en main : il **observe tout paquet d'emplacement qui sort**.

- **`wireSlot`** est la dernière valeur vue sur le fil. Elle est mise à jour par `onPacketSend(Send)` (`:162-177` yarn / `:165-180` mojang), en priorité `-200` (après les autres écouteurs, et seulement si l'événement n'est pas annulé), pour `UpdateSelectedSlotC2SPacket` / `ServerboundSetCarriedItemPacket` — ceux de vanilla (touche de barre, resynchronisation), des autres modules et les nôtres.
- **`selfSlotPacket`** n'est vrai que pendant l'envoi de nos deux paquets (swap et restitution), dans `sendSlot` (`:290-305` / `:294-309`). Un paquet d'emplacement qui n'est pas de nous **remplace** la propriété du fil : `wireSlot` prend sa valeur et `swapFrom` passe à `-1`. Conséquence : si le joueur appuie sur une touche de barre entre le swap et le stab, le stab ne part pas avec la lance (la relecture de `sendStab` voit l'autre objet et annule) ; s'il appuie entre le stab et la restitution, la restitution est annulée et le choix du joueur reste.
- **`swapFrom`** est l'emplacement que notre swap a remplacé, ou `-1`. `synced()` (`:204-206` / `:208-210`) n'accepte de tirer que si `swapFrom >= 0` (notre swap est sur le fil) ou si `wireSlot == selectedSlot` : quand un autre module tient un autre emplacement sur le fil, `SpearLunge` reste inactif au lieu de se battre avec lui.
- **`restoreSlot`** ne renvoie un paquet que si `swapFrom >= 0`, `wireSlot != swapFrom` et `selectedSlot == swapFrom` : jamais deux fois le même emplacement, jamais un paquet qui écrase un choix plus récent.

**La charge quand la lance est dans la barre.** Le compteur d'attaque local (`ticksSinceLastAttack` / `attackStrengthTicker`) est juste, mais la vitesse d'attaque utilisée par `isBelowMinimumAttackCharge` / `cannotAttackWithItem` est celle de l'objet **actuellement en main**, pas de la lance. Avec une épée en main (délai 12,5 ticks) et une lance dans la barre (délai 20 ticks), le prédicat vanilla local dirait « prête » 7 ticks trop tôt, et le serveur (qui, lui, tient la lance après le swap, avec 5 ticks de tolérance) refuserait le STAB sans dash. `SpearCompat.chargedForSwap` (`v1_21_11/.../SpearCompat.java:61-77`, `src/common/mojang/.../SpearCompat.java:60-76`, `v26_3/.../SpearCompat.java:62-78`) refait donc l'arithmétique du serveur avec **le délai de la lance** : `min = MINIMUM_ATTACK_CHARGE`, vitesse = base + modificateurs main du composant `ATTRIBUTE_MODIFIERS` de la lance (`applyOperations` / `compute`), `délai = 20 / vitesse`, et le compteur d'attaque est lu par l'accès déjà présent dans le dépôt (`VanillaCrystalAttack.LocalAttackState.bephax$getAttackTicks()`, implémenté par `ClientPlayerEntityMixin` sur les deux tracks). Prête si `ticker / délai >= min`. Pour la lance en main, le module utilise le prédicat vanilla tel quel.

## 5. La seam de version `SpearCompat`

Cinq fichiers, une seule classe utilitaire par track, avec le même contrat :

| Fichier | Cible | Rôle |
|---|---|---|
| `src/common/yarn/java/bep/hax/util/SpearCompat.java` | 1.21.5, 1.21.8 | repli : `available() == false`, aucune autre méthode n'agit ; `selectedSlot` passe par `PlayerInventoryAccessor.getSelectedSlot()` |
| `v1_21_4/src/main/java/bep/hax/util/SpearCompat.java` | 1.21.4 | même repli, mais `selectedSlot` lit le champ public `selectedSlot` (l'accès `getSelectedSlot` n'existe pas dans l'accesseur 1.21.4) |
| `v1_21_11/src/main/java/bep/hax/util/SpearCompat.java` | 1.21.11 | implémentation réelle : `Enchantments.LUNGE`, `isBelowMinimumAttackCharge`, `chargedForSwap`, `stab` 1.21.11 |
| `src/common/mojang/java/bep/hax/util/SpearCompat.java` | 26.2 | implémentation réelle : `Enchantments.LUNGE`, `cannotAttackWithItem`, `chargedForSwap`, `stab` 26.2 |
| `v26_3/src/main/java/bep/hax/util/SpearCompat.java` | 26.3 | même chose avec le `stab` 26.3 (animation de swing de la lance, pas de paquet de swing) |

`SpearLunge` lui-même est strictement le même code sur les deux tracks, à l'exception des noms d'API vanilla (paquets, touches, écran, faim) : aucune méthode 1.21.11-only ou 26.x-only n'y figure, tout passe par la seam. Sur 1.21.4, 1.21.5 et 1.21.8, le module n'est pas enregistré (`SpearCompat.available()` faux à la compilation), donc son code n'y tourne jamais.

## 6. Grim : ce que chaque paquet déclenche

| Paquet ou état produit | Check | Pourquoi il passe |
|---|---|---|
| `PLAYER_DIGGING` avec `STAB` | `multiactions/MultiActionsA.java:22-25` | le check ne flague le STAB que si `isSlowedByUsingItem()` ; le module ne tire pas quand `player.isUsingItem()` est vrai. |
| la charge au moment du STAB | `combat/FastStab.java:42-50` + `manager/AttackCooldownHandler.java:73` | `FastStab` documente le prédicat de `startAttack` / `cannotAttackWithItem(stack, 0)` et lit `getMaximumProgress(0)`. Le STAB ne part que quand la charge de la lance est pleine, en main (prédicat vanilla) comme après swap (délai de la lance, §4), plus un intervalle plancher de 4 ticks. |
| `HELD_ITEM_CHANGE` (le swap) | `misc/Post.java:100` et `:103` | `HELD_ITEM_CHANGE` et `PLAYER_DIGGING` sont explicitement exemptés du « paquet de post-attaque ». |
| `HELD_ITEM_CHANGE` en double | `badpackets/BadPacketsA.java:25` | un seul changement par swap ; la restitution est gardée par `wireSlot != from` et `selectedSlot == from` (`restoreSlot`), donc jamais deux fois le même emplacement ni un paquet qui écrase un choix plus récent. |
| le STAB d'un client ≤ 26.2 | `packetorder/PacketOrderB.java:59-60` → `onAttack` (`:79`) → flag (`:84-88`) | pour un client plus ancien que 26.3, un STAB passe par `onAttack`, qui flague si aucune animation n'est arrivée depuis l'attaque précédente. Vanilla 26.2 envoie le swing **après** le STAB : `player.swing(MAIN_HAND)` (26.2) et `swingHand(MAIN_HAND)` (1.21.11) envoient ce paquet dans le même ordre ; sur 26.3, `swing(..., false)` n'envoie rien, comme vanilla, et le serveur diffuse l'animation. |
| le regard | `aim/AimDuplicateLook.java:29-30` | l'aim ne change que le pitch ; quand la valeur envoyée est déjà à plat, `setRotationSilentInstant` ne produit aucun paquet, donc pas de regard dupliqué. Le yaw reste celui du serveur. |
| la vélocité reçue | `prediction/*` | elle ne vient pas du client : c'est la vélocité que le serveur calcule lui-même (`ApplyEntityImpulse.apply` → `hurtMarked`/`needsSync`). Aucun paquet de position n'est forgé, aucun delta n'est écrit à la main, donc rien à prédire. |

Ce que le serveur voit, tick par tick, dans le cas nominal (lance déjà en main) : au tick N, le paquet de mouvement (yaw inchangé, pitch 0) puis le STAB puis le swing (1.21.11, 26.2) — un joueur vanilla fait exactement ces paquets dans cet ordre quand il clique avec une lance chargée ; au tick N+1, la vélocité du dash. Avec swap : le paquet d'emplacement part au `Pre` du tick N, avant le mouvement ; la restitution part au `Pre` du tick N+1, une seule fois.

## 7. Ce que le module ne fait pas, volontairement

- **Pas de vélocité client.** Le dash vient du serveur ; en fabriquer un en parallèle est exactement ce qu'AntiKB/setback punit.
- **Rien dans `TridentFly`.** Le module est autonome : plus de groupe de réglages, plus de branche dans le tick d'un autre module.
- **Pas de mixin, pas de réglage renommé, aucun changement de comportement des modules existants.**
- **Pas de swap tant que la charge de la lance n'est pas pleine**, **pas de tir** si le regard n'est pas réellement parti à plat, **pas de tir** si un autre propriétaire tient l'aim ou si un autre module a déplacé l'emplacement du fil.

## 8. Vérifications

**Compilation.** JDK 25 (`/tmp/jdk25`), Gradle sans démon, `BUILD SUCCESSFUL` :

| Cible | Tâche | Résultat |
|---|---|---|
| yarn 1.21.4 | `:v1_21_4:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.5 | `:v1_21_5:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.8 | `:v1_21_8:compileJava` | BUILD SUCCESSFUL |
| yarn 1.21.11 | `:v1_21_11:compileJava` | BUILD SUCCESSFUL |
| mojang 26.2 | `:v26_2:compileJava` | BUILD SUCCESSFUL |
| mojang 26.3 | `:v26_3:compileJava` | BUILD SUCCESSFUL |

**Surcharges de version** (`node scripts/override-audit.mjs`) : 363 recopies (contre 360 sur `main`), 2 renommages (inchangé), 361 surcharges (contre 358). Les trois recopies ajoutées sont les trois ombres de la seam : `v1_21_11` passe de 1 à 2 recopies, `v1_21_4` de 149 à 150, `v26_3` de 47 à 48 ; `v1_21_8`, `v1_21_5` et `v26_2` ne changent pas. La recopie `v26_3` de `StabSwing` de la PR précédente a disparu avec le fichier.

**i18n.** Le module et ses trois réglages ajoutent **quatre clés anglaises** aux **vingt catalogues** (`de_de`, `es_es`, `fr_fr`, `ja_jp`, `pl_pl`, `pt_br`, `ru_ru`, `tr_tr`, `uk_ua`, `zh_cn` sur les tracks yarn et mojang) : la description du module (nouvelle, traduite dans les dix langues) et les trois descriptions de réglages de la PR précédente (traductions reprises telles quelles dans les dix catalogues yarn). L'ancienne clé maître `Hold jump in the air … anywhere in the hotbar and …` est retirée des dix catalogues mojang : elle décrivait un réglage qui n'existe plus. Chaque catalogue a été comparé à `origin/main` (mêmes clés plus exactement quatre, mêmes valeurs ailleurs), revalidé en JSON, et `python3 scripts/check-i18n.py` sort à **0**.

**CI.** La CI GitHub de la PR est vérifiée après le push (voir le fil de la PR) ; le README et ce rapport sont alignés sur les chiffres du code (76 / 75 / 72 modules, Bephax 53).

## 9. Réserves

- **Rien n'a été testé en jeu.** Aucun client ni serveur Minecraft n'a été lancé sur ce projet ; tout ce qui précède est du bytecode, des données vanilla et de la lecture de Grim.
- **La valeur exacte du refus serveur d'un STAB trop tôt n'est pas mesurée.** `FastStab` est un check expérimental et, dans la config Grim par défaut, il est inerte ; on s'aligne malgré tout sur son prédicat (`MINIMUM_ATTACK_CHARGE = 1.0`, marge serveur de 5 ticks) plutôt que sur l'absence de contrôle.
- **`chargedForSwap` refait l'arithmétique vanilla.** Elle tient compte de la vitesse d'attaque de base du joueur et des modificateurs main de la lance, mais pas d'un modificateur de vitesse d'attaque ajouté par un plugin serveur : dans ce cas le module peut attendre trop ou pas assez (le serveur, lui, ignore de toute façon un STAB sous sa propre barre).
- **L'état initial du fil** (`wireSlot = selectedSlot` à l'activation) suppose que la sélection locale et l'emplacement serveur sont en phase au moment où le module s'allume. C'est l'hypothèse du client vanilla ; si un autre module tenait déjà un autre emplacement sur le fil, le prochain paquet d'emplacement observé corrige la valeur, et en attendant `SpearLunge` peut au pire ne pas tirer ou annuler son propre swap, jamais envoyer un STAB sous un autre objet que celui du fil.
- **Le comportement de `setRotationSilentInstant` vis-à-vis des autres propriétaires de l'aim** (KillAura, Surround, CrystalAura, AutoTrap) n'a été lu que dans `RotationUtils` : la priorité 15 est choisie pour céder le pas, mais la coexistence réelle n'est pas observée.
- **Le pitch à plat dépend du paquet de mouvement du tick.** Si le client ne l'envoie pas (immobile et regard inchangé), `sentPitch` conserve la valeur précédente ; le tir est alors abandonné et retenté au tick suivant, donc au pire le dash part d'un tick plus tard, jamais avec un mauvais angle.

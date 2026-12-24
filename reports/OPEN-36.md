# OPEN-36 — Lunge de lance : le module `SpearLunge`

## Verdict

Le dash d'une **lance enchantée Lunge** n'est pas une vélocité client : le client n'envoie que le **STAB vanilla**, et le serveur en tire l'impulsion à partir du **regard qu'il détient déjà** et du **niveau d'enchantement**. La capacité est un module à part entière, **`SpearLunge`** (`spear-lunge`, catégorie Bephax), enregistré sur le tronc yarn (cible 1.21.11 uniquement) et sur le tronc mojang (26.2 et 26.3). `TridentFly` est **redevenu identique à `main`** : plus aucune ligne Lunge n'y figure, et les fichiers `StabSwing` de la PR précédente sont supprimés.

Le module ne fabrique rien : il attend que la charge serveur soit pleine, met un regard **à plat** sur le réseau au tick du stab, envoie le STAB au `Post` (donc après le paquet de mouvement de ce tick), puis le swing que vanilla envoie lui-même après le stab. Le dash arrive ensuite comme une vélocité du serveur, exactement comme pour un joueur vanilla.

Preuves lues dans les jars Loom des cibles (`1.21.11`, `26.2`, `26.3`, `1.21.4`), dans les données vanilla et dans Grim `6cedb68` :

- **1.21.11** — `MinecraftClient.doAttack()` : si la main tient une pile avec `PIERCING_WEAPON` et que `interactionManager.isFlyingLocked()` est faux (spectateur), il appelle `attackWithPiercingWeapon(weapon)` puis **`player.swingHand(MAIN_HAND)`** (animation locale + `HandSwingC2SPacket`). `attackWithPiercingWeapon` : `syncSelectedSlot()`, envoi de `PlayerActionC2SPacket(Action.STAB, BlockPos.ORIGIN, Direction.DOWN)`, `player.beforePlayerAttack()`, `player.useAttackEnchantmentEffects()`, `weapon.playSound(player)`.
- **26.2** — `Minecraft.startAttack()` : `cannotAttackWithItem(stack, 0)` → `get(DataComponents.PIERCING_WEAPON)` → `gameMode.piercingAttack(weapon)` → **`player.swing(InteractionHand.MAIN_HAND)`** (animation locale + `ServerboundSwingPacket`). `piercingAttack` : `ensureHasSentCarriedItem`, STAB `ServerboundPlayerActionPacket(Action.STAB, BlockPos.ZERO, Direction.DOWN)`, `player.onAttack()`, `player.postPiercingAttack()`, `weapon.makeSound(player)`.
- **26.3** — `piercingAttack(SwingAnimation, PiercingWeapon)` : même chose **plus** `player.swing(MAIN_HAND, animation, false)` (animation locale, aucun paquet : `ServerboundSwingPacket` n'existe plus), avant `weapon.makeSound(player)`. `startAttack` lui passe `stack.getAttackAnimation()`.
- **La lance** — `Item.Settings.spear(...)` (1.21.11) pose `MINIMUM_ATTACK_CHARGE = 1.0f`, `PIERCING_WEAPON`, `SWING_ANIMATION`, et une vitesse d'attaque de **1,0** (modificateur `1.0 − 4.0`), soit un délai de **20 ticks** ; une épée est à 1,6 (12,5 ticks). `MINIMUM_ATTACK_CHARGE = 1.0f` est identique sur 26.2 et 26.3. Le prédicat de charge est `min > 0 && (ticker + offset) / délai < min` : `PlayerEntity.isBelowMinimumAttackCharge(stack, 0)` sur yarn, `Player.cannotAttackWithItem(stack, 0)` sur mojang.
- **Le serveur** — sur un STAB reçu (1.21.11, `ServerPlayNetworkHandler.onPlayerAction`), le serveur ignore les spectateurs, lit `getStackInHand(MAIN_HAND)`, puis `if (player.isBelowMinimumAttackCharge(stack, 5)) return;` (**5 ticks de tolérance**) avant `weapon.stab(player, EquipmentSlot.MAINHAND)`. Un paquet de changement d'emplacement **ne remet pas** le compteur d'attaque à zéro, ni côté serveur ni côté client.
- **Le slot tenu par le serveur** — le client vanilla est **paresseux** : `syncSelectedSlot` / `ensureHasSentCarriedItem` n'envoie `UpdateSelectedSlotC2SPacket` / `ServerboundSetCarriedItemPacket` qu'avant une action (attaque, usage, minage) et seulement si son propre compteur (`lastSelectedSlot` / `carriedIndex`) diffère de la sélection ; une touche de barre seule n'émet **aucun paquet**. D'où le §4 : `SpearLunge` lit le slot serveur dans `InventoryManager` et ne suppose jamais que la sélection locale est ce que le serveur tient en main.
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

Le tir est abandonné si `sentPitch` (le pitch que le serveur détient : le pitch caméra à l'activation, puis chaque paquet porteur de rotation enregistré par `onSent`, `:144-148` yarn / `:147-151` mojang) n'est pas dans **±0,5°** (`wireLevel`, `:223-226` / `:227-230`) : on ne parie pas sur un pitch supposé. Si le client n'envoie aucun paquet de rotation (caméra déjà à plat, rotation silencieuse identique), `sentPitch` garde la dernière valeur connue, qui est celle du serveur.

## 2. Le module et ses réglages

`SpearLunge` est un module autonome, sans état partagé avec `TridentFly`. Il est enregistré dans `Bep.java` :

- **yarn** (`Bep.java:231-232`) : `if (SpearCompat.available()) Modules.get().add(new SpearLunge());` → **76 modules sur 1.21.11**, 75 sur 1.21.4, 1.21.5 et 1.21.8 (la lance et son enchantement n'existent pas avant 1.21.11) ;
- **mojang** (`Bep.java:225`) : enregistrement inconditionnel → **72 modules sur 26.x** (76 moins les quatre modules absents du track : `coord-hider`, `farm-lag`, `grim-ghost-jump`, `logout-goal`).

Le README est à jour : `## Modules (76)`, `### Bephax — 53`, ligne `spear-lunge` dans le tableau Bephax, et le paragraphe d'en-tête donne les trois chiffres (76 / 75 / 72).

| Réglage | Défaut | Ce qu'il décide |
|---|---|---|
| `amount` | 1 (1..4) | combien de lunges par séjour en l'air, compteur remis à zéro au sol |
| `swap` | true | va chercher la lance dans la barre, frappe avec la lance dans la main du serveur, puis rend l'emplacement à la sélection du joueur |
| `level-pitch` | true | met le regard à plat sur le fil pour le tick du stab, puis rend la caméra |

Constantes : `MIN_INTERVAL = 4` ticks entre deux stabs (`:63` yarn / `:64` mojang), `WIRE_PITCH = 0.5F` (`:65` / `:66`), `AIM_PRIORITY = 15` (`:67` / `:68`, sous KillAura 20 / Surround 25 / CrystalAura 30 / AutoTrap 35), et sur mojang seulement `MIN_FOOD = 7` (`:70`, la valeur des conditions 26.x).

Il n'y a **plus de réglage maître** : le module s'éteint et se rallume comme les autres. À l'arrêt (`standDown`, `:270-278` yarn / `:274-282` mojang), le compteur ne revient à zéro qu'au sol (`player.isOnGround()`), ce qui est le « par séjour en l'air » du réglage `amount`.

## 3. Le tick, dans l'ordre

1. **`onActivate`** (`:86-93` yarn / `:89-96` mojang) : compteurs à zéro, `sentPitch` = pitch caméra courant. Aucune hypothèse sur le slot : il est lu à chaque fois dans `InventoryManager` (§4).
2. **`TickEvent.Pre`** (`:102-127` / `:105-130`) : `wanted()`, cadence (`amount` atteint ou moins de 4 ticks depuis le dernier stab), `spearReady()`, `claimLook()`, puis `firing = true`.
3. **`wanted()`** (`:150-165` / `:153-169`) : saut maintenu, en l'air, pas de vol plané, pas passager, ni eau ni lave, pas spectateur, vivant, aucun écran ouvert, **pas en train d'utiliser un objet** (`!player.isUsingItem()`). Côté mojang, la condition de faim s'ajoute : `player.isCreative() || player.getFoodData().getFoodLevel() >= 7`. Ce sont les conditions de `lunge.json` plus le déclencheur (saut maintenu, en l'air) ; la garde `isUsingItem` évite en plus de lancer un stab pendant qu'un objet se consomme ou que le bouclier se lève, et recoupe le check Grim `MultiActionsA` qui vise le STAB d'un joueur ralenti par l'usage d'un objet.
4. **`spearReady()`** (`:173-211` / `:177-215`) : lit le **slot serveur** (`SwapManager.getInstance().getServerSlot()`, c'est-à-dire `InventoryManager.getServerSlot()`). Si la pile que le serveur tient est une lance Lunge, le seul verrou est le prédicat vanilla de charge (`SpearCompat.ready` : `!isBelowMinimumAttackCharge(stack, 0)` / `!cannotAttackWithItem(stack, 0)`). Sinon, avec `swap`, le meilleur emplacement de la barre est cherché (`lungeSpearSlot`, `:280-293` / `:284-297`), la charge de la lance y est vérifiée par `SpearCompat.chargedForSwap`, et le swap part par `SwapManager.hold(this, spear, Priority.STRIKE, 1)` **dans le même tick que le stab**. Sans `swap`, une sélection locale que vanilla n'a pas encore envoyée est d'abord synchronisée par `SwapManager.syncSelection()` (§4).
5. **`claimLook()`** (`:213-221` / `:217-225`) : `setRotationSilentInstant(this, 15, getServerYaw(), 0.0F)`. Le yaw est celui que le serveur détient (le dash garde son cap), la rotation est silencieuse (la caméra ne bouge pas). Si un autre propriétaire tient déjà l'aim, le module **cède** : `standDown()` annule le swap du tick et ne tire pas.
6. **`TickEvent.Post`** (`:130-141` / `:133-144`) : si `firing`, `wireLevel()` puis `sendStab()`, sinon `standDown()` (aim relâché, emplacement rendu, tir retenté au tick suivant).
7. **`sendStab()`** (`:235-268` / `:239-272`) : relit le **slot serveur** et la pile qu'il contient — un swap ou un autre propriétaire a pu le déplacer ; revérifie la lance et la charge (prédicat vanilla si la main locale tient une lance Lunge, `chargedForSwap` sinon), puis `SpearCompat.stab`. Ensuite : compteur, `lastStabTick`, `dropLook()`.
8. **`SpearCompat.stab`** : la séquence vanilla du track, dans l'ordre exact — 1.21.11 : STAB, `beforePlayerAttack`, `useAttackEnchantmentEffects`, `playSound`, `swingHand(MAIN_HAND)` (`v1_21_11/.../SpearCompat.java:78-93`) ; 26.2 et 26.3 : STAB, `onAttack`, `postPiercingAttack`, puis `SpearStabTail.finish` (`src/common/mojang/.../SpearCompat.java:76-86`) — 26.2 : `makeSound`, `swing(MAIN_HAND)` (`src/common/mojang/.../SpearStabTail.java:18-25`) ; 26.3 : `swing(MAIN_HAND, getAttackAnimation(), false)`, `makeSound` (`v26_3/.../SpearStabTail.java:17-23`). `syncSelectedSlot` / `ensureHasSentCarriedItem` sont omis volontairement : le slot serveur est tenu par `InventoryManager` et le swap éventuel est déjà sur le fil.
9. **Restitution** : `SwapManager` rend lui-même l'emplacement à la **sélection courante du joueur** dès que ses règles de conflit le permettent ; `standDown()` et `onDeactivate()` appellent `releaseNow(this)` pour ne pas attendre le délai (`:96-99` / `:99-102`). Un STAB met `SwapManager` en conflit d'action jusqu'au paquet de mouvement suivant : le slot revient donc au plus tard deux ticks après le swap (§4).
10. **Au sol** : `standDown()` remet le compteur à zéro.

`player.onAttack()` / `player.beforePlayerAttack()` / `player.postPiercingAttack()` / `player.useAttackEnchantmentEffects()` ne produisent **aucun paquet** côté client : les appeler localement ne fait que garder l'état local aligné avec ce que vanilla fait au même endroit.

## 4. Le slot : `InventoryManager` et `SwapManager`

`SpearLunge` ne tient pas son propre état de slot : il utilise les deux gestionnaires prévus par le dépôt, qui sont les mêmes sur les deux tracks.

- **Lecture** : le slot tenu par le serveur est `SwapManager.getInstance().getServerSlot()`, qui délègue à `InventoryManager.getInstance().getServerSlot()`. `InventoryManager` tient `serverSlot` à jour depuis le paquet d'emplacement réellement envoyé (`Sent`, priorité 200), depuis le paquet serveur `UpdateSelectedSlotS2CPacket` (yarn) / `ClientboundSetHeldSlotPacket` (mojang), et depuis `setSlotForced` / `forceSlot` (qui envoie le paquet et met à jour l'état dans le même appel). Au join, `InventoryManager` force un envoi du slot courant (`syncSlotOnJoin`) ; à la déconnexion il remet tout à `-1`. `SpearLunge` ne lit jamais la sélection locale pour décider ce que le serveur tient : il lit `serverSlot` et, pour la pile, `inventory.getStack(serverSlot)`.
- **Double paquet** : `InventoryManager.onPacketSend` annule tout `UpdateSelectedSlotC2SPacket` / `ServerboundSetCarriedItemPacket` invalide ou déjà parti (`serverSlot == packetSlot`, ou `lastSentSlot == packetSlot`), et le remplace au besoin par un paquet de rebond via `setSlotForced`. C'est la protection anti-doublon de Grim `BadPacketsA`, et elle s'applique aussi au paquet que vanilla envoie plus tard (sa synchro paresseuse) après un de nos swaps.
- **Swap** : `SwapManager.hold(this, spear, SwapManager.Priority.STRIKE, 1)` (priorité 22, hold silencieux : la sélection locale du joueur ne bouge pas). `hold` commence par `syncSelection()` (la synchro vanilla de la sélection locale, si son compteur diffère), puis refuse si un autre propriétaire tient le slot avec une priorité ≥ 22 (Surround 25, CrystalAura 30, placement 35, pearl 40), si un objet est utilisé en main, si une action est en conflit dans le tick, si un autre module a réservé l'emplacement (`DeepSwapManager.isReservedByOther`), ou si une restitution est déjà due. Sinon il envoie le paquet de slot par `setSlotForced` (jamais si le serveur tient déjà cet emplacement) et enregistre le propriétaire, l'emplacement tenu et une copie de la pile (`HeldItemIdentity`) pour détecter toute dérive (`checkDrift`).
- **Restitution** : `SwapManager` libère le slot à la première opportunité sans conflit : `doRelease` → `restorePending` → `swapTo(clientSlot(), false)`, c'est-à-dire **le slot que le joueur a sélectionné à cet instant** (pas l'ancien). Si le joueur a appuyé sur une touche de barre pendant le hold, la touche a changé la sélection locale et la restitution envoie cette nouvelle sélection au serveur : le choix du joueur arrive au serveur, et le slot tenu par le serveur revient toujours à ce que le HUD affiche. Après un STAB, `SwapManager.onPacketSend` note le conflit d'action ; il tombe au paquet de mouvement du tick suivant, et la restitution part au `Pre` d'après (deux ticks après le swap en nominal). `standDown()` / `onDeactivate()` appellent `releaseNow(this)`, qui libère immédiatement si le tick le permet, sinon dès que le conflit tombe.
- **Sans `swap`** : le slot serveur doit être le slot sélectionné et contenir une lance Lunge. Si `InventoryManager.isDesynced()` (sélection locale ≠ slot serveur) et que la main locale tient une lance Lunge, `spearReady()` appelle `SwapManager.syncSelection()` — la synchro vanilla, qui n'envoie le paquet que si le compteur de vanilla diffère et met ce compteur à jour — puis rend la main : le tick suivant lit le slot serveur à jour et tire. Si un autre module tient le slot serveur loin de la sélection locale, `syncSelection` n'envoie rien (vanilla croit le serveur à jour) et `SpearLunge` ne tire pas : il ne se bat pas avec le propriétaire du slot.
- **La charge quand la lance n'est pas dans la main locale** : le compteur d'attaque local (`ticksSinceLastAttack` / `attackStrengthTicker`) est juste, mais la vitesse d'attaque utilisée par `isBelowMinimumAttackCharge` / `cannotAttackWithItem` est celle de l'objet **actuellement dans la main locale**, pas de la lance. Avec une épée en main (délai 12,5 ticks) et une lance dans la barre (délai 20 ticks), le prédicat vanilla local dirait « prête » 7 ticks trop tôt, et le serveur (qui, lui, tient la lance après le swap, avec 5 ticks de tolérance) refuserait le STAB sans dash. `SpearCompat.chargedForSwap` (`v1_21_11/.../SpearCompat.java:56-71`, `src/common/mojang/.../SpearCompat.java:54-69`) refait donc l'arithmétique du serveur avec **le délai de la lance** : `min = MINIMUM_ATTACK_CHARGE`, vitesse = base + modificateurs main du composant `ATTRIBUTE_MODIFIERS` de la lance (`applyOperations` / `compute`), `délai = 20 / vitesse`, et le compteur d'attaque est lu par l'accès déjà présent dans le dépôt (`VanillaCrystalAttack.LocalAttackState.bephax$getAttackTicks()`, implémenté par `ClientPlayerEntityMixin` sur les deux tracks). Prête si `ticker / délai >= min`. Quand la main locale tient une lance Lunge, le module utilise le prédicat vanilla tel quel (la vitesse d'attaque locale est celle d'une lance).

## 5. La seam de version `SpearCompat`

Cinq fichiers, une seule classe utilitaire par track, avec le même contrat :

| Fichier | Cible | Rôle |
|---|---|---|
| `src/common/yarn/java/bep/hax/util/SpearCompat.java` | 1.21.4, 1.21.5, 1.21.8 | repli de 34 lignes : `available() == false`, aucune méthode n'agit ; le module n'est pas enregistré sur ces cibles |
| `v1_21_11/src/main/java/bep/hax/util/SpearCompat.java` | 1.21.11 | implémentation réelle : `Enchantments.LUNGE`, `isBelowMinimumAttackCharge`, `chargedForSwap`, `stab` 1.21.11 |
| `src/common/mojang/java/bep/hax/util/SpearCompat.java` | 26.2 | implémentation réelle : `Enchantments.LUNGE`, `cannotAttackWithItem`, `chargedForSwap`, `stab` (STAB + `onAttack` + `postPiercingAttack` + tail) |
| `src/common/mojang/java/bep/hax/util/SpearStabTail.java` | 26.2 | la fin du stab : `makeSound`, puis `swing(MAIN_HAND)` qui envoie le paquet de swing |
| `v26_3/src/main/java/bep/hax/util/SpearStabTail.java` | 26.3 | la fin du stab 26.3 : `swing(MAIN_HAND, getAttackAnimation(), false)` sans paquet, puis `makeSound` |

La seule différence d'API entre 26.2 et 26.3 est cet ordre swing/son : elle tient dans une classe de 24 lignes, et non dans une copie de `SpearCompat`. `SpearLunge` lui-même est strictement le même code sur les deux tracks, à l'exception des noms d'API vanilla (paquets, touches, écran, faim) : aucune méthode 1.21.11-only ou 26.x-only n'y figure, tout passe par la seam. Sur 1.21.4, 1.21.5 et 1.21.8, le module n'est pas enregistré (`SpearCompat.available()` faux à la compilation), donc son code n'y tourne jamais ; le repli n'a pas besoin d'accéder au slot, puisque `SpearLunge` lit le slot via `SwapManager`/`InventoryManager` sur tous les tracks.

## 6. Grim : ce que chaque paquet déclenche

| Paquet ou état produit | Check | Pourquoi il passe |
|---|---|---|
| `PLAYER_DIGGING` avec `STAB` | `multiactions/MultiActionsA.java:22-25` | le check ne flague le STAB que si `isSlowedByUsingItem()` ; le module ne tire pas quand `player.isUsingItem()` est vrai. |
| la charge au moment du STAB | `combat/FastStab.java:42-50` + `manager/AttackCooldownHandler.java:73` | `FastStab` documente le prédicat de `startAttack` / `cannotAttackWithItem(stack, 0)` et lit `getMaximumProgress(0)`. Le STAB ne part que quand la charge de la lance est pleine, en main (prédicat vanilla) comme après swap (délai de la lance, §4), plus un intervalle plancher de 4 ticks. |
| `HELD_ITEM_CHANGE` (le swap) | `misc/Post.java:100` et `:103` | `HELD_ITEM_CHANGE` et `PLAYER_DIGGING` sont explicitement exemptés du « paquet de post-attaque ». |
| `HELD_ITEM_CHANGE` en double | `badpackets/BadPacketsA.java:25` | les swaps passent par `InventoryManager.setSlotForced` (rebond anti-doublon) ; `InventoryManager.onPacketSend` annule en plus tout paquet de slot sortant qui répète `lastSentSlot` ou `serverSlot`, y compris la synchro paresseuse de vanilla. |
| le STAB d'un client ≤ 26.2 | `packetorder/PacketOrderB.java:59-60` → `onAttack` (`:79`) → flag (`:84-88`) | pour un client plus ancien que 26.3, un STAB passe par `onAttack`, qui flague si aucune animation n'est arrivée depuis l'attaque précédente. Vanilla 26.2 envoie le swing **après** le STAB : `player.swing(MAIN_HAND)` (26.2) et `swingHand(MAIN_HAND)` (1.21.11) envoient ce paquet dans le même ordre ; sur 26.3, `swing(..., false)` n'envoie rien, comme vanilla, et le serveur diffuse l'animation. |
| le regard | `aim/AimDuplicateLook.java:29-30` | l'aim ne change que le pitch ; quand la valeur envoyée est déjà à plat, `setRotationSilentInstant` ne produit aucun paquet, donc pas de regard dupliqué. Le yaw reste celui du serveur. |
| la vélocité reçue | `prediction/*` | elle ne vient pas du client : c'est la vélocité que le serveur calcule lui-même (`ApplyEntityImpulse.apply` → `hurtMarked`/`needsSync`). Aucun paquet de position n'est forgé, aucun delta n'est écrit à la main, donc rien à prédire. |

Ce que le serveur voit, tick par tick, dans le cas nominal (lance déjà dans la main du serveur) : au tick N, le paquet de mouvement (yaw inchangé, pitch 0) puis le STAB puis le swing (1.21.11, 26.2) — un joueur vanilla fait exactement ces paquets dans cet ordre quand il clique avec une lance chargée ; au tick N+1, la vélocité du dash. Avec swap : le paquet d'emplacement part au `Pre` du tick N (après la synchro vanilla éventuelle de la sélection locale), avant le mouvement ; la restitution part quand `SwapManager` n'a plus de conflit (au plus tard deux ticks après le swap) et vise la sélection courante du joueur.

## 7. Ce que le module ne fait pas, volontairement

- **Pas de vélocité client.** Le dash vient du serveur ; en fabriquer un en parallèle est exactement ce qu'AntiKB/setback punit.
- **Rien dans `TridentFly`.** Le module est autonome : plus de groupe de réglages, plus de branche dans le tick d'un autre module.
- **Pas de mixin, pas de réglage renommé, aucun changement de comportement des modules existants.** Le slot passe par les gestionnaires existants (`InventoryManager`, `SwapManager`) au lieu d'un second propriétaire.
- **Pas de swap tant que la charge de la lance n'est pas pleine**, **pas de tir** si le regard n'est pas réellement parti à plat, **pas de tir** si un autre propriétaire tient l'aim ou si un autre module a déplacé le slot serveur.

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

**Surcharges de version** (`node scripts/override-audit.mjs`) : 362 recopies (contre 360 sur `main`), 2 renommages (inchangé), 360 surcharges (contre 358). Les deux recopies ajoutées sont les deux ombres de la seam : `v1_21_11` passe de 1 à 2 recopies (`SpearCompat`), `v26_3` de 47 à 48 (`SpearStabTail`) ; `v1_21_8`, `v1_21_5`, `v1_21_4` et `v26_2` ne changent pas. La recopie `v26_3` de `StabSwing` de la PR précédente a disparu avec le fichier.

**i18n.** Le module et ses trois réglages ajoutent **quatre clés anglaises** aux **vingt catalogues** (`de_de`, `es_es`, `fr_fr`, `ja_jp`, `pl_pl`, `pt_br`, `ru_ru`, `tr_tr`, `uk_ua`, `zh_cn` sur les tracks yarn et mojang) : la description du module (nouvelle, traduite dans les dix langues) et les trois descriptions de réglages. La description de `swap` a été réécrite en anglais et retraduite dans les dix langues (l'ancien texte parlait d'une « charge de l'ancien objet » qui n'existe pas). L'ancienne clé maître `Hold jump in the air … anywhere in the hotbar and …` est retirée des dix catalogues mojang : elle décrivait un réglage qui n'existe plus. Chaque catalogue a été comparé à `origin/main` (mêmes clés plus exactement quatre, mêmes valeurs ailleurs), revalidé en JSON, et `python3 scripts/check-i18n.py` sort à **0**.

**CI.** La CI GitHub était verte sur la tête précédente `060dffe` (qui compilait déjà le module et la seam dans leur version d'avant ce passage) ; ce commit rejoue les six compilations en local (`BUILD SUCCESSFUL`) et la CI le vérifie au push.

## 9. Réserves

- **Rien n'a été testé en jeu.** Aucun client ni serveur Minecraft n'a été lancé sur ce projet ; tout ce qui précède est du bytecode, des données vanilla et de la lecture de Grim.
- **La valeur exacte du refus serveur d'un STAB trop tôt n'est pas mesurée.** `FastStab` est un check expérimental et, dans la config Grim par défaut, il est inerte ; on s'aligne malgré tout sur son prédicat (`MINIMUM_ATTACK_CHARGE = 1.0`, marge serveur de 5 ticks) plutôt que sur l'absence de contrôle.
- **`chargedForSwap` refait l'arithmétique vanilla.** Elle tient compte de la vitesse d'attaque de base du joueur et des modificateurs main de la lance, mais pas d'un modificateur de vitesse d'attaque ajouté par un plugin serveur : dans ce cas le module peut attendre trop ou pas assez (le serveur, lui, ignore de toute façon un STAB sous sa propre barre).
- **La restitution suit les règles de `SwapManager`.** Après un STAB, le slot n'est rendu qu'au paquet de mouvement du tick suivant (deux ticks après le swap en nominal) ; si le joueur agit dans cet intervalle, `SwapManager` bloque la restitution tant que l'action est en conflit. C'est le comportement des autres modules du dépôt, pas mesuré ici en jeu.
- **Le comportement de `setRotationSilentInstant` vis-à-vis des autres propriétaires de l'aim** (KillAura, Surround, CrystalAura, AutoTrap) n'a été lu que dans `RotationUtils` : la priorité 15 est choisie pour céder le pas, mais la coexistence réelle n'est pas observée.
- **Le pitch à plat dépend du paquet de mouvement du tick.** Si le client ne l'envoie pas (immobile et regard inchangé), `sentPitch` conserve la valeur connue (pitch caméra à l'activation, puis dernier paquet de rotation vu) ; si elle n'est pas à plat, le tir est abandonné et retenté au tick suivant, donc au pire le dash part d'un tick plus tard, jamais avec un mauvais angle.

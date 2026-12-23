# OPEN-35 — B2 : `DeepSwapManager` sur 26.x sans restauration ping-scalée

## Verdict

La description du catalogue (« attend un nombre de ticks fixe ») est **en dessous de la réalité** : le tronc
mojang n'attendait **aucune** réponse du serveur. `tryRestore` retirait la session au moment où le paquet de clic
partait, donc un clic que le serveur ne recevait pas — ou recevait en le rejouant — laissait la session morte et
l'échange perdu sans un mot dans le log. Le tronc yarn, lui, garde la session jusqu'à l'accusé d'inventaire du
serveur (ou l'expiration `max(10, 2·ping_ticks + 4)`) et plafonne les reprises à `MAX_RESTORE_REDO = 6`.

Le portage est fait à l'identique, seuils et plafonds inchangés. **Aucun réglage ajouté, aucune valeur par défaut
touchée.** Les deux troncs font désormais 1 060 lignes, et les blocs portés tombent **aux mêmes numéros de ligne**
des deux côtés (`serviceRestore` 689, `restoreSettled` 737, `stageTakenBack` 770, `redoStage` 787), ce qui rend la
divergence suivante immédiatement visible.

| | Avant (26.x) | Après (26.x) |
|---|---|---|
| Accusé du clic de restauration | ignoré | attendu (`session.restoreSent`, `restoreRevision`, `restoreSentAt`) |
| Fenêtre d'attente | aucune | `max(10, latencyOr(150)/50·2 + 4)` ticks |
| Reprises de la restauration | infinies par ré-`stage`, jamais comptées | `MAX_RESTORE_REDO = 6`, puis abandon **avec avertissement** |
| Reprise d'un `stage` que le serveur a annulé | session jetée (« inventory moved ») | `redoStage`, `MAX_STAGE_REDO = 6`, au plus un essai toutes les 2 ticks |
| `stage` pendant une restauration en vol | possible (2e échange pour un seul besoin) | refusé (`DeepSwapManager.java:141-144`) |

Réserve dure, valable pour tout ce document : **aucun client ni serveur Minecraft n'a été lancé sur ce projet.**
Tout ce qui suit est prouvé par le code (bytecode 26.3, sources des deux troncs, clone Grim), par la compilation
des six cibles et par l'audit mixin membre par membre. **Rien n'a été testé en jeu.**

---

## 1. Analyse paquet de la restauration (faite avant le code)

### 1.1 Ce que la restauration émet

Une restauration de swap profond est **un seul paquet** : `ServerboundContainerClickPacket` (yarn :
`ClickSlotC2SPacket`) sur **sa propre** table d'inventaire (`windowId`/`containerId` = 0), `slot` = la case
d'inventaire principale (9..35), `button` = l'index de hotbar 0..8, `mode`/`containerInput` = `SWAP`, un map
`changedSlots` (les deux slots, hachés) et l'item porté. C'est exactement la forme qu'un client vanilla produit
quand on appuie sur une touche de hotbar dans l'écran d'inventaire — rien d'exotique, et Grim l'accepte
(`AbstractContainerMenu.java:239-275`, garde `button` 0..8 ou 40 en `:245`).

La séquence complète d'une restauration réussie, tick par tick :

| Tick | Client | Réseau | Serveur |
|---|---|---|---|
| N | `InventoryManager.click(...)` prédit l'échange localement puis envoie le clic avec `stateId = menu.getStateId()` | → `Click Container` | `menu.clicked(slot, button, SWAP)`, puis `broadcastChanges()` |
| N+1 | garde de slot armée (`InventoryManager.java:342-343`, `latencyOr(100)/50·2+2`, plafond 40 ticks) | ← 1-2 `Container Set Slot` | chaque slot renvoyé **incrémente** l'état de la table |
| N+k | la révision change → la restauration est jugée | | |
| N+k | la hotbar contient `homeStack` → session retirée | | |

Deux détails du protocole qui comptent ici, tous deux vérifiés sur le jar 26.3 (`minecraft-merged.jar`,
`javap -c`) :

1. `net/minecraft/server/level/ServerPlayer$1.sendSlotChange` construit
   `new ClientboundContainerSetSlotPacket(containerId, menu.incrementStateId(), slot, item)` (offsets 0-27).
   **Chaque** slot renvoyé incrémente donc l'état de la table, et côté client
   `AbstractContainerMenu.setItem(int,int,ItemStack)` écrit l'item **et** `this.stateId = stateId` (offsets 0-14) ;
   `initializeContents(...)` fait de même (offsets 40-49). C'est ce qui rend `menu.getStateId() != restoreRevision`
   un test d'accusé fiable : il ne bouge que quand le serveur a réellement renvoyé quelque chose.
2. L'expiration `Math.max(10, ping/50*2 + 4)` est monotone en ping et bornée par le bas à 10 ticks :

| ping (tab list / keepalive) | fenêtre d'attente |
|---:|---:|
| inconnu (fallback 150) | 10 ticks = 500 ms |
| 50-150 ms | 10 ticks = 500 ms |
| 200 ms | 12 ticks = 600 ms |
| 400 ms | 20 ticks = 1 000 ms |
| 1 000 ms | 44 ticks = 2 200 ms |

### 1.2 Ce que le serveur 26.3 fait du clic

`net/minecraft/server/network/ServerGamePacketListenerImpl.handleContainerClick`, offsets du bytecode :

| offsets | ce que fait le serveur |
|---|---|
| 19-36 | `containerId` différent → `return`. **Clic jeté, aucun paquet de réponse.** |
| 37-67 | spectateur ou mort → `sendAllDataToRemote()` puis `return`. **Clic non appliqué**, état complet renvoyé. |
| 108-178 | `slotNum` hors bornes → log debug puis `return`. |
| 179-201 | `bl = packet.stateId() != menu.getStateId()` |
| 202-232 | `suppressRemoteUpdates(); menu.clicked(slot, button, input, player)` — **appliqué même quand `bl` est vrai** |
| 235-312 | les slots que le client déclare avoir changés (`setRemoteSlotUnsafe`) et l'item porté (`setRemoteCarried`) |
| 325-339 | si `bl` → `broadcastFullState()` (tout l'inventaire), sinon `broadcastChanges()` |

Les trois conséquences qui décident de tout :

- **Un état de table périmé n'annule pas le clic** : il l'applique *et* renvoie l'inventaire entier. Rejouer le
  même échange revient donc à l'annuler.
- **Un clic peut disparaître sans réponse** (`containerId`, `stillValid`, slot hors bornes) ou être refusé pendant
  une mort passagère. Aucun de ces cas ne produit de paquet que le client puisse distinguer d'un retard.
- Corollaire : **la seule chose qui dit « la restauration a eu lieu » est un état de table qui avance**, et c'est
  précisément ce que le tronc mojang ne lisait pas.

### 1.3 Rejouée trop tôt, rejouée trop tard

| Cas | Ce que le serveur voit | Effet sur l'inventaire | Ancien code 26.x | Code porté |
|---|---|---|---|---|
| **Trop tôt** (2e clic avant l'accusé, même `stateId`) | 2 × `Click Container`, le 2e avec un état périmé → appliqué **puis** `broadcastFullState()` | l'échange s'applique deux fois : **la restauration s'annule elle-même**, l'item revient dans la hotbar | session déjà retirée → l'item reste dans la hotbar, le module croit avoir restauré | impossible : `restoreSent` interdit tout second clic, et `stage()` refuse une session dont `verify()` est faux parce qu'une restauration est en vol (`:141-144`) |
| **Trop tard** (après l'accusé, la hotbar a déjà été reprise) | `Click Container` sur deux cases dont le contenu a changé | mauvais item déplacé, l'`homeSlot` reçoit ce qui s'y trouve au moment du clic | session retirée au clic, donc « trop tard » n'existait pas : le défaut était l'abandon | impossible : un clic n'est émis que par `tryRestore` sur une session vivante et non envoyée (`:698-700`), et l'échange est relu avant (`HeldItemIdentity`) |
| **Perdue** (clic jeté, aucune réponse) | rien | la prédiction locale reste « restauré » jusqu'au prochain sync ; l'item réapparaît ensuite dans la hotbar | session morte, aucun log, aucune reprise : **abandonnée** | 6 reprises espacées par la fenêtre, puis avertissement explicite (`:756-759`) |

C'est le vrai contenu du défaut : le serveur autoritatif et la prédiction du client divergent **en silence**, et
sur 26.x rien ne les réconciliait. La restauration n'était ni attendue, ni comptée, ni rapportée.

### 1.4 Ce que Grim en fait

Références : clone `~/.capy/work/grim`, HEAD `6cedb68`, `common/src/main/java/ac/grim/grimac/`.

1. **Grim ne regarde jamais l'état de table du clic.** `CompensatedInventory.onPacketReceive` traite
   `CLICK_WINDOW` après la seule garde de fenêtre ouverte (`utils/latency/CompensatedInventory.java:265`), applique
   le clic à **son propre** modèle (`:288` → `utils/inventory/inventory/AbstractContainerMenu.java:239-275`) et
   marque les slots comme « réclamés par le client » (`utils/lists/CorrectingPlayerInventoryStorage.java:70-74`).
   Le champ `stateID` (`CompensatedInventory.java:54`) n'est **écrit** que par `WINDOW_ITEMS` (`:366`) : il n'est
   jamais comparé au clic. Un clic à `stateId` périmé est donc **invisible** pour Grim.
2. **La correction passe par un resync, pas par un flag.** Le serveur corrige le slot
   (`CorrectingPlayerInventoryStorage.java:76-80`) ; 5 ticks plus tard Grim compare son modèle à l'inventaire réel
   et, s'ils diffèrent, force `player.platformPlayer.updateInventory()` (`:120-141`, `:170-215`). C'est le
   « serveur autoritatif + resync » assumé du commentaire de classe (`:19-42`). Rejouer un échange ne déclenche
   donc aucun check : au pire un resync de plus.
3. **Le seul check qui voit ces clics est `MultiActionsC`** (`checks/impl/multiactions/MultiActionsC.java:37-51`) :
   un `CLICK_WINDOW` alors que le joueur sprinte (état **serveur**, `:23-25`), accroupi (`:28-30`, seulement avant
   1.15 ou à partir de 1.21.9) ou avec une entrée de déplacement (`:33-35`). Il flague **et annule** le paquet
   (`:47-50`). C'est exactement la raison d'être de `movementClean()` / `InventoryManager.inventoryClickClean()`
   (`InventoryManager.java:152-156`), et le portage garde cette porte sur **tous** les chemins, y compris la
   reprise (`restoreSettled` → `tryRestore:698-716`, `redoStage:787-800`).
4. **L'ordre dans le tick n'a aucune importance** : `Post` ne post-vérifie `CLICK_WINDOW` que pour les clients
   **antérieurs à 1.13** (`checks/impl/misc/Post.java:105`), commentaire à l'appui (« 1.13+ clients can click
   inventory outside tick loop »). `PacketOrderK` (`PacketOrderK.java:34-35`, < 1.12) et `PacketOrderA`
   (`PacketOrderA.java:22-26`, ≤ 1.12.2) ne s'appliquent pas non plus.
5. **Aucun `BadPackets` d'inventaire ne peut mordre** : le seul voisin est `BadPacketsP` « invalid window click »,
   qui est `experimental = true` (`checks/impl/badpackets/BadPacketsP.java:18`) — donc inerte sur une config stock,
   et il ne juge que la forme du paquet, pas l'état de table.

Conclusion Grim : le portage ne change **rien** à ce que Grim voit (mêmes clics, mêmes slots, même porte de
mouvement) ; il change seulement la **quantité** de clics émis pour un même besoin — de « autant que de ticks »
à « un, puis un par accusé manquant, six au maximum ». C'est un progrès du point de vue Grim : moins de clics
simulés, moins de resyncs forcés, et un `MultiActionsC` sollicité moins souvent.

### 1.5 Pourquoi aucun réglage n'est justifié

La question posée par le brief — un choix dépend-il du serveur ? — a une réponse nette ici : **non**. Les deux
termes du comportement sont côté client : le ping vient de `PingTracker` (keepalive/tab list, alimenté par
`ClientCommonNetworkHandlerMixin` sur les deux pistes), et l'accusé vient du protocole vanilla 1.17+, identique
sur tous les serveurs modernes. Le seul terme réellement serveur-dépendant est un anticheat qui **annulerait** le
clic (`MultiActionsC` le fait), et il est déjà borné par `MAX_RESTORE_REDO = 6` : au pire six essais, puis un
avertissement, jamais une boucle. Comme le seuil est borné et que le comportement par défaut est celui de
1.21.x depuis l'origine, **aucun réglage `-grim`, off par défaut, n'est ajouté** : ce serait une option pour un
cas que le plafond traite déjà.

---

## 2. Le portage

### 2.1 Inventaire des copies (règle du crew)

`git ls-files '*DeepSwapManager.java'` donne **trois** fichiers :

| Fichier | Avant | Traitement |
|---|---|---|
| `src/common/yarn/java/bep/hax/managers/DeepSwapManager.java` | 1 060 l, logique complète | référence, **non touché** |
| `v1_21_4/src/main/java/bep/hax/managers/DeepSwapManager.java` | 1 059 l | déjà porteur de la logique (seule différence avec yarn : `selectedSlot` ↔ `getSelectedSlot()`), **non touché** |
| `src/common/mojang/java/bep/hax/managers/DeepSwapManager.java` | 911 l, sans accusé | **porté**, 1 060 l |

Il n'existe **aucune** copie dans `v26_2` ni `v26_3` (`git ls-files 'v26_3/*DeepSwap*'` → vide, et le paquet
`bep/hax/managers` n'est pas surchargé dans `v26_3`) : le tronc mojang est la seule implémentation 26.x.

### 2.2 Ce qui est porté, à l'identique

Tout le bloc de suivi d'accusé du tronc yarn, sans un seuil modifié :

- constantes `MAX_STAGE_REDO = 6` et `MAX_RESTORE_REDO = 6` (`DeepSwapManager.java:41-42`, des deux côtés) ;
- `serviceRestore` (`:689`), qui n'appelle `tryRestore` qu'une fois la restauration envoyée **et** jugée ;
- `tryRestore` (`:697-735`) : sortie immédiate si `restoreSent`, et après le clic, mémorisation de
  `restoreRevision = inventoryMenu.getStateId()` et `restoreSentAt = TickPacer.clientTick()` (`:725-727`) — sauf
  ViaFabricPlus ≤ 1.21.4, qui réécrit le clic et ne rend donc jamais d'accusé (`:719-722`) ;
- `restoreSettled` (`:737-768`) : `answered = stateId != restoreRevision`, `expired = ticks > max(10, ping/50·2+4)` ;
  succès si la hotbar porte `homeStack`, sinon reprise comptée jusqu'à `MAX_RESTORE_REDO` et abandon **loggé**,
  sinon abandon loggé si l'inventaire a bougé ;
- `stageTakenBack` (`:770-785`) et `redoStage` (`:787-819`) : un `stage` que le serveur a annulé est rejoué
  (`MAX_STAGE_REDO`, un essai toutes les 2 ticks, compteur remis à zéro après 10 ticks de calme) au lieu de jeter
  la session ;
- les gardes d'anti-chevauchement : `stage()` refuse une session dont `verify()` est faux parce qu'une restauration
  est en vol (`:141-144`), `usable()` et `click()` refusent une case avec un clic en attente d'accusé
  (`:635`, `:924-926`) ;
- `verify()` (`:871-874`) : une session dont `restoreSent` est vrai n'est **pas** jugée sur la prédiction locale ;
- les six champs de session (`:999-1002`).

Les seules différences restantes entre les deux troncs sont des noms de mapping (`inventoryMenu` ↔
`playerScreenHandler`, `getStateId()` ↔ `getRevision()`, `Inventory` ↔ `PlayerInventory`, `getItem` ↔ `getStack`,
`Inventory.isHotbarSlot` ↔ `PlayerInventory.isValidHotbarIndex`, `ItemStack.matches` ↔ `areEqual`). Vérifié par
`diff` : plus une seule différence de logique.

---

## 3. Ce que l'utilisateur voit changer (26.x uniquement)

1. **Une case de hotbar reste réservée un peu plus longtemps.** Après le dernier swap d'un propriétaire, la
   session vit jusqu'à l'accusé du serveur : ~2 ticks en LAN (10 ticks de plancher, soit 500 ms, quand le ping est
   inconnu), 12 ticks à 200 ms, 20 ticks à 400 ms, 44 ticks à 1 s. Pendant cette fenêtre, `hasStage(owner)` reste
   vrai et `stagedSlot(owner)` reste `-1` (comme avant) ; les modules qui bouclent sur `hasStage`
   (`ElytraSwap.restoreEquipment`, `ElytraSwap.java:393`) rappellent `restoreNow` chaque tick — c'est sans effet,
   `restoreSent` l'absorbe. Le seul changement réel : un module qui voulait **re-stager dans le même tick** qu'une
   restauration attend maintenant l'accusé.
2. **Le nombre de reprises est borné et visible.** Une restauration que le serveur ne confirme pas est retentée
   **6 fois** au plus, espacées par la fenêtre ci-dessus, puis abandonnée avec
   `Deep swap dropped: the server kept taking back the restore in hotbar slot N.` dans le log. Avant, il n'y avait
   ni reprise ni message.
3. **Un `stage` annulé par le serveur est rejoué, pas perdu.** Même plafond (6), et abandon loggé
   (`Deep swap dropped: the server kept taking back the staged item in hotbar slot N.`).
4. **Plus de double échange pour un seul besoin.** Sur 26.x, l'enchaînement `restore` puis `stage` dans le même
   tick envoyait deux `Click Container` pour un aller-retour logique ; le premier était appliqué avec un état de
   table périmé, donc avec un `broadcastFullState()` en plus. Ce chemin est fermé (`:141-144`).
5. **Rien ne change pour 1.21.x** : `v1_21_4` portait déjà cette logique, et les trois autres cibles n'ont pas de
   copie de ce manager.

Aucun réglage n'apparaît ni ne disparaît dans l'UI, et aucune clé i18n n'est touchée (aucune description modifiée :
les vingt catalogues sont inchangés, la vérification de recomptage n'a donc rien à comparer).

---

## 4. Preuves

- **Compilation des six cibles sous JDK 25** (`JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-25/jdk-25.0.1+8"`,
  via le verrou partagé `~/.capy/work/gradle-locked.sh`) : `:v26_2:build`, `:v26_3:build`,
  `:v1_21_4/5/8/11:compileJava` — voir la sortie consignée ci-dessous.
- **Aucun mixin touché** : le diff ne contient qu'un fichier de manager, aucun `@Shadow`, `method = "…"` ou `at`.
  L'audit membre par membre (`~/.capy/work/audit_mixins.mjs`) est lancé sur un `build/` chaud avant/après et les
  chiffres par cible sont reportés en fin de section.
- **Preuve bytecode** : les citations de §1.2 viennent de `javap -c` sur
  `~/.gradle/caches/fabric-loom/26.3/minecraft-merged.jar` (classes `ServerGamePacketListenerImpl`,
  `ServerPlayer$1`, `AbstractContainerMenu`), pas d'une lecture de mémoire.
- **Parité vérifiée par `diff`** entre `src/common/mojang` et `src/common/yarn` : seuls des renommages de mapping
  subsistent.

### 4.1 Sortie de compilation

Une seule passe à six cibles, sous JDK 25 et sous le verrou partagé, sur l'arbre contenant le portage
(`DeepSwapManager.java` daté 12:12) :

```
$ export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-25/jdk-25.0.1+8"
$ bash ~/.capy/work/gradle-locked.sh --console=plain \
    :v26_2:build :v26_3:build :v1_21_4:compileJava :v1_21_5:compileJava \
    :v1_21_8:compileJava :v1_21_11:compileJava
[lock] verrou pris a 12:49:18 par pid 2743
> Task :v26_3:compileJava UP-TO-DATE
> Task :v26_2:compileJava UP-TO-DATE
> Task :v26_2:build UP-TO-DATE
> Task :v26_3:build UP-TO-DATE
> Task :v1_21_11:compileJava UP-TO-DATE
> Task :v1_21_4:compileJava
> Task :v1_21_5:compileJava
> Task :v1_21_8:compileJava
BUILD SUCCESSFUL in 12m 34s
16 actionable tasks: 3 executed, 13 up-to-date
[lock] gradlew termine rc=0 a 13:01:54
```

Les deux builds 26.x étaient `UP-TO-DATE` parce qu'ils avaient été compilés verts juste avant, sur le même
arbre (`BUILD SUCCESSFUL`, `:v26_2:build` + `:v26_3:build` exécutés) : `v26_3/build/classes/.../DeepSwapManager.class`
porte bien la version portée. Le premier essai de cette passe avait échoué avant toute compilation, sur
`Could not resolve net.fabricmc:fabric-loom:1.19.7 … This build uses a Java 21 JVM` — `JAVA_HOME` n'était pas
exporté dans le shell appelant (Loom 1.19.7 exige une JVM 25). Aucun code n'était en cause.

### 4.2 Audit mixin (membre par membre, `build/` chaud)

Lancement : `node ~/.capy/work/audit_mixins.mjs <worktree>` après la passe de compilation ci-dessus (165 s,
`build/` chaud, les six cibles résolues — y compris `minecraft-merged-deobf/26.2` et `/26.3`, sans quoi le
script rend des faux positifs).

```
v1_21_11 (1.21.11): 654 references checked, 5 unresolved
v1_21_8  (1.21.8) : 642 references checked, 5 unresolved
v1_21_5  (1.21.5) : 627 references checked, 5 unresolved
v1_21_4  (1.21.4) : 626 references checked, 5 unresolved
v26_2    (26.2)   : 617 references checked, 4 unresolved
v26_3    (26.3)   : 620 references checked, 5 unresolved
29 unresolved mixin references
```

**Avant / après : identiques, par construction et par mesure.** Aucun fichier du diff n'est un mixin
(`grep -c '@Mixin'` sur le fichier porté → `0`) et le script saute tout fichier sans `@Mixin`
(`audit_mixins.mjs:415`), donc l'ensemble d'entrées de l'audit est inchangé ; le seul fichier modifié est un
manager ordinaire, jamais chargé par le chaînage de mixins. Les 29 références non résolues sont toutes
antérieures et hors périmètre : `XaeroGuiMapCoordsMixin` (cible Xaero absente du jar Loom),
`ViaClientVehicleStorageMixin` (cible ViaVersion absente), `BepServerEntryMixin` (« missing shadow 0 », un membre
numérique non résolu par l'outil), et `HighwayBuilderMixin` sur `v26_3` (« reference not inside method »,
`tickDoubleMine` ne touche jamais `LocalPlayer.swing`) — les quatre familles existaient avant ce changement et
aucune ne concerne `bep.hax.managers`.

---

## 5. Réserves, et ce qu'il faudrait vérifier en jeu

1. **Rien n'est validé en jeu** — ni client, ni serveur n'a jamais été lancé sur ce projet.
2. **Le test qui trancherait** : deux restaurations de swap profond sur le même serveur, l'une à < 150 ms de ping,
   l'autre à ~400 ms, en regardant (a) que la hotbar ne contient plus l'item prêté après l'accusé, (b) que le log ne
   produit pas les avertissements `Deep swap dropped` en rafale, (c) que la case n'est pas réutilisée par un autre
   module pendant la fenêtre. Un serveur Paper/Spigot vaut aussi le détour : le trajet du clic y est vanilla, mais
   un fork qui réécrit l'inventaire changerait la donne *côté serveur* — et c'est le seul scénario que le plafond de
   6 reprises ne couvre pas élégamment (il abandonne proprement au lieu de boucler).
3. **Risque résiduel assumé dans le code yarn (donc porté tel quel)** : `answered` accepte **tout** changement d'état
   de table, pas seulement celui de notre clic. Un sync étranger dans le même tick (ramassage d'item, accusé d'un
   autre module) peut donc faire juger la restauration « répondue » un tick trop tôt. Conséquence bornée : la
   session est retirée sur la prédiction locale, et si le clic avait été jeté, l'item revient dans la hotbar sans
   reprise — le défaut d'origine, mais seulement dans cette fenêtre étroite. Je n'ai **pas** durci ce test : le brief
   demande les mêmes seuils, et la version stricte (exiger que la hotbar porte `homeStack` **et** que l'état ait
   bougé après le clic) mérite sa propre PR sur les deux pistes. À vérifier en jeu avant de la proposer.
4. **`PingTracker` sur 26.x** : `latencyMs()` est alimenté par `ClientCommonNetworkHandlerMixin.handlePing` et
   retombe sur la latence de la tab list (`PingTracker.java:58-75`). Sur un serveur qui n'envoie jamais
   `ClientboundPingPacket` et dont la tab list ne publie pas notre entrée, `latencyOr(150)` garde le plancher de
   10 ticks — comportement voulu, pas un bug.

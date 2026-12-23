# OPEN-30 — Parité 26.x : Timer au sol, BepMine « new Grim », PingTracker

## Résumé

Trois ruptures de parité entre la piste 1.21.x (tronc `yarn`) et la piste 26.x (tronc `mojang`) sont fermées,
sans aucun changement de comportement par défaut : les dix nouveaux réglages sont tous à leur valeur par défaut
existante (Timer `ground-only` `false`, `ground-speed` 4.0 lus seulement quand `ground-only` est allumé ;
`new-grim-*` et `rebreak-filler` à `false`), et `PingTracker.maxMs()` disparaît.

| Seam | Avant | Après |
|---|---|---|
| B3 Timer au sol | `ground-only`/`ground-speed` seulement sur 1.21.x | portés à l'identique sur `mojang` (mêmes clés, mêmes défauts, même point du tick) |
| B4 BepMine « new Grim » | quatre réglages + ~320 lignes seulement sur 1.21.x | portés sur `mojang` **et** `v26_3`, tous à `false` |
| B5 `PingTracker.maxMs()` | API morte, jamais remise à zéro | supprimée des deux troncs (aucun appelant, vérifié partout) |

Réserve dure, valable pour tout ce document : **aucun client ni serveur Minecraft n'a été lancé sur ce projet.**
Ce qui suit est prouvé par le code, la compilation des six cibles et l'audit mixin membre par membre. Rien n'est
validé en jeu.

---

## B3 — Timer : la porte « au sol » existe maintenant sur les deux pistes

### Le défaut, mesuré

- Tronc yarn : `src/common/yarn/java/bep/hax/mixin/meteor/TimerMixin.java:177-194` déclare `ground-only`
  (défaut `false`) et `ground-speed` (4.0, visible seulement quand `ground-only` est allumé), et
  `:216-227` les applique au même endroit du tick — `getMultiplier` en `HEAD` :
  `onGround ? groundSpeed : 1.0`, avec `onGround = player.isOnGround() && !isGliding() && !getAbilities().flying`.
- Les trois copies 1.21.x (`v1_21_4/5/8/src/main/java/bep/hax/mixin/meteor/TimerMixin.java`) sont identiques
  au tronc yarn à deux lignes près (`getEntityPos()` ↔ `getPos()`), donc elles portaient déjà les deux réglages.
- Tronc mojang avant : 255 lignes, **aucune** occurrence de `ground-only`/`ground-speed` ; le multiplicateur
  s'appliquait donc aussi en l'air.

### Le portage

`src/common/mojang/java/bep/hax/mixin/meteor/TimerMixin.java` :

- champs `groundOnly`/`groundSpeed` ajoutés au même rang (`:59-61`) ;
- les deux réglages ajoutés **après** `check-interval`, donc au même rang de l'UI que sur 1.21.x
  (`:175-192`), avec les descriptions au caractère près identiques (`:178`, `:186`) ;
- `bephax$applyAutoMultiplier` réécrit dans la forme yarn (`:210-228`) : sortie anticipée si
  `override != 1.0`, calcul de `onGround`, sortie si le module est inactif, puis la branche
  `ground-only` **avant** la branche `auto-adjust` (`:222-225`), exactement comme `yarn:224-227`.

La forme du tronc mojang était `(override == 1.0 && isActive() && autoAdjust && !NaN) → setReturnValue(...)`,
celle du tronc yarn est une suite de sorties anticipées. Les deux sont équivalentes pour le chemin
`auto-adjust` ; j'ai adopté la forme yarn pour que la branche `ground-only` puisse exister **avant** elle et que
les deux fichiers ne diffèrent plus que par leurs noms de mapping.

API utilisée côté 26.x (mêmes membres que le reste du tronc mojang) : `player.onGround()`,
`player.isFallFlying()`, `player.getAbilities().flying`.

### Ce que la porte « au sol » change côté serveur (analyse Grim)

Références relatives à `~/.capy/work/grim`, clone `6cedb68`, `common/src/main/java/ac/grim/grimac/`.

1. **Le sol n'est pas une tolérance Grim, c'est une contrainte vanilla.** Le tick serveur avance d'un cran
   par paquet de mouvement ; ce que le Timer change, c'est le **nombre** de paquets par seconde.
   `checks/impl/timer/Timer.java:69` ajoute 50 ms de solde par paquet de tick, et `:75` flague dès que ce solde
   dépasse l'horloge murale ; `:89` en retire 50 ms après un flag. Un multiplicateur `k` ajoute donc
   `(k−1)·50 ms` par tick **sans jamais être résorbé**, et `setback = 10` (`:13`) tombe en dix ticks.
   L'auteur l'écrit lui-même (`:30-42`) : « This usually flags 1.01 on low ping extremely quickly ».
2. **`TimerLimit` ne rend pas le multiplicateur sûr.** `checks/impl/timer/TimerLimit.java:56` borne seulement
   le crédit au-delà de `ping-abuse-limit-threshold` (1000 ms par défaut) : c'est un plafond de crédit de
   latence, pas une autorisation de vitesse.
3. **Sur 1.21.2+ le tick est fermé explicitement.** `checks/impl/timer/TickTimer.java:32-43` exige un
   `CLIENT_TICK_END` par paquet de mouvement et compte une violation sinon ; `canSkipTicks()` devient faux
   (`player/GrimPlayer.java:925`). Le Timer est donc le seul levier multiplicateur, et il est fermé.
4. **Ce que `ground-only` change réellement : rien côté serveur, tout côté paquets.** Comme le Timer est
   appliqué en `HEAD` de `getMultiplier`, le nombre de paquets envoyés en l'air devient 20/s (facteur 1.0) au
   lieu de `20 × ground-speed`. Le serveur voit donc, dans le cas `ground-only = true`, une cadence vanilla en
   vol et 4× au sol — c'est-à-dire un Timer qui ne peut flaguer que pendant les ticks au sol, où le solide
   sous le joueur absorbe de toute façon les micro-décalages de position. Dans le cas `ground-only = false`
   (défaut des deux pistes), rien ne change : `ground-speed` est inerte et la valeur appliquée reste
   `auto-adjust` / `multiplier`, exactement comme sur 26.x avant ce commit.

**Verdict B3** : parité prouvée par le code ; la porte « au sol » est un choix de cadence côté client, elle ne
revendique aucune tolérance Grim. **À vérifier en jeu** : que `ground-only` à `true` + `ground-speed` 4.0 tienne
effectivement le sol sans `Timer`/`TickTimer` (attendu : non, cf. point 1) — c'est un réglage de confort, pas un
bypass, et il est **off par défaut** pour cette raison.

---

## B4 — BepMine : la famille « new Grim » existe maintenant sur 26.x

### Le défaut, mesuré

- Tronc yarn `src/common/yarn/java/bep/hax/modules/BepMine.java:239-281` : `new-grim-bypass`,
  `new-grim-double`, `new-grim-rebreak`, `rebreak-filler`, tous `defaultValue(false)`, câblés dans le module
  (`:558-561` champs d'état, `:875-916` tick de re-break, `:1369` double-break, `:1459-1640` stratégies,
  `:1788` garde de `shouldBypass`, `:2911` record `BypassTarget`).
- Tronc mojang et `v26_3` : 0 occurrence de `new-grim-*`, 0 occurrence de `rebreak-filler`, 0 occurrence de
  `BypassTarget` — la piste 26.x s'arrêtait à `grim-bypass`.

### Le portage

Porté **à l'identique** sur `src/common/mojang/java/bep/hax/modules/BepMine.java`, puis reporté dans
`v26_3/src/main/java/bep/hax/modules/BepMine.java` (qui reste, comme avant, la copie de la surcharge 26.3 :
seule différence avec le tronc = l'import `ServerboundSwingPacket` et la signature `swing(hand, SwingAnimation.DEFAULT, false)`).

| Élément | mojang (après) |
|---|---|
| les quatre réglages | `:233-277` (même ordre qu'en yarn : après `grim-bypass`, avant `swing`) |
| champs d'état | `:558-564` |
| branches du tick de re-break | `:875-916`, `:950-955` |
| `reset` de `clearRebreak()` | `:1116-1122` |
| `new-grim-double` → `MiningManager.endPacket` | `:1364-1366` |
| `sendBypassStart` scindé ancien/new | `:1452-1487` |
| `findInstantBypassTarget()` | `:1489-1527` |
| `sendNewGrimAirDig()` | `:1529-1553` |
| `sendNewGrimRebreakRestart()` | `:1555-1616` |
| `fillerModeActive()` / `isFillerStack()` / `canInstantBreak()` / `countFillerItems()` | `:1630-1686` |
| `tickRebreakFiller()` / `sendFillerBreak()` | `:1688-1756` |
| garde de `shouldBypass()` | `:1783-1785` |
| record `BypassTarget` | `:2915-2916` |

Preuve de complétude : le diff normalisé (les préfixes `meteordevelopment.meteorclient.settings.` retirés)
entre les deux troncs ne contient plus **aucune** différence fonctionnelle dans `BepMine.java` — il ne reste que
des renommages de mapping (`getConnection`↔`getNetworkHandler`, `level`↔`world`, `ServerboundPlayerActionPacket`↔
`PlayerActionC2SPacket`, `getDestroySpeed`↔`getHardness`, etc.). Avant ce commit, le même diff contenait 707
lignes ajoutées / 299 retirées dont les ~320 lignes de la famille « new Grim ».

### Deux écarts yarn→mojang corrigés au passage (ils bloquaient le portage ou laissaient une divergence)

1. **`getInteractDirection` pouvait rendre `null`** sur mojang (`Direction bestDir = null`). Le tronc yarn a
   déjà le correctif (`Direction bestDir = Direction.UP`, avec le commentaire d'origine). Les quatre nouveaux
   points d'envoi passent ce `Direction` directement dans le paquet (`ServerboundPlayerActionPacket(..., direction, ...)`)
   et dans `getInteractDirection` : un `null` y serait une NPE. Aligné sur yarn
   (`src/common/mojang/.../BepMine.java:2210-2216`).
2. **La latence de `BepMine`** lisait `PlayerInfo` en direct côté mojang
   (`mc.getConnection().getPlayerInfo(uuid).getLatency()`, repli 200) alors que yarn lit
   `PingTracker.get().latencyOr(200)`. Le portage utilise la même source que yarn pour
   `newGrimRestartCountdown` (`:1596`) ; laisser deux sources de ping dans le même fichier aurait reproduit
   exactement le type de divergence que ce thread ferme. Aligné sur `PingTracker` (`:2504-2506`), et l'import
   `PlayerInfo` devenu inutile est retiré.

### Analyse Grim des quatre stratégies

Références : `~/.capy/work/grim`, `common/src/main/java/ac/grim/grimac/`.

**Le cadre commun.** Tous les envois passent par `sendDig`/`sendOwnedDig`, donc par `canSendDigNow()` qui exige
`this.inTickHead` : les paquets de dig partent **avant** le paquet de position du tick. Conséquence directe sur
`misc/Post.java:74-82` : `post` n'est alimenté que si un paquet de tick a déjà été vu (`sentFlying`), et il est
vidé à chaque paquet de tick ; un dig envoyé en tête de tick n'est donc jamais « post ». `Post` ne flague
d'ailleurs qu'après `player.isTickingReliablyFor(3)` (`:49`). Tous les paquets portent une séquence réelle
(`GrimUtils.nextSequence()`) et une face réelle (`Direction` → id 0..5), donc `breaking/InvalidBreak.java:27`
(« face id impossible ») n'est pas atteignable.

1. **`new-grim-bypass` — remplacer le dig dans le vide par un vrai bloc instantanément cassable.**
   L'ancien contournement envoie un `START` à `pos.getY() + 955` (au-dessus de la limite de construction) pour
   faire s'effondrer la prédiction de temps de casse de Grim. Ce paquet est un dig **sur de l'air** :
   `breaking/AirLiquidBreak.java:59-68` liste explicitement `block.isAir()` parmi les cas invalides, donc chaque
   bypass ancien coûte un flag — c'est écrit noir sur blanc dans la description du réglage `grim-bypass` livrée
   depuis #7. La variante « new Grim » cherche à la place un bloc réel à moins de 5 blocs
   (`findInstantBypassTarget`, delta ≥ 1.0 avec le slot chaud) et envoie `START`+`STOP` sur ce bloc :
   le bloc n'est ni de l'air, ni de l'eau, ni de la lave, sa dureté n'est pas -1 → `invalid = false`
   (`AirLiquidBreak.java:59-68`), et la casse est **légale au sens de `FastBreak`** puisque la tuile tombe en un
   tick pour le serveur aussi. `MultiBreak` (`breaking/MultiBreak.java:40-47`) n'est pas touché : les deux
   paquets visent la **même** position et la **même** face. Quand aucun bloc instantané n'est trouvé ou que le
   joueur n'est pas au sol, `shouldBypass` rend `false` (`:1783`) : la stratégie s'abstient au lieu de dégrader.
   Reste que la séquence `START`+`STOP` sur un bloc tiers perturbe le monde du joueur (un bloc disparaît) —
   d'où `false` par défaut.
2. **`new-grim-double` — sortir le `FINISH` du bloc primaire avant le `START` du suivant.** La différence avec
   `double-break` (déjà existant) est que le bail `MiningManager` est libéré explicitement entre les deux
   (`MiningManager.get().endPacket(this, primary.pos)`, `:1364-1366`), donc le `START` du bloc suivant n'est plus
   envoyé sous un bail qui décrit l'ancien bloc. C'est ce que le serveur voit : deux casses **séquentielles**,
   chacune avec son propre `START`/`STOP`. La limite est connue et non contournée : `MultiBreak.java:40` flague
   un dig sur une position **ou une face différente** dans le même tick de mouvement, et il n'est ignorable que
   si le client peut sauter des ticks (`player.canSkipTicks()`, `:43`) — ce qui est faux sur 1.21.2+
   (`timer/TickTimer.java:32-43`). Donc la stratégie n'est dans les tolérances que si les deux casses sont
   séparées par un paquet de mouvement ; c'est exactement pour cela qu'elle est **off par défaut** et n'est pas
   proposée autrement.
3. **`new-grim-rebreak` — `START`+`STOP` sur le trou vide, puis re-`START` quand le serveur remet le bloc.**
   Le re-`START` attend `PingTracker.latencyOr(100)/50 + 1` ticks (`:1596`) : le délai vient du ping mesuré, pas
   d'une constante. Côté checks : le `START` sur le trou vide est un dig sur de l'air, donc `AirLiquidBreak`
   (`:59-68`) le voit — c'est le même coût que l'ancien bypass, assumé. Le `STOP` juste après ne touche ni
   `FastBreak` (bloc déjà prédit air : `FastBreak.java:143-144` sort si `observedType` est de l'air) ni
   `MultiBreak` (même position, même face). Ce que la stratégie gagne est le **rythme** : le bloc remis par le
   serveur est cassé au tick où le client le voit, avec la visée déjà reçue. Elle ne prétend pas passer
   `AirLiquidBreak`.
4. **`rebreak-filler` — poser un bloc instantanément cassable dans le trou, puis le casser.** C'est la variante
   sans dig dans le vide : tant que le trou est vide, le module place (`PlacementUtils.placeBlock`, chemin de
   pose arbitré du projet) au lieu de creuser, attend la confirmation serveur du remplacement
   (`rebreakReplacePending` → `fillerConfirmed`), puis envoie `START`+`STOP` sur un **vrai** bloc. Donc
   `AirLiquidBreak` n'est pas atteint, `NoSwingBreak` est satisfait (`sendSwing()` est émis avec la casse,
   `:1728`), et `FastBreak` voit une casse instantanée (delta ≥ 1.0 vérifié côté client par `canInstantBreak`,
   `:1650-1668`). Le prix est ailleurs : le placement est un paquet `USE_ITEM_ON` de plus, jugé par
   `RotationPlace`/`Post`, et il consomme l'inventaire (`countFillerItems` réserve le stock, `:1670`). `false`
   par défaut.

**Verdict B4** : le portage est prouvé par le code et par la compilation. Aucune des quatre stratégies n'est
activée par défaut, donc **aucun changement de comportement** pour un utilisateur existant : 26.x se comporte
exactement comme avant tant que les quatre réglages restent `false`, et l'UI comme la config exposent désormais
les mêmes clés qu'en 1.21.x.

**À vérifier en jeu** (aucun client lancé) : `new-grim-bypass` sur un serveur Grim récent (le bloc instantané
existe-t-il assez souvent autour du joueur en mine ?), et le rythme de `new-grim-rebreak` sous 100 ms et sous
400 ms de ping.

---

## B5 — `PingTracker.maxMs()` supprimée

`src/common/yarn/java/bep/hax/util/PingTracker.java:70-73` (avant) exposait le maximum de ping depuis le
démarrage. Aucun appelant : recherche `maxMs` sur les deux troncs **et** les quatre cibles ne rend que la
définition et son unique écriture dans `onPing`, aucun usage dans un module (#7 inclus, vérifié sur `main` à
`2c6df52`). Conformément au ruling (« brancher un `reset()` si un module s'en sert, sinon supprimer »),
l'API et son champ sont supprimés des **deux** troncs :

- `yarn/.../PingTracker.java` et `mojang/.../PingTracker.java` : champ `maxMs` retiré de la classe,
  écriture retirée de `onPing()`, javadoc de classe reformulée (« keeps a local average of it ») ;
- `latencyMs()` / `latencyOr(int)` inchangés, et tous les appelants existants (`BepMine`, `ControlFly`,
  `ElytraMace`, `InventoryManager`, `PistonPush`, `MinerInventoryActions`, `DeepSwapManager`) continuent de
  lire la moyenne glissante.

Décision assumée : on ne livre pas un `reset()` sur `GameJoined`/`Disconnected` pour une valeur que personne ne
lit — ce serait remplacer du code mort par du code mort. Si un module en a besoin (vague 2, `FastLatency`), la
forme à ajouter est `maxMs` + `reset()` appelé depuis les deux évènements, sur les deux troncs.

---

## Vérification

1. **Compilation des six cibles** (JDK 25.0.1, `JAVA_HOME` en forme `C:/…`) :
   `./gradlew :v26_2:build :v26_3:build :v1_21_4:compileJava :v1_21_5:compileJava :v1_21_8:compileJava :v1_21_11:compileJava`.
2. **Audit mixin membre par membre** (`~/.capy/work/audit_mixins.mjs`) sur caches Loom **chauds**, chiffres
   avant/après par cible. Aucun mixin ne change de cible ni de membre : le seul mixin touché est `TimerMixin`,
   et son injecteur reste `method = {"getMultiplier"}` / `{"<init>"}`.
3. **i18n** : `scripts/check-i18n.py` logique reproduite côté mojang (aucun catalogue ne perd de clé ; les six
   nouvelles descriptions sont présentes dans les dix catalogues des deux pistes).
4. **Parité de l'UI** : les dix clés sont identiques dans les deux arbres de ressources, donc les mêmes noms,
   les mêmes descriptions et le même ordre de groupe de réglages.

### Résultats mesurés (2026-12-23, machine du propriétaire, `WIN-1UANS8M9RHV`)

**1. Compilation — les six cibles sont vertes.**

| Invocation | Résultat |
| --- | --- |
| `./gradlew :v26_3:build` | `BUILD SUCCESSFUL in 2m 4s` |
| `./gradlew :v26_2:build :v1_21_4:compileJava :v1_21_5:compileJava :v1_21_8:compileJava :v1_21_11:compileJava` | `BUILD SUCCESSFUL in 50s` |

Les `.class` de `BepMine` et `TimerMixin` ont été réécrits après la dernière édition des sources
(`03:24`–`03:26` locales contre `03:08`–`03:09` pour les deux fichiers), donc la compilation porte bien sur le
code de cette PR et pas sur un `build/` hérité. Deux remarques de méthode : le premier lancement complet a été
tué à 1805 s pendant la configuration Loom de `v1_21_8` (trois démons Gradle d'autres threads occupaient la
machine), et un `:v26_3:compileJava` a d'abord échoué sur `Unable to delete directory … build\classes\java\main`
parce qu'un démon orphelin du build tué écrivait encore dans le dossier ; relancé sans concurrence, il passe.

**2. Audit mixin membre par membre — avant/après identiques, 29 non résolus qui préexistent.**

`node audit_mixins.mjs <racine>` sur caches Loom chauds, avant = worktree détaché sur `2c6df52` avec le
`.gradle/loom-cache/remapped_mods` réel copié dedans (sans quoi l'audit mesure à froid et rend des faux
positifs : le premier passage à froid annonçait 15 non-résolus par cible 1.21.x au lieu de 5).

| Cible | Références vérifiées | Non résolus avant | Non résolus après |
| --- | --- | --- | --- |
| `v1_21_11` (1.21.11) | 654 | 5 | 5 |
| `v1_21_8` (1.21.8) | 642 | 5 | 5 |
| `v1_21_5` (1.21.5) | 627 | 5 | 5 |
| `v1_21_4` (1.21.4) | 626 | 5 | 5 |
| `v26_2` (26.2) | 617 | 4 | 4 |
| `v26_3` (26.3) | 620 | 5 | 5 |
| **Total** | **3 786** | **29** | **29** |

Les deux fichiers d'audit sont **identiques octet pour octet** (`diff` vide) : cette PR n'ajoute aucun
non-résolu. Les 29 lignes restantes sont toutes antérieures et hors périmètre : `XaeroGuiMapCoordsMixin`
(`render`/`method_25394` absents de la version de Xaero fournie), `ViaClientVehicleStorageMixin`
(`ClientVehicleStorage` absent du jar ViaVersion fourni), `BepServerEntryMixin` (shadow `0`), et
`HighwayBuilderMixin` (`tickDoubleMine` ne touche pas `swing` sur `v26_3`). `TimerMixin` n'apparaît dans
**aucune** ligne, sur aucune cible, ni avant ni après : son `@Shadow` et ses deux `method = {…}` résolvent.

Deux ajustements d'outillage, à signaler parce qu'ils changent la portée de la mesure : le script d'origine ne
regardait que `~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged`, où **les cibles 26.x
n'ont pas de jar** (elles vivent sous `minecraft-merged-deobf/<mc>/`), et il sortait donc `no jar` pour `v26_2` et
`v26_3`. La version utilisée ici (`audit_mixins2.mjs`) ajoute ce second dossier, ce qui fait passer l'audit de
quatre à six cibles. Sans cela, les deux cibles mojang — celles que cette PR modifie le plus — n'étaient pas
auditées du tout.

**3. Preuve `javap` sur le jar Meteor de chaque cible** (le mixin vise `meteordevelopment…world.Timer`,
`remap = false`, donc c'est le jar Meteor qui compte, pas celui de Minecraft) :

```
$ javap -p -cp meteor-client-<v>-SNAPSHOT.jar meteordevelopment.meteorclient.systems.modules.world.Timer
  private final meteordevelopment.meteorclient.settings.SettingGroup sgGeneral;      // 1.21.4, 1.21.11, 26.2, 26.3
  private final meteordevelopment.meteorclient.settings.Setting<java.lang.Double> multiplier;
  private double override;
  public double getMultiplier();
```

Les quatre membres que `TimerMixin` shadowe ou cible existent sur 1.21.4, 1.21.11, 26.2 et 26.3. Le corps de
`onInit` (`@Inject(method = {"<init>"}, at = @At("TAIL"))`) écrit bien dans `sgGeneral`, et celui de
`bephax$applyAutoMultiplier` (`@Inject(method = {"getMultiplier"}, at = @At("HEAD"), cancellable = true)`) lit
`override` avant de poser `cir.setReturnValue(…)` — c'est-à-dire l'appel visé est utilisé **dans le corps** de
la méthode annotée, pas seulement nommé.

**4. Parité `TimerMixin` yarn ↔ mojang après normalisation des API**
(`isOnGround`↔`onGround`, `isGliding`↔`isFallFlying`, `Vec3d`↔`Vec3`, `ClientChunkManager`↔`ClientChunkCache`,
préfixes `meteordevelopment.meteorclient.settings.` et alias de builders retirés) : le `diff` ne contient que des
renommages de mapping. Le bloc des deux réglages (`ground-only` à `false`, `ground-speed` à `4.0` visible sous
`groundOnly`), l'ordre après `check-interval` et la branche `ground-only` avant `auto-adjust` sont identiques
caractère pour caractère.

**5. Copies divergentes — inventaire refait, rien oublié.** `git ls-files` :

- `TimerMixin.java` : tronc yarn, tronc mojang, `v1_21_4/5/8`. Les trois copies de version contiennent déjà
  `ground-only` (elles dérivent du tronc yarn, non modifié par cette PR) ; elles ne diffèrent du tronc que par
  `getEntityPos()`↔`getPos()`. Rien à reporter.
- `BepMine.java` : tronc yarn, tronc mojang, `v1_21_4`, `v26_3`. `v1_21_4` était **déjà** à jour (famille complète :
  `rebreak-filler`, 4 `sendNewGrim*`, `tickRebreakFiller`, `findInstantBypassTarget`) et ne diffère du tronc yarn que
  par `PlayerInventoryAccessor.getSelectedSlot()`↔`getInventory().selectedSlot` ; il n'est donc pas touché par cette
  PR. `v26_3` a été régénéré depuis le fichier mojang.
- `PingTracker.java` : deux troncs seulement, aucune copie de version (vérifié).
- Aucun autre fichier touché : `git diff --stat` = 15 fichiers, dont 10 catalogues i18n.

**6. i18n — ajouts seuls, six clés présentes partout.** Comparaison programme des 20 catalogues (10 locales ×
2 pistes) entre `2c6df52` et l'arbre de travail :

```
mojang de_de … zh_cn : added=6  changed=0  lost=0
yarn   de_de … zh_cn : added=0  changed=0  lost=0   (les six clés y étaient déjà)
```

Les six clés ajoutées sont présentes dans les **20** catalogues, avec une valeur identique entre les deux pistes
pour chacune des 10 locales. Aucune clé existante n'a changé de valeur, aucune n'a disparu. Les clés sont les
phrases anglaises elles-mêmes, conformément à la convention du dépôt.

**7. Réglages : aucun défaut ne change de comportement.** Les quatre réglages `BepMine` (`new-grim-bypass`,
`new-grim-double`, `new-grim-rebreak`, `rebreak-filler`) sont à `false`, et `ground-only` à `false` avec
`ground-speed` à `4.0` inerte tant que `ground-only` est faux : un utilisateur 26.x qui ne touche à rien obtient
exactement le comportement d'avant cette PR.

### Ce qui n'est pas prouvé

- **Rien n'a été lancé en jeu.** Aucun client, aucun serveur, aucune session Grim : ni les trois seams, ni la
  famille new-grim, ni le timer sol ne sont validés par l'exécution. Tout ce qui précède est statique
  (compilation, `javap`, audit de bytecode, inventaire de fichiers).
- **Le contournement Grim n'est pas mesuré.** L'analyse de la section Grim est une lecture de `FastBreak`,
  `AirLiquidBreak`, `MultiBreak`, `InvalidBreak`, `Post` et `Timer` à la version `6cedb68` du clone ; elle prédit
  ce que le serveur accepte, elle ne l'observe pas. En particulier le sort du FINISH d'un bloc cassable
  instantanément reste une lecture de code (`FastBreak.java:93-100` + l'abandon anticipé sur `target == null`),
  pas une mesure : le rapport ne prétend pas que Grim annule ce paquet.
- **`NoSwingBreak` sur les chemins re-break.** `sendNewGrimAirDig` et `sendNewGrimRebreakRestart` n'émettent pas de
  swing propre ; sur un serveur où `NoSwingBreak` est actif, ces ticks peuvent flagger. La forme existe déjà à
  l'identique côté 1.21.x, donc ce n'est pas une régression de cette PR, mais ce n'est pas corrigé non plus.


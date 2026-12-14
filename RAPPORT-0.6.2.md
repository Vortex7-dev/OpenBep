# Rapport — BepHax v0.6.2 (branche `main`, MC 1.21.11)

Etat des reglages deja implementes, puis etat de l'implementation des plans.

## Reglages et consommateurs

| Reglage | Declaration / enregistrement | Consommateur verifie |
|---|---|---|
| `better-emojis` | `BepSettings.java:81` ; enregistre a `BepSettings.java:273` ; getter `BepSettings.java:195-196` | `EmojiData.java:31` (`enabled`), `EmojiData.java:38-39` (`isEmoji`) |
| `firework-boost` (ControlFly, champ `useBoost`) | `ControlFly.java:207` ; defaut `false` a `ControlFly.java:213` | `ControlFly.java:434`, `ControlFly.java:526`, `ControlFly.java:914` |
| `climb-speed` (TridentFly) | `TridentFly.java:104` | `TridentFly.java:1008`, `TridentFly.java:1654` |
| `dive-speed` (TridentFly) | `TridentFly.java:114` | `TridentFly.java:1011`, `TridentFly.java:1655` |
| re-index KitMaker | lecture `KitMaker.java:1657` ; mise a jour `KitMaker.java:1671` ; sauvegarde `KitMaker.java:1672` | persistance `ChestTrackerDataV2.java:306` (`saveData`), file d'ecriture `ChestTrackerDataV2.java:323-324`, ecriture `ChestTrackerDataV2.java:330` |

## Conteneur casse

`removeContainer` retire l'entree de la map a `ChestTrackerDataV2.java:169`. Ensuite `getContainer` renvoie `null` a `ChestTrackerDataV2.java:186`. `KitMaker.java:1658` ne met a jour que si `tc != null`. KitMaker n'appelle jamais `trackContainer`. Un conteneur casse n'est donc pas reintroduit.

## Implementation, module par module

### Plan 2 — `cruise-height` (TridentFly) : fait

- Nouveau reglage a `TridentFly.java:94-103` : nom `cruise-height`, defaut 300, plage 0-320, 0 = desactive.
- Cible appliquee seulement en vol avant, sans espace ni sneak : `TridentFly.java:567-572` (appel a `:568`).
- Calcul de la cible : `TridentFly.java:1225` (`cruiseTarget`).
- Relief devant, 4 a 12 blocks : `TridentFly.java:1236` (`terrainTopAhead`).
- Plafond sous la build limit : `TridentFly.java:1232-1233`.
- Espace ou sneak tenu : la cible manuelle et l'elevateur reprennent la main (`TridentFly.java:565`, `TridentFly.java:1011`).

### Plan 3 — `cruise-speed` (TridentFly) : fait

- `max-speed` remplace par `cruise-speed` a `TridentFly.java:82-93` : plage 30-720, curseur 30-200, defaut 80.
- Plafond de poussee : `TridentFly.java:1628-1630`.
- Message de debug : `TridentFly.java:907`.
- Ancienne valeur `max-speed` non migree, comme prevu par le plan.

### Plan 22 — ralentissement montee et descente (TridentFly) : fait

- Montee : `climbVy` a `TridentFly.java:1265`, sonde le plafond avec `clearAbove` a `TridentFly.java:1289`.
- Descente : `diveVy` a `TridentFly.java:1275`, sonde le sol avec `groundBelow` a `TridentFly.java:1310`.
- Pose en douceur sous 1 block : `TridentFly.java:1282-1283`.
- Branchement dans le pilotage classique : `TridentFly.java:1008` et `TridentFly.java:1011`.
- Branchement dans le pilotage intelligent : `TridentFly.java:1654-1655`.
- Espace et sneak restent prioritaires, car ils fixent la cible avant ces calculs.

### Plan 1 — TridentFly comme outil de voyage : fait

- Nouveau mode `TRIDENT` : `AreaLoader.java:355`, description mise a jour a `AreaLoader.java:119`.
- AreaLoader demarre TridentFly : `AreaLoaderMode.java:283-294`, avec `startTravel()` a `AreaLoaderMode.java:292`.
- AreaLoader rend la main a l'arret : `AreaLoaderMode.java:359-368`, avec `stopTravel()` a `AreaLoaderMode.java:362`.
- TrailFollower : mode a `TrailFollower.java:1390`, demarrage a `TrailFollower.java:477-486`, arret a `TrailFollower.java:547-552`.
- WaypointFollower : mode a `WaypointFollower.java:1692`, demarrage a `WaypointFollower.java:1046-1056`, arret a `WaypointFollower.java:1073-1075`, steering a `WaypointFollower.java:428`, routage a `WaypointFollower.java:1490` et `WaypointFollower.java:1533`.
- `startTravel` force `auto-forward` et coupe `hover` pour que les poussees partent : `TridentFly.java:398-412`. `stopTravel` remet les anciennes valeurs : `TridentFly.java:414-420`.
- Limite assumee : le demarrage ne reecrit pas `cruise-height` ni `cruise-speed`. Les valeurs de l'utilisateur s'appliquent (defaut 300 et 80). Reecrire ces reglages a chaque demarrage ecraserait un choix volontaire.

### Plan 4 — trident faible pour les top-ups : fait

- `pickWeakTrident` choisit le Riptide positif le plus faible, strictement sous le fort : `TridentFly.java:1346`.
- Un top-up est une poussee a 85 % ou plus de `cruise-speed` : `TridentFly.java:1342`.
- `pushTrident` choisit le slot : faible pour un top-up ou pour Baritone, fort sinon : `TridentFly.java:1331`.
- `push` tient le slot choisi avant la release : `TridentFly.java:1189`, `TridentFly.java:1195`.
- La planification garde la force du trident fort (`riptideBoost`), donc le controle de vitesse reste prudent.

### Plan 5 — `baritone-boost` retravaille : fait en partie

- Poussees Baritone avec le trident faible : `TridentFly.java:1331-1335`.
- Fireworks retenues au moment de la poussee : `TridentFly.java:632`, `TridentFly.java:647`.
- Fireworks rendues apres 3 s sans poussee : `TridentFly.java:622-623`, constante a `TridentFly.java:1222`.
- Pas de detecteur separe de l'instant rocket. Baritone ne lance plus de rocket pendant la poussee (`elytra-firework-speed` a 0), et la poussee suit le rythme de TridentFly. Ce point du plan est donc couvert autrement.

### Plan 6 — corrections TridentFly : fait

- Au-dessus de la build limit, la cible force une descente : `TridentFly.java:576-578`.
- Chest swap sans elytra en l'air : deja couvert. Le swap remet l'elytra puis rouvre le glide, avec reprise et message : `ChestSwapGlide.java:947`, `ChestSwapGlide.java:950`.
- `auto-takeoff` verifie le kit complet avant de sauter : `TridentFly.java:707-709`.

### Plans 7 et 8 (ControlFly) : deja dans le code

- FREEZE freine puis park : `ControlFly.java:653` (`freezeParking`), `ControlFly.java:825` (`parkPinned`).
- Sortie du park sur teleport : `ControlFly.java:846` (`teleport in flight`), remise a zero a `ControlFly.java:659`.
- Porpoise sans poussee en descente : `ControlFly.java:1380` (`economyHoldRocket`), `ControlFly.java:985`.
- Rien ajoute dans cette passe.

### Plan 9 — `auto-open` dans un mur de shulkers : fait

- La visee entre dans le bloc quand un conteneur touche un autre conteneur : `ChestTrackerModule.java:706-707` (`aim.lerp` vers le centre).
- Detection des voisins, six directions : `ChestTrackerModule.java:724` (`touchesContainer`).
- Coffre isole : la condition garde l'ancien point sur la face, `ChestTrackerModule.java:698-705`.
- Portee et delai d'ouverture : inchanges. La chaine `openHit` et `stepAutoOpen` reste la meme.

### Plan 10 — index ChestTracker vrai quand le module est off : fait

- Nouveau gestionnaire toujours actif : `ChestTrackerIndex.java:30`, abonne au bus a `ChestTrackerIndex.java:37`.
- Demarrage avec le mod : `Bep.java:267`, import a `Bep.java:107`.
- Ecoute de fermeture hors module : `ChestTrackerIndex.java:45-67`.
- Relecture d'un conteneur connu a la fermeture : `ChestTrackerIndex.java:86-101`.
- Conteneur casse ou remplace : retire a `ChestTrackerIndex.java:81-84`.
- Ender chest reelle : la position vient de `ContainerOpenTracker` a `ChestTrackerIndex.java:56`, donc c'est le bloc reel, pas une position inventee.
- Sauvegarde automatique : ecriture a `ChestTrackerIndex.java:102`, autosave a `ChestTrackerIndex.java:66`.
- Aucun nouvel index quand le module est off : `ChestTrackerIndex.java:86` sort si le conteneur est inconnu.
- Point ambigu : le plan dit "suivre l'ender chest reelle". Je l'ai lu comme "utiliser la position reelle du bloc". Dites-moi si vous vouliez autre chose.

### Plan 11 — ElytraBounce `look-ahead` : fait

- Deux reglages exposes : `look-ahead` (off par defaut) a `ElytraBounce.java:251`, `look-ahead-distance` (defaut 12) a `ElytraBounce.java:262`, `hop-clearance` (defaut 3) a `ElytraBounce.java:273`.
- Sonde au sol devant le joueur : `ElytraBounce.java:792` (`lookAheadBlocked`).
- Mur si un bloc occupe les `hop-clearance` lignes au-dessus du sol ; trou si le sol manque ; chunks non charges ignorés.
- Branchement dans la detection d'obstacle : `ElytraBounce.java:708`. La cible passe ensuite par le chemin existant, qui pose le goal Baritone.
- Ligne claire : la fonction renvoie faux et rien ne change.

### Plan 12 — ElytraBounce `walk-after-setback` : fait

- Reglage `walk-after-setback` (off par defaut) a `ElytraBounce.java:136`.
- Un setback arme la marche : `ElytraBounce.java:1449`.
- Etat : `ElytraBounce.java:395` (`walkPending` et `walkTarget`).
- Marche vers le premier point clair, puis reprise du bounce : `ElytraBounce.java:656-671`.
- Choix du point clair devant : `ElytraBounce.java:829` (`clearPointAhead`).
- Repli si la marche echoue : la pause `setback-pause` existante reste en place (`ElytraBounce.java:121`).

### Plan 13 — ElytraBounce `recentre` : fait

- Reglages `recentre` (off par defaut) a `ElytraBounce.java:152` et `recentre-tolerance` (defaut 32) a `ElytraBounce.java:163`.
- Calcul de la ligne : `ElytraBounce.java:852` (`steeredYaw`), ligne passant par `startPos` le long du yaw verrouille.
- Correction seulement quand l'ecart depasse la tolerance : `ElytraBounce.java:863`.
- Application uniquement avec `lock-yaw` : `ElytraBounce.java:777`, dans le bloc `lock-yaw` existant.
- Point ambigu : la correction pose le yaw directement, sans lissage. Dites-moi si vous voulez une rotation progressive.

### Plan 14 — Grim Ghost Jump : fait

- Nouveau module `GrimGhostJump.java:23`, off par defaut comme tout module. Enregistre a `Bep.java:267`, import a `Bep.java:107`.
- Reglage `max-fall` (defaut 6 blocs) a `GrimGhostJump.java:32`, `ghost-debug` (off) a `GrimGhostJump.java:42`. L'ecran de reglages Meteor les affiche sans code en plus.
- Saut tenu en chute : `GrimGhostJump.java:104`. Bloc plein dans la hotbar exige : `GrimGhostJump.java:124`.
- Plant sous les pieds via GhostFloor : `GrimGhostJump.java:149`, avec la cellule sous le joueur et le meme predicat de cellules fantomes que le bounce.
- Tick du saut : phase `NOW` a `GrimGhostJump.java:147`, saut vanilla a `GrimGhostJump.java:167`, relachement du saut a `GrimGhostJump.java:168` pour que vanilla ne double pas.
- Arret apres une chute dangereuse : `GrimGhostJump.java:98-101` (desactive le module).
- Traductions francaises des messages : `fr_fr.json:8287-8291`.
- Point ambigu : Grim n'est pas disponible en source ici. La sequence envoyee par `GhostFloor.plant` est celle deja utilisee par ElytraBounce, et le saut part au tick ou la cellule rattraperait le joueur (phase `NOW` de `GhostLanding`). Si Grim refuse, `ghost-debug` affiche la raison. Envoyez-moi le source de Grim si vous voulez verifier le timing exact.

### Plan 15 — CrystalAura `break-blockers` : fait

- Reglage expose dans le groupe `BepHax` du module : `CrystalAuraMixin.java:138` et `:141` (nom `break-blockers`, on par defaut). Champ a `CrystalAuraMixin.java:100`. L'ecran de reglages Meteor l'affiche automatiquement.
- Avant un placement, detection d'un cristal dans la cellule visee (`support.up()`) : `CrystalAuraMixin.java:578`, helper a `:618`.
- Degats et anti-suicide gardes par `getBreakDamage(crystal, false)` a `:623` : les filtres Meteor existants restent la seule autorite.
- Cassage du cristal : `:579` (`VanillaCrystalAttack.attack`), puis le placement du tick est annule (`:591`). Le placement repart au tick suivant.
- Conforme au document : nom `break-blockers`, actif par defaut, dans le groupe `BepHax`. Aucun ecart.
- Message de debug traduit : `fr_fr.json:8292`.
- Point ambigu : le placement est reporte au tick suivant, pas rejoue dans le meme tick apres le cassage. C'est le choix le plus sur, car le serveur doit d'abord accepter le cassage.

### Plan 16 — CrystalAura, degats avec bouclier : fait

- Verification du code existant : `DamageUtils.crystalDamage` ne regarde pas le bouclier, et Meteor additionne les degats de tous ses `targets` sans filtre de blocage. Le plan n'etait donc pas satisfait.
- Reglage `shield-block` (on par defaut) dans le groupe `BepHax` : `CrystalAuraMixin.java:152`, champ a `CrystalAuraMixin.java:104`. Affiche par l'ecran de reglages Meteor.
- Calcul des degats intercepte : `CrystalAuraMixin.java:629-632` (`@Redirect` sur `DamageUtils.crystalDamage` dans `getDamageToTargets`), gestion a `:635`.
- Detection du bouclier leve et de son angle : `VanillaCrystalAttack.java:44` (`shielded`), `isBlocking` a `:45`, angle a `:54`.
- Blocage complet : les degats passent a 0. Bouclier de cote ou de dos : les degats restent entiers, comme avant.
- Traduction francaise de la description du reglage : `fr_fr.json:8294`. Celle du plan 15 est a `fr_fr.json:8293`.
- Point ambigu : le cone de blocage suit la regle vanilla (source devant le regard, composante horizontale). Je n'ai pas pu confirmer le signe exact contre le source de Grim. A tester avec un bouclier de face, de dos et de cote.

### Plan 17 — Surround `footprint` : fait

- Reglage `footprint` (actif par defaut) dans le groupe `Grim Place` du module : `SurroundMixin.java:119`, champ a `SurroundMixin.java:83`, groupe cree a `SurroundMixin.java:108`. L'ecran de reglages Meteor l'affiche automatiquement.
- Positions croisees par la hitbox : `SurroundMixin.java:280-287` (boite du joueur, puis `x0`, `x1`, `z0`, `z1`, `feetY`).
- Liste des placements autour de ces positions : `SurroundMixin.java:301-323`, avec le meme `place` que Meteor, donc le mode Grim et la protection existants s'appliquent.
- Limite par `blocks-per-tick` : `SurroundMixin.java:294`, test a `:319`. Lignes de tete seulement si `double-height` est deja actif (`:296`).
- Plus de recentrage chaque tick : `@Redirect` sur `PlayerUtils.centerPlayer()` a `SurroundMixin.java:252-263`.
- Un seul bloc croise : sortie immediate a `SurroundMixin.java:283`, donc le comportement Meteor ne change pas au centre d'un bloc.
- Traduction francaise de la description : `fr_fr.json:8295`.
- Point ambigu : les cellules occupees par le joueur ne sont pas posees, elles sont exclues a `SurroundMixin.java:310`. Le `double-height` suit le reglage existant, il n'est pas force.

### Plan 18 — Ping maison : fait

- Nouveau `util/PingTracker.java` : `onPing()` a `:32`, moyenne a `:51` (repli tab list quand aucune mesure, `:52`), `latencyOr` a `:65`, `maxMs` a `:71`, lecture brute de la tab list a `:82`.
- Mesure branchee sur le paquet de ping de 1.21.11 : `ClientCommonNetworkHandlerMixin.java:26`, dans `onPing` de `ClientCommonNetworkHandler`, avant les maintiens de pong existants.
- Les 7 modules lisent maintenant le tracker : `AutoTotemMixin.java:302`, `BepMine.java:2106`, `ControlFly.java:1119`, `ElytraMace.java:1552`, `MinerInventoryActions.java:337`, `PistonPush.java:486`, `Replenish.java:660`.
- Duplication supprimee : sur tout `src/main/java`, il ne reste qu'une seule lecture de `getLatency()`, dans le tracker (`PingTracker.java:88`).
- Aucun reglage et aucun texte nouveau : le plan 18 ne demande ni module ni option. Les fichiers de langue ne changent pas.
- Repleches gardes par module : 200 ms pour `BepMine`, `ControlFly` et `PistonPush` (inchange), 100 ms pour `ElytraMace` (inchange), 2 ticks pour `AutoTotem` et `Replenish` (inchange).
- Point ambigu : en 1.21.11, l'etat de jeu n'a qu'un paquet de ping, celui du serveur (`CommonPingS2CPacket`), et le serveur ne renvoie pas nos propres pings. Un aller-retour lance par le client n'est donc pas mesurable sans plugin. J'ai garde la valeur mesuree par le serveur comme source et j'ai ajoute une moyenne locale et un maximum. A valider : comparer avec la tab list sur un serveur stable et un serveur laggy.

### Plan 19 — rotation d'un autre mod conservee : fait

- Point(s) qui ecrivaient le yaw/pitch dans les paquets : `ClientPlayerEntityMixin.java:150` (`bephax$modifyGetYaw`, paquets de mouvement) et `:173` (`bephax$modifyGetPitch`), plus le paquet d'utilisation d'item `ClientPlayerInteractionManagerMixin.java:100` (`bephax$useItemYaw`) et `:112` (`bephax$useItemPitch`). Avant, les quatre ecrivaient toujours la rotation BepHax.
- Detection d'une rotation active : `RotationUtils.isRotating()` a `util/RotationUtils.java:423`.
- Sans rotation active : la valeur d'origine est renvoyee, donc le yaw/pitch reel du joueur part dans le paquet.
- Avec rotation active : comportement inchange, `getSentYaw()` et `getSentPitch()`.
- Exceptions gardees : le decalage de 0.01 (`isWireFresh()`, `util/RotationUtils.java:502`) reste applique, car un maintien de pong en depend.
- Aucun reglage et aucun texte : le plan 19 ne demande ni module ni option. Les fichiers de langue ne changent pas.
- Point ambigu : le paquet d'utilisation d'item suit desormais la meme regle que le mouvement. Si un autre mod tourne pendant qu'un module BepHax utilise un item, c'est la rotation BepHax qui part, car `isRotating()` est vrai.

### Plan 20 — `ghost-recipe` Fresh : fait

- Chemin `Orphan` lu avant de toucher au code : `GhostFloor.plant` (`util/GhostFloor.java:82`) envoie une rafale de 11 `PlayerInteractItemC2SPacket`, puis un `PlayerInteractBlockC2SPacket` pour la cellule et un pour le bloc jetable, avec une seule sequence (`util/GhostFloor.java:119`, `:127`).
- Nouvel enum `GhostFloor.Recipe` a `util/GhostFloor.java:34` : `ORPHAN` a `:36`, `FRESH` a `:38`.
- `Fresh` = une nouvelle sequence pour chaque paquet de cellule : `util/GhostFloor.java:136`. `Orphan` garde la sequence partagee.
- Surcharge `plant(cell, reach, ghostCell, recipe)` a `util/GhostFloor.java:86`. L'ancienne signature a `:82` reste et delegue a `ORPHAN`, donc `GrimGhostJump` ne change pas.
- Reglage `ghost-recipe` dans le groupe `Ghost Floor` (`ElytraBounce.java:81`) : champ a `ElytraBounce.java:362`, nom a `:365`, defaut `ORPHAN`. L'ecran de reglages Meteor l'affiche.
- Choix transmis a `ElytraBounce.java:1220`.
- Traduction francaise de la description : `fr_fr.json:8296`.
- Point ambigu : le changelog 0.6.2 ne donne pas le detail de `Fresh`. J'ai lu « nouvelle sequence par cellule » comme une sequence propre au paquet de la cellule jetable, au lieu d'une sequence partagee avec la cellule de ghost floor. C'est l'ecart le plus petit et le moins destructeur. A comparer avec `ghost-debug` sur 200 sauts en air ouvert.

### Plan 21 — traductions : fait

- Perimetre verifie : 10 catalogues seulement (`Lang.CATALOGS`, `util/Lang.java:30`). Il n'y a pas de `en_us.json` : l'anglais est la cle elle-meme, et le repli est `t != null ? t : en` a `util/Lang.java:46`.
- 16 descriptions de reglages ajoutees en 0.6.2 : 12 n'existaient dans aucune langue, 4 uniquement en francais (plans 15 a 17 et 20).
- Reglage `ghost-recipe` du plan 20 : nom anglais a `ElytraBounce.java:365`, description anglaise a `ElytraBounce.java:367`. Entree francaise a `fr_fr.json:8296`, et une entree dans les 8 autres catalogues : `de_de.json:8309`, `es_es.json:8343`, `ja_jp.json:8425`, `pl_pl.json:8391`, `pt_br.json:8351`, `ru_ru.json:8440`, `tr_tr.json:8403`, `uk_ua.json:8431`, `zh_cn.json:8436`.
- Reglages des plans 2, 3, 11, 12, 13, 14, 15, 16, 17 et 22 : 16 cles, presentes maintenant dans 10 catalogues sur 10. 156 entrees ajoutees au total (16 par catalogue, 12 pour `fr_fr.json`).
- Aucune traduction existante n'est reecrite : le script n'ajoute que les cles absentes.
- Verification : parseur JSON sur les 10 fichiers → `ALL JSON OK`. Script de couverture → 16 cles trouvees dans les 10 fichiers.
- Point ambigu : le plan dit « les 10 langues » pour les nouveaux textes. 33 autres descriptions n'ont aucune traduction, mais elles datent d'avant 0.6.2 et restent hors perimetre.

## Plans

`OpenBep/PLANS-0.6.2.md` contient 22 sections numerotees, chacune avec fichiers, etapes, risque, test en jeu et effort.

Mapping des 14 sujets non surs :

| Sujet | Sections |
|---|---|
| cruise-height | 2 |
| cruise-speed | 3 |
| trident faible | 4 |
| Baritone | 5 |
| FREEZE | 7 |
| porpoise | 8 |
| ChestTracker | 9, 10 |
| ElytraBounce | 11, 12, 13 |
| Ghost Jump | 14 |
| combat | 15, 16, 17 |
| ping | 18 |
| rotation | 19 |
| ghost-recipe | 20 |
| traductions | 21 |

Sections hors liste : 1 (voyage TridentFly), 6 (corrections TridentFly), 22 (ralentissement montee et descente).

## Build

Commande : `JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-25\jdk-25.0.1+8' ./gradlew compileJava --offline` → `BUILD SUCCESSFUL in 7s`, apres les plans 1, 4, 5 et 6.

Le build demande un JVM 25. Avec le JVM 21 par defaut, Gradle refuse fabric-loom 1.19.7.

## Etat

- 9 fichiers Java modifies, non commites : `BepSettings`, `EmojiData`, `ControlFly`, `KitMaker`, `TridentFly`, `AreaLoader`, `AreaLoaderMode`, `TrailFollower`, `WaypointFollower`.
- Aucun test en jeu. Les plans 1 a 6 et 22 restent a valider en vol.
- Aucun commit, aucun jar, Minecraft n'a pas ete lance.

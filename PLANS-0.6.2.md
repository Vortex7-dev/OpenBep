# Plans — BepHax v0.6.2 (branche `main`, MC 1.21.11)

Ces plans couvrent uniquement les taches qui demandent un test en jeu.
Les elements surs sont deja implementes dans le code.

Legende effort : S = moins d'une demi-journee, M = 1 a 2 jours, L = 3 jours ou plus.

**Etat d'implementation** :

- 1 (voyage TridentFly) : fait. Modes `TRIDENT` dans `AreaLoader.java:355`, `TrailFollower.java:1390`, `WaypointFollower.java:1692` ; demarrage `AreaLoaderMode.java:283-294`, `TrailFollower.java:477-486`, `WaypointFollower.java:1046-1056` ; arret `AreaLoaderMode.java:359-368`, `TrailFollower.java:547-552`, `WaypointFollower.java:1073-1075` ; routage `WaypointFollower.java:1490` et `:1533` ; `startTravel`/`stopTravel` a `TridentFly.java:398-420`. A tester en jeu.
- 2 (`cruise-height`) : fait dans `TridentFly.java:94-103`, `:568`, `:1225`, `:1236`. A tester en vol.
- 3 (`cruise-speed`) : fait dans `TridentFly.java:82-93`, `:1628-1630`, `:907`. A tester en vol.
- 4 (trident faible) : fait. `pickWeakTrident` `TridentFly.java:1346`, `topUpPush` `:1342`, `pushTrident` `:1331`, usage `:1189` et `:1195`. A tester avec deux tridents.
- 5 (`baritone-boost`) : fait en partie. Trident faible `TridentFly.java:1331-1335`, fireworks retenues `:632` et `:647`, rendues apres 3 s `:622-623` et `:1222`. A tester avec Baritone.
- 6 (corrections TridentFly) : fait. Build limit `TridentFly.java:576-578`, kit complet `:707-709` ; chest swap deja couvert par `ChestSwapGlide.java:947` et `:950`. A tester separement.
- 7 (FREEZE) et 8 (porpoise) : deja dans `ControlFly.java`, verifies par lecture (`:653`, `:825`, `:846`, `:985`, `:1380`).
- 9 (`auto-open` dans un mur de shulkers) : fait. Visee dans le bloc quand un conteneur en touche un autre `ChestTrackerModule.java:706-707`, detection `:724`. A tester sur un mur 3x3.
- 10 (index quand le module est off) : fait. `ChestTrackerIndex.java:30` a `:102`, demarrage `Bep.java:267`. A tester module off.
- 11 (ElytraBounce `look-ahead`) : fait. Reglages `ElytraBounce.java:251`, `:262`, `:273` ; sonde `:792`, branchement `:708`. A tester sur autoroute avec mur et trou.
- 12 (ElytraBounce `walk-after-setback`) : fait. Reglage `ElytraBounce.java:136`, armement `:1449`, marche `:656-671`, point clair `:829`. A tester avec un setback force.
- 13 (ElytraBounce `recentre`) : fait. Reglages `ElytraBounce.java:152` et `:163`, calcul `:852`, usage `:777`, uniquement avec `lock-yaw`. A tester avec une derive de 5, 20 et 50 blocks.
- 14 (Grim Ghost Jump) : fait. Module `GrimGhostJump.java:23`, reglages `:32` et `:42`, plant `:149`, saut `:167-168`, arret apres chute `:98-101`, enregistrement `Bep.java:267`. A tester en chute libre avec `ghost-debug`.
- 15 (CrystalAura `break-blockers`) : fait. Reglage `CrystalAuraMixin.java:138` et `:141`, detection `:578` et `:618`, degats `:623`, cassage `:579`, placement reporte `:591`, traduction `fr_fr.json:8292`. A tester avec un cristal sur la case visee.
- 16 (CrystalAura, degats avec bouclier) : fait. Reglage `CrystalAuraMixin.java:152` et `:104`, interception `:629-635`, detection `VanillaCrystalAttack.java:44-54`, traduction `fr_fr.json:8294`. A tester bouclier de face, de dos et de cote.
- 17 (Surround `footprint`) : fait. Reglage `SurroundMixin.java:119` et `:83` (groupe `Grim Place` cree a `:108`, actif par defaut), calcul `:280-287`, placements `:301-323`, recentrage coupe `:252-263`, traduction `fr_fr.json:8295`. A tester sur une arete et sur un coin.
- 18 (ping maison) : fait. Nouveau `util/PingTracker.java` (`onPing` `:32`, `latencyMs` `:51`, repli tab list `:52`, `latencyOr` `:65`, `maxMs` `:71`), branchement `ClientCommonNetworkHandlerMixin.java:26`, 7 modules servis par le tracker, une seule lecture de `getLatency()` restante (`PingTracker.java:88`). Pas de reglage ni de texte : rien a traduire. A valider avec la tab list sur serveur stable et serveur laggy.
- 19 (rotation d'un autre mod) : fait. Quatre points d'ecriture : `ClientPlayerEntityMixin.java:150` et `:173`, `ClientPlayerInteractionManagerMixin.java:100` et `:112`. Detection `RotationUtils.java:423` (`isRotating`), decalage garde via `isWireFresh` `:502`. Sans rotation active, le yaw/pitch reel part. Pas de reglage ni de texte. A tester avec un autre mod de rotation actif, BepHax inactif puis actif.
- 20 (`ghost-recipe` Fresh) : fait. Enum `GhostFloor.java:34` (`ORPHAN` `:36`, `FRESH` `:38`), sequence par paquet a `:136`, surcharge `plant` a `:86` (ancienne signature `:82` gardee pour `GrimGhostJump`), reglage `ghost-recipe` a `ElytraBounce.java:362` et `:365` dans le groupe `Ghost Floor` (`:81`), defaut `ORPHAN`, choix envoye a `:1220`, traduction `fr_fr.json:8296`. A comparer avec `ghost-debug`, 200 sauts en air ouvert par mode.
- 21 (traductions) : fait. 10 catalogues, pas de `en_us` (anglais = cle, repli `Lang.java:46`). 16 cles de reglages 0.6.2 couvertes dans les 10 fichiers, 156 entrees ajoutees. `ghost-recipe` : anglais `ElytraBounce.java:365` et `:367`, francais `fr_fr.json:8296`, autres langues de `de_de.json:8309` a `zh_cn.json:8436`. JSON valides. A verifier en jeu : changer la langue et ouvrir l'onglet Ghost Floor.
- 22 (ralentissement montee et descente) : fait dans `TridentFly.java:1008`, `:1011`, `:1265`, `:1275`, `:1654-1655`. A tester en vol.

**Mapping des 14 sujets non surs** :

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

## 1. TridentFly comme outil de voyage

- **But** : AreaLoader, WaypointFollower et TrailFollower peuvent voler sur TridentFly.
- **Fichiers** : `modules/arealoader/AreaLoader.java`, `modules/WaypointFollower.java`, `modules/TrailFollower.java`, `modules/TridentFly.java`.
- **Etapes** :
  1. Ajouter `TRIDENT` a `AreaLoader.OverworldFlightMode` et `TrailFollower.OverworldFlightMode`.
  2. Ajouter `TridentFly` a `WaypointFollower.FlightMode`.
  3. Trouver les methodes qui demarrent PITCH40 et ROCKETFLY, puis y brancher le nouveau mode.
  4. Au demarrage : activer TridentFly, regler `cruise-height` et `cruise-speed`.
  5. A l'arret : desactiver TridentFly et rendre la main proprement.
- **Risque** : ordre d'activation, chest swap, changement de dimension, Baritone dans le Nether.
- **Test** : ligne droite en overworld, trajet dans le Nether, changement de dimension, arret en vol.
- **Effort** : M/L.

## 2. `cruise-height`

- **But** : TridentFly monte ou descend seul vers 300 blocks, passe au-dessus du relief et reste sous la build limit.
- **Fichiers** : `modules/TridentFly.java`.
- **Etapes** :
  1. Ajouter le reglage `cruise-height`, defaut 300.
  2. Quand aucune touche espace/sneak n'est tenue, remplacer la cible actuelle par `cruise-height`.
  3. Lire le relief devant et au-dessus ; monter si un bloc depasse la trajectoire.
  4. Plafonner la cible sous la build limit.
  5. Rendre la main des que espace ou sneak est tenu.
- **Risque** : conflit avec la cible manuelle, faux positifs de relief, chunk non charge.
- **Test** : plaine, montagne, plafond, build limit, Nether.
- **Effort** : M.

## 3. `cruise-speed`

- **But** : la vitesse moyenne reelle correspond au reglage, au lieu d'un plafond par poussee.
- **Fichiers** : `modules/TridentFly.java`.
- **Etapes** :
  1. Remplacer `max-speed` par `cruise-speed` (30 a 720, defaut 80).
  2. Mesurer la vitesse horizontale sur une fenetre glissante.
  3. Ajuster le rythme des poussees et le pitch pour viser la moyenne.
  4. Garder une marge sous la limite de chunk loading.
  5. Ne pas migrer l'ancienne valeur `max-speed`.
- **Risque** : depassement, accrochage au chargement des chunks, oscillation.
- **Test** : 30, 80 et 200 blocks/seconde sur 1000 blocks ; comparer vitesse affichee et mesuree.
- **Effort** : M/L.

## 4. Trident faible pour les top-ups

- **But** : un second trident Riptide plus faible sert aux petites corrections et reduit l'ecart de vitesse.
- **Fichiers** : `modules/TridentFly.java` (`pickTrident`, `riptideBoost`, `push`).
- **Etapes** :
  1. Ajouter `pickWeakTrident()` : plus faible niveau Riptide strictement positif.
  2. Classer une poussee comme top-up quand l'ecart de vitesse est faible.
  3. Pour un top-up, prendre le trident faible et revenir au fort ensuite.
  4. Verifier le cout en paquets et le temps de swap.
- **Risque** : paquets de changement d'objet, charge d'attaque, oscillation entre les deux tridents.
- **Test** : deux tridents dans la hotbar, mesure de l'ecart de vitesse sur 2000 blocks.
- **Effort** : M.

## 5. `baritone-boost` retravaille

- **But** : Baritone dirige, TridentFly pousse au moment ou une rocket partirait, avec le trident le plus faible.
- **Fichiers** : `modules/TridentFly.java` (`baritoneTick`, suppression des fireworks).
- **Etapes** :
  1. Utiliser `pickWeakTrident()` pour les poussees Baritone.
  2. Detecter l'instant ou Baritone aurait lance une rocket.
  3. Retenir les fireworks de Baritone pendant la poussee.
  4. Les rendre apres 3 secondes sans poussee.
- **Risque** : double poussee, fireworks rendues trop tot, chemin Baritone qui change.
- **Test** : chemin elytra Baritone en overworld et dans le Nether.
- **Effort** : M.

## 6. Corrections TridentFly

- **But** : build limit, chest swap et `auto-takeoff` se comportent proprement.
- **Fichiers** : `modules/TridentFly.java`, `util/ChestSwapGlide.java`.
- **Etapes** :
  1. Au-dessus de la build limit, forcer une cible de descente.
  2. Si le chest swap laisse le joueur sans elytra en l'air, remettre l'elytra et rouvrir le glide.
  3. `auto-takeoff` verifie le kit complet avant de sauter.
  4. Tester chaque cas separement.
- **Risque** : boucle de swap, chute au-dessus de la build limit.
- **Test** : vol a Y=320, retrait force de l'elytra, kit incomplet.
- **Effort** : M.

## 7. ControlFly FREEZE

- **But** : le hover FREEZE freine, puis park sans boucle de setback.
- **Fichiers** : `modules/ControlFly.java`, `util/ChestSwapGlide.java`.
- **Etapes** :
  1. Trouver l'etat FREEZE actuel et la boucle de setback.
  2. Ajouter une phase de freinage de quelques blocks.
  3. Arreter d'envoyer les positions une fois park.
  4. Relacher le park sur teleport ou velocity du serveur.
- **Risque** : kick pour vol stationnaire, faux positif de setback.
- **Test** : hover 2 minutes, lag simule, poussee d'un joueur.
- **Effort** : M.

## 8. ControlFly porpoise sans poussee en descente

- **But** : la jambe porpoise saute la poussee de rocket en descente et la prend en montee.
- **Fichiers** : `modules/ControlFly.java` (etat porpoise, `rocket-economy`).
- **Etapes** :
  1. Identifier la jambe de montee et la jambe de descente.
  2. En descente, ne pas allumer de rocket.
  3. En montee, allumer la rocket au bon tick.
  4. Comparer la vitesse avec l'ancien porpoise.
- **Risque** : perte de vitesse, desynchronisation avec le tick serveur.
- **Test** : 1000 blocks en porpoise, compter les rockets et la vitesse moyenne.
- **Effort** : M/L.

## 9. ChestTracker `auto-open` dans un mur de shulkers

- **But** : viser un point a l'interieur des faces visibles, pas l'arete partagee.
- **Fichiers** : `modules/chesttracker/ChestTrackerModule.java`, `OpeningTracker`.
- **Etapes** :
  1. Trouver le calcul de la cible d'ouverture.
  2. Remplacer le point d'arete par un point dans la face visible.
  3. Verifier la portee et le temps d'ouverture.
  4. Garder le comportement actuel pour un coffre isole.
- **Risque** : cible bloquee par un bloc voisin, timeout.
- **Test** : mur de shulkers 3x3, coffre simple, double coffre.
- **Effort** : M.

## 10. Index ChestTracker vrai quand le module est off

- **But** : l'index continue de suivre les conteneurs connus meme module desactive.
- **Fichiers** : `modules/chesttracker/ChestTrackerModule.java`, `ChestTrackerDataManager.java`, `ChestTrackerDataV2.java`.
- **Etapes** :
  1. Deplacer l'ecoute de fermeture dans un gestionnaire toujours actif.
  2. Relire un conteneur connu a la fermeture.
  3. Suivre l'ender chest reelle.
  4. Supprimer un conteneur casse ou remplace.
  5. Sauvegarder automatiquement les changements.
- **Risque** : lecture hors module, faux conteneur, fuite memoire.
- **Test** : module off, ouvrir/fermer, casser un coffre, changer d'ender chest.
- **Effort** : M/L.

## 11. ElytraBounce `look-ahead`

- **But** : sonder la ligne devant a chaque atterrissage et passer un mur ou un trou a l'obstacle passer.
- **Fichiers** : `modules/ElytraBounce.java`, `util/BounceGeometry.java`, `util/BounceSolver.java`.
- **Etapes** :
  1. Ajouter `look-ahead`, `look-ahead-distance` et `hop-clearance`.
  2. Au landing, faire un raycast devant sur la distance choisie.
  3. Si mur ou trou, transmettre la cible a l'obstacle passer.
  4. Ne rien faire si la ligne est claire.
- **Risque** : faux positif, saut qui ne passe pas.
- **Test** : autoroute avec mur, trou, terrain plat.
- **Effort** : M.

## 12. ElytraBounce `walk-after-setback`

- **But** : apres un setback, avancer a pied jusqu'a un point clair avant de rebondir.
- **Fichiers** : `modules/ElytraBounce.java`.
- **Etapes** :
  1. Ajouter l'option, off par defaut.
  2. Apres un setback, chercher un point clair devant.
  3. Marcher jusqu'a ce point, puis reprendre le bounce.
  4. Garder la pause actuelle comme repli.
- **Risque** : marcher dans le vide, blocage.
- **Test** : setback force sur autoroute, setback en terrain ouvert.
- **Effort** : M.

## 13. ElytraBounce `recentre`

- **But** : revenir sur la ligne d'autoroute quand le bounce derive.
- **Fichiers** : `modules/ElytraBounce.java`.
- **Etapes** :
  1. Ajouter `recentre` et `recentre-tolerance`, off par defaut.
  2. Calculer la ligne d'autoroute la plus proche a partir du yaw verrouille.
  3. Si l'ecart depasse la tolerance, corriger le yaw en vol.
  4. Ne fonctionner qu'avec `lock-yaw`.
- **Risque** : mauvaise ligne, correction trop forte.
- **Test** : derive volontaire de 5, 20 et 50 blocks.
- **Effort** : M.

## 14. Grim Ghost Jump

- **But** : sauter en l'air sur un bloc que seul l'anticheat voit.
- **Fichiers** : nouveau `modules/GrimGhostJump.java`, `util/GhostFloor.java`, `util/GhostLanding.java`.
- **Etapes** :
  1. Creer le module, off par defaut.
  2. Si saut tenu en chute et bloc plein dans la hotbar, appeler `GhostFloor.plant` sous les pieds.
  3. Relacher le saut au bon tick pour que vanilla saute.
  4. Ajouter `max-fall` et `ghost-debug`.
  5. Arreter le module apres une chute dangereuse.
- **Risque** : timing, faux bloc, detection Grim.
- **Test** : chute en air ouvert, dans le vide, avec `max-fall`.
- **Effort** : M.

## 15. CrystalAura `break-blockers`

- **But** : casser un crystal qui gene un meilleur placement.
- **Fichiers** : `mixin/meteor/CrystalAuraMixin.java`.
- **Etapes** :
  1. Ajouter l'option, on par defaut.
  2. Avant un placement, detecter un crystal sur la position visee.
  3. Verifier les degats et l'anti-suicide.
  4. Casser ce crystal, puis replacer.
- **Risque** : degats inutiles, casser un crystal utile.
- **Test** : crystal sur la position, crystal a cote, bouclier leve.
- **Effort** : M/L.

## 16. CrystalAura : degats avec bouclier

- **But** : un crystal entierement bloque par le bouclier ne compte plus comme degat.
- **Fichiers** : `mixin/meteor/CrystalAuraMixin.java`, `util/VanillaCrystalAttack.java`.
- **Etapes** :
  1. Trouver le calcul de degats actuel.
  2. Detecter un bouclier leve et son angle.
  3. Mettre les degats a zero si le blocage est complet.
  4. Garder les degats partiels si le bouclier ne couvre pas.
- **Risque** : mauvaise orientation, degats sous-estimes.
- **Test** : bouclier face au crystal, de dos, sur le cote.
- **Effort** : M.

## 17. Surround `footprint`

- **But** : entourer tous les blocs touches par la hitbox, pas seulement celui sous les pieds.
- **Fichiers** : `mixin/meteor/SurroundMixin.java`.
- **Etapes** :
  1. Ajouter l'option, on par defaut.
  2. Calculer toutes les positions de bloc qui croisent la hitbox.
  3. Construire la liste des placements autour de ces positions.
  4. Ne plus recentrer le joueur chaque tick.
- **Risque** : trop de placements, blocage, paquets en trop.
- **Test** : joueur sur une arete, sur un coin, au centre d'un bloc.
- **Effort** : M.

## 18. Ping mesure par BepHax

- **But** : remplacer le ping de la tab list par une mesure maison.
- **Fichiers** : nouveau `util/PingTracker.java`, puis `mixin/meteor/AutoTotemMixin.java`, `modules/BepMine.java`, `ControlFly.java`, `ElytraMace.java`, `Miner.java`, `PistonPush.java`, `Replenish.java`.
- **Etapes** :
  1. Mesurer un aller-retour avec le paquet de ping disponible en 1.21.11.
  2. Garder une moyenne et un maximum.
  3. Exposer `latencyMs()`.
  4. Remplacer `info.getLatency()` dans les 7 modules.
  5. Garder la tab list comme repli.
- **Risque** : paquet non accepte, mesure fausse, ping nul.
- **Test** : comparer avec la tab list sur un serveur stable et un serveur laggy.
- **Effort** : M.

## 19. Rotation d'un autre mod conservee

- **But** : ne pas ecraser la rotation d'un autre mod quand BepHax n'a pas la main.
- **Fichiers** : `util/RotationUtils.java`, `managers/PacketManager.java`, mixins de mouvement.
- **Etapes** :
  1. Trouver le point unique qui ecrit yaw/pitch dans les paquets.
  2. Detecter si BepHax a une rotation active.
  3. Sans rotation active, envoyer le yaw/pitch reel du joueur.
  4. Avec rotation active, garder le comportement actuel.
- **Risque** : rotation double, desynchronisation.
- **Test** : autre mod de rotation actif, BepHax inactif ; puis BepHax actif.
- **Effort** : M.

## 20. `ghost-recipe` Fresh

- **But** : choisir comment le bloc du ghost floor est lache.
- **Fichiers** : `util/GhostFloor.java`, `modules/ElytraBounce.java`.
- **Etapes** :
  1. Comprendre le chemin `Orphan` actuel (rafale de `ServerboundUseItemPacket`).
  2. Definir `Fresh` a partir du changelog : nouvelle sequence par cellule.
  3. Ajouter l'enum et le choix dans ElytraBounce.
  4. Comparer les deux modes avec `ghost-debug`.
- **Risque** : comportement exact inconnu sans le jar 0.6.2, detection Grim.
- **Test** : 200 sauts en air ouvert avec chaque mode, logs Grim.
- **Effort** : M/L.

## 21. Traductions

- **But** : couvrir les nouveaux textes dans les 10 langues.
- **Fichiers** : `assets/bephax/i18n/*.json`, `util/Lang.java`.
- **Etapes** :
  1. Lister les nouvelles cles.
  2. Ajouter les cles anglaises.
  3. Faire traduire les 10 fichiers.
  4. Verifier le repli anglais si une cle manque.
- **Risque** : traduction approximative, cle manquante.
- **Test** : changer la langue du jeu et ouvrir l'onglet BepHax.
- **Effort** : M, avec un traducteur.

## 22. Ralentissement de montee et de descente

- **But** : une montee ralentit avant un plafond ; une descente ralentit pres du sol et se pose en douceur.
- **Fichiers** : `modules/TridentFly.java` (`classicTick`, `vyStar`, helpers de raycast et de collision).
- **Etapes** :
  1. Sonder le plafond devant et au-dessus pendant une montee.
  2. Sonder le sol sous la trajectoire pendant une descente.
  3. Reduire la cible verticale quand l'obstacle est proche.
  4. Garder espace et sneak prioritaires sur le ralentissement.
  5. Verifier que le poser en douceur ne bloque pas le hover.
- **Risque** : faux plafond, descente trop lente, conflit avec le hover et le chest swap.
- **Test** : plafond a 5 et 10 blocks, sol a 5 et 10 blocks, build limit, Nether.
- **Effort** : M.

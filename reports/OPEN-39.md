# OPEN-39 — Passe de refactor : seam `BepCompat`, dédoublonnage, nettoyage décompilateur

## Verdict

Passe de refactor **sans changement de fonctionnalité** sur `main` (`0684ec4`, après #31, #32 et #33). Les six cibles compilent, `buildAll` produit les six jars remappés, les trois scripts de vérification sortent propres, le catalogue des modules est intact et les **six clients de développement** (`runClient`) se lancent jusqu'à l'écran-titre (`BEPHAX LOADED.`, `Sound engine started`, atlas créés) sans exception côté OpenBep.

Mesures de la passe :

| trace | avant | après |
|---|---:|---:|
| copies de cibles (`override-audit.mjs`) | 362 | **272** (270 overrides + 2 copies de pur renommage) |
| copies identiques / doublons internes à un arbre | 0 / 0 | 0 / 0 |
| groupes de méthodes dupliquées ≥ 8 lignes (yarn + shared) | 17 | **0** |
| mêmes groupes (mojang + shared) | — | **0** |
| occurrences `varNNN` | 2079 (395 fichiers) | **0** |
| occurrences `labelNNN` | 51 (19 fichiers) | **0** |
| `new Object[]{...}` / `new Object[0]` | 4698 | **1** (légitime, `ChatUtilsMixin`) |

Deux exceptions de démarrage préexistantes, visibles dans le journal du client dès que Baritone écrit dans le chat avant l'init de Meteor, ont été corrigées dans `ChatHudMixin` (§5). Le README est reconnecté aux vrais nombres de mixins (il annonçait 163 entrées / 105 client mixins sur 1.21.x au lieu de 165 / 107, et 148 sur 26.x au lieu de 148 sur 26.2 et 149 sur 26.3).

**Réserve explicite** : aucune partie n'a été lancée (pas de monde, pas de serveur). Les fonctionnalités en jeu ne sont pas testées une par une ; la préservation du comportement repose sur la nature mécanique des changements (mêmes signatures, mêmes textes, mêmes clés i18n, mêmes paquets) et sur les vérifications statiques et de démarrage du §6.

## 1. Seam de compatibilité (`BepCompat`)

Les appels spécifiques à une piste de mappings passent par le seam existant, étendu :

- **yarn** : 27 méthodes ajoutées à `bep.hax.util.BepCompat`, avec les shadows `v1_21_4`, `v1_21_5` et `v1_21_8` mis à jour.
- **mojang** : 26 méthodes ajoutées à `bep.hax.util.BepCompat`, avec le shadow `v26_3` mis à jour (réécrit au passage).
- Les sites d'appel du tronc sont réécrits pour appeler le seam (36 fichiers yarn + `EquipmentInventorySwap` partagé, 27 fichiers mojang).

Effet : **90 copies de cibles supprimées** (`v1_21_4` −36, `v1_21_5` −15, `v1_21_8` −12, `v26_3` −27), dont la quasi-totalité étaient des overrides de méthodes qui ne différaient que par des noms de mappings.

| cible | copies avant | copies après |
|---|---:|---:|
| `v1_21_11` | 2 | 2 |
| `v1_21_8` | 69 | 57 |
| `v1_21_5` | 93 | 78 |
| `v1_21_4` | 149 | 113 |
| `v26_2` | 1 | 1 |
| `v26_3` | 48 | 21 |
| **total** | **362** | **272** |

Les 272 copies restantes sont 270 overrides réels (différences de comportement ou de mapping non couvertes par le seam) et 2 copies de pur renommage. Aucune copie identique, aucun doublon de méthode à l'intérieur d'un même arbre.

## 2. Dédoublonnage

Détecteur de clones (méthodes de ≥ 8 lignes, commentaires et littéraux neutralisés) : **17 → 0** groupes dupliqués sur yarn + shared ; **0** également sur mojang + shared.

Nouveaux utilitaires (16 fichiers neufs) et 2 déplacements :

| fichier | piste | rôle |
|---|---|---|
| `util/BaritoneFlight.java` | shared | helpers de vol Baritone partagés |
| `gui/theme/ModuleTally.java` | shared | compteur « actif/total » des en-têtes (`WCompactHeader`, `WRailCategory`), recalcul seulement quand le compte change |
| `util/commands/ApiTimeFormat.java` | shared | `formatPlaytime` / `formatTime` des commandes 2b2t |
| `commands/History2b2tCommand.java` | mojang | commande `history` extraite en classe dédiée (neuve) |
| `commands/Kills2b2t.java`, `commands/Deaths2b2t.java` | shared | commandes identiques sur les deux pistes (déplacées depuis yarn en R100, copies mojang supprimées) |
| `util/WheelDraw.java` | yarn + mojang | dessin de la roue (`EmoteWheel`, `WheelPicker`) |
| `util/ScreenHandlerGuard.java` | yarn + mojang | garde d'écran de conteneur (`ContainerInventoryScreenMixin`, `PeekScreenMixin`) |
| `util/PeekClose.java` | yarn + mojang | fermeture du peek (`PeekScreenMixin` et copies cibles) |
| `util/WorldProbe.java` | yarn + mojang | `standable`, `rainFallsHere`, `nearHardEntity` + `hazard` |
| `util/AimLook.java` | yarn + mojang | `turnTowardsReal`, `nearestFace`, `lookingAt` |
| `util/WorldSlots.java` | yarn + mojang | `managedSlot` |

Autres regroupements : `PlacementUtils.clickTriggersAction` (public static, remplace les copies `standable`/`clickTriggersAction`), `baritoneFlying` via `BaritoneFlight`, `ItemSearchBar`/`LoreLocator` et `EmoteWheel`/`WheelPicker` autour des helpers GUI, `WCompactHeader`/`WRailCategory` autour de `ModuleTally`. Chaque helper n'a été créé que pour des corps réellement identiques entre appelants. `WorldSlots.managedSlot` prend maintenant un `Module` comme propriétaire (les seuls appelants sont `AutoRegear` et `Miner`) au lieu d'un `Object`.

## 3. Commandes et `ApiHandler`

- **`ApiHandler` réécrit** (mêmes constantes, mêmes textes, mêmes délais) : `fetchResponse` s'appuie maintenant sur quatre méthodes courtes — `waitForRateLimit`, `fetchWithRetry`, `handleResponse` (switch sur le statut : 200, 204 `"204 Undocumented"`, 429 sans retry, autre), `readBody` (cap 1 MiB, fermeture du flux à 30 s). Sémantique conservée : verrou + délai minimal de 1 s entre requêtes, cache Caffeine 30 s (sauf 204), 3 tentatives avec pause de 2 s, timeout de requête 30 s, messages d'erreur et toasts identiques. Les branches mortes (`if (req == null)`, `if (res == null)`, cast `varNNN`) disparaissent.
- **`ApiTimeFormat`** factorise le formatage de durée de jeu et d'horodatage ISO utilisé par les commandes 2b2t (mêmes sorties `0m`, `3d 4h`, `4h`, `12m`, `??:??`).
- **Commandes 2b2t** : `Kills2b2t`/`Deaths2b2t` vivent en shared ; côté mojang, `History2b2tCommand` est extrait et `Kills2b2t`/`Deaths2b2t` deviennent de simples sous-classes ; plus aucun `varNNN` dans les arbres de commandes.

## 4. Gotos étiquetés et nettoyage décompilateur

### 4.1 `labelNNN` : 51 → 0

Les 51 occurrences (19 fichiers : `AutoBreed`, `Phase`, `ChestSwapReconciler`, `AirPlaceExecutor`, `ProxTransport`, tronc + copies de cibles) sont réécrites sans `goto` : try-with-resources, boucles et drapeaux explicites. Plus aucun `labelNNN` dans le dépôt.

### 4.2 `varNNN` : 2079 → 0

**1635 variables** renommées dans 127 unités et toutes leurs copies cibles (yarn 626, mojang 624, shared 50, `v1_21_4` 141, `v1_21_5` 99, `v1_21_8` 64, `v26_3` 31), par groupes « unité + copies » pour que le tronc et ses overrides gardent les mêmes noms. Aucun nom ajouté ne masque un champ de la classe (contrôle automatique sur les paramètres de `catch` et les déclarations ajoutées : 0).

### 4.3 Tableaux varargs du décompilateur : 4698 → 1

Le décompilateur transformait chaque appel varargs en `new Object[]{...}` ou `new Object[0]`. **4697 tableaux** ont disparu sur **313 fichiers** : 4502 dans 285 fichiers conservés (264 réécrits par le script, + un second passage de 25 appels, et 21 fichiers dont les tableaux sont partis avec le dédoublonnage amont), et 195 partis avec 28 copies de cibles supprimées (§1). La réécriture passe par un script avec tokenizer (chaînes, commentaires, accolades imbriquées) et liste blanche d'appelants :

- `this.info` / `this.warning` / `this.error` (`Module(String, Object...)`), `debugInfo` (`AreaLoaderMode`, même délégation), `ChatUtils.*`, `Text.translatable` / `Component.translatable`, `original.call(Object...)` (MixinExtras, méthode varargs unique) ;
- récepteurs `.info` / `.warning` / `.error` non-loggers (modules Meteor, `owner`, `waypointFollower`, `efly`, etc.) ;
- `LOG.*` (SLF4J) uniquement quand le tableau porte ≥ 3 arguments : l'overload varargs est alors celui d'origine (les appels à 1–2 arguments sont laissés intacts, ainsi que le `new Object[]{...}` légitime de `ChatUtilsMixin` qui retourne un `Object[]`).

Les tableaux à un seul élément ont été contrôlés (aucun n'a un type tableau qui serait « splaté » par le passage en varargs), et chaque étape a été suivie d'une compilation des six cibles. Les 80 tableaux multi-lignes ont été remis à l'indentation des arguments (463 lignes réindentées, lignes blanches résiduelles supprimées) : `git diff --check 0684ec4 HEAD` est vide. Il reste exactement **1** occurrence, dans `ChatUtilsMixin.bephax$toggledState`, où le tableau est la valeur de retour — pas un argument.

## 5. Correction trouvée au lancement du jeu

Au premier lancement de `v1_21_11`, le journal montre deux exceptions successives dans le chemin `ChatHud.addMessage` quand Baritone écrit « settings file not found, resetting » pendant le constructeur de `MinecraftClient`, **avant** l'init de Meteor :

1. `NullPointerException` : `LiveMessage.INSTANCE.isActive()` dans le handler `HEAD` de `ChatHudMixin` alors que `INSTANCE` est encore `null` (les modules ne sont pas construits).
2. Une fois ce premier point gardé, `NoLambdaFactoryException: No registered lambda listener for 'bep.hax.util.ChatFontRenderer'` : le handler `TAIL` appelle `ChatFontRenderer.get()`, dont le constructeur s'abonne à `MeteorClient.EVENT_BUS` avant que la fabrique de lambdas d'Orbit ne soit enregistrée.

Correction dans les **5 copies** de `ChatHudMixin` (yarn, mojang, `v1_21_4`, `v1_21_5`, `v1_21_8`) : garde `LiveMessage.INSTANCE != null && ...`, et `try { ChatFontRenderer.get().onMessageReceived(); } catch (RuntimeException ignored)` avec commentaire. Après init, le comportement est inchangé (l'abonnement et l'animation se font comme avant) ; avant init, le message de Baritone s'affiche sans trace d'exception OpenBep.

## 6. Vérifications

### 6.1 Compilation et jars

| commande | résultat |
|---|---|
| `:v1_21_11:compileJava :v1_21_4:compileJava :v1_21_5:compileJava :v1_21_8:compileJava :v26_2:compileJava :v26_3:compileJava` | ✅ `BUILD SUCCESSFUL` (15 s après la correction §5) |
| `buildAll` (six cibles, compilations + remapJar) sur la tête finale | ✅ `BUILD SUCCESSFUL` (47 s) |
| jars produits | `OpenBep-1.21.11-1.6.1.jar` 14,5 Mo ; `1.21.4` 14,5 Mo ; `1.21.5` 14,5 Mo ; `1.21.8` 14,5 Mo ; `26.2` 15,4 Mo ; `26.3` 15,4 Mo |
| `git diff --check 0684ec4 HEAD` | vide (0 ligne) |

### 6.2 Scripts du dépôt

- `node scripts/override-audit.mjs` : 272 copies au total (270 overrides, 2 renommages, 0 identique), 0 doublon interne ; le détail par cible est au §1.
- `python3 scripts/audit-mixins.py` : 0 référence non résolue sur les six cibles (141 / 136 / 133 / 133 / 131 / 130 références de membres vérifiées contre les jars réels).
- `python3 scripts/check-i18n.py` : sortie 0 ; les 10 catalogues par arbre restent cohérents, aucune chaîne de clé touchée.
- Détecteur de clones (§2) : 17 → 0 (yarn + shared), 0 (mojang + shared).

### 6.3 Catalogue des modules et README

- **yarn** : 77 modules enregistrés dans `Bep.java` — 54 Bephax, 23 BepHunt, 77 identifiants uniques ; les 77 classes existent et sont compilées.
- **mojang** : 73 modules enregistrés — 50 Bephax, 23 BepHunt, 73 identifiants uniques ; les 73 classes existent et sont compilées.
- **par cible** : `v1_21_11` 77 (0 source surchargée), `v1_21_4` 76 (30), `v1_21_5` 76 (17), `v1_21_8` 76 (8), `v26_2` 73 (0), `v26_3` 73 (9) ; `SpearLunge` n'est enregistré que si `SpearCompat.available()` (faux sur 1.21.4/1.21.5/1.21.8, d'où 76). Toutes les classes actives sont présentes dans `build/classes`.
- 23 commandes enregistrées (`Commands.add(new ...)`) et 10 HUD (`Hud.get().register(...)`) côté tronc ; les tableaux du README listent bien les 77 modules, 23 commandes et 10 HUD.
- Entrées de mixins effectives par cible (config de la cible sinon celle de la piste) : **165** (1.21.11), **153** (1.21.4), **153** (1.21.5), **158** (1.21.8), **148** (26.2), **149** (26.3). Le README annonçait 163 / 105 client mixins sur 1.21.x et 148 sur 26.x : corrigé (intro + section Mixins).

### 6.4 Lancement des clients de développement

`./gradlew :<cible>:runClient` sur le JDK 25, sortie dans un journal temporaire, arrêt une fois l'écran-titre atteint (`BEPHAX LOADED.` + `Sound engine started` + atlas de textures) :

| cible | résultat |
|---|---|
| `v1_21_11` | ✅ écran-titre, aucune exception OpenBep (après la correction §5 ; le premier essai avait montré les deux exceptions) |
| `v1_21_4` | ✅ écran-titre, aucune exception OpenBep |
| `v1_21_5` | ✅ écran-titre, aucune exception OpenBep |
| `v1_21_8` | ✅ écran-titre, aucune exception OpenBep |
| `v26_2` | ✅ écran-titre, aucune exception OpenBep |
| `v26_3` | ✅ écran-titre, aucune exception OpenBep |

Avertissements non liés à OpenBep, présents sur toutes les cibles : contrôle de version en ligne de Xaero (`Online mod data expired!`), auth Realms en dev (`Failed to parse into SignedJWT: FabricMC`), classes optionnelles absentes (ViaVersion, Xaero) signalées par FabricLoader/Mixin.

### 6.5 Ce qui n'est pas vérifié

- **Aucune partie en jeu** : pas de connexion à un monde ou à un serveur, donc aucune vérification en conditions réelles des 77 modules, des commandes, des HUD ou des mixins comportementaux.
- Les fonctionnalités sont conservées par construction (déplacements de code identiques, délégations vers des helpers de même corps, mêmes littéraux et clés i18n) et par les contrôles ci-dessus ; elles ne sont pas re-testées fonctionnellement.

## 7. GrimAC

Le clone de référence GrimAC est maintenant installé de façon permanente dans `C:/Users/max/GrimAC` (commit `e3201a0`), identique au clone temporaire utilisé pour les vérifications Grim des modules de lancement.

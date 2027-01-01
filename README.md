# Kataphygiotaku — application Android de randonnée

Application de randonnée basée sur l'API officielle de **refuges.info** (données CC BY-SA),
complétée par OpenStreetMap, Open-Meteo, IGN et swisstopo.

## Installer
**Avec mises à jour automatiques (recommandé)** : installer [Obtainium](https://github.com/ImranR98/Obtainium/releases),
puis « Ajouter une app » avec l'adresse de ce dépôt GitHub. Obtainium prévient à chaque nouvelle version.

**Manuellement** : télécharger le fichier `.apk` de la dernière version dans
[Releases](../../releases/latest), l'ouvrir sur le téléphone et autoriser « installer des applications inconnues ».
L'application vérifie aussi elle-même une fois par jour si une nouvelle version est publiée.

Android 8.0 minimum.

## Fonctionnalités
- **Carte** : refuges gardés, cabanes non gardées, gîtes, abris, points d'eau, passages délicats, bâtiments ;
  fonds OpenTopoMap, IGN Plan, IGN Photos, SwissTopo, OSM ; surcouche pentes > 30° (IGN) ;
  contours des massifs ; points d'eau OpenStreetMap partout dans le monde (fontaines, robinets, sources,
  recharges de gourde dans les commerces, toilettes avec eau potable, cimetières, eau non potable signalée) ; recherche de refuges et de lieux ;
  appui long = coordonnées et distance d'un point.
- **À proximité** : points triés par distance depuis le GPS (2 à 20 km), flèche de direction (boussole),
  dénivelé à faire, filtre « eau à proximité ».
- **Fiche** : état, places, équipements (eau, poêle, couvertures, bois…), remarques, accès,
  commentaires et photos, coordonnées WGS84/DMS/UTM, météo à 5 jours à l'altitude du point
  (isotherme 0 °C, rafales, neige), lever/coucher du soleil, navigation, partage, export GPX.
- **Traces GPX** : import (bouton ou « ouvrir avec » depuis un fichier), affichage sur la carte, distance, D+/D-,
  profil altimétrique, temps de marche estimé, « suis-je sur la trace ? », refuges et points d'eau le long
  du parcours (avec le km). **Suppression** d'une trace avec la corbeille (le fichier d'origine n'est pas touché).
- **Guidage** : suivi d'une trace dans le service de premier plan (rattachement au segment le plus proche en privilégiant
  la suite du parcours, pour les allers-retours), sortie de trace confirmée sur deux positions avec hystérésis, vibration
  et notification prioritaire, flèche de retour, prochaine étape, reste à parcourir / monter / descendre, arrivée ;
  reprise après arrêt du service. Profil d'altitude en direct (position, partie parcourue, étapes).
- **Fusion et inversion de traces** : tronçons raccordés dans l'ordre choisi, sens ajusté automatiquement.
- **Sentiers balisés** : couche Waymarked Trails (tous les balisages OSM) activée par le bouton « Sentiers » des filtres ;
  toucher un chemin liste les relations qui y passent (Overpass `around`, rayon ≈ 20 px) pour les ajouter aux traces, recherche d'itinéraires par nom ou numéro
  (relations `route=hiking|foot` et `superroute` via Overpass, synonymes européens de « Compostelle »), sentiers passant
  par un point (appui long), import du tracé assemblé (chemins raccordés, étapes des superroutes en waypoints) avec
  altitudes Open-Meteo, et découpage en étapes aux localités traversées.
- **Création de parcours** : points posés sur la carte (déplaçables), aller simple / boucle / aller-retour, tracé par
  BRouter (profil randonnée, altitudes comprises), repli OSRM piéton puis ligne droite.
- **Étapes du parcours** : stations tirées des waypoints du GPX (à moins de 500 m du tracé), des points de trace nommés
  ou des changements de tronçon ; par tronçon : distance, D+, D-, kilomètre-effort (km + D+/100) et temps DIN 33466.
- **Préparation hors ligne d'un itinéraire** : le long d'une trace GPX (bande de 1, 2 ou 5 km), téléchargement des tuiles
  OpenStreetMap de 0,1° (copie durable dans `filesDir/osm_hors_ligne`, indépendante du cache HTTP), des refuges.info par
  tronçons de 25 km, et du fond IGN/SwissTopo (zooms 10 à 15) le long du tracé. Couverture : toute l'Europe (Overpass est mondial).
- **Enregistrement de trace** : service de premier plan (continue écran éteint, notification avec pause), distance, durée,
  D+/D-, sauvegarde au fil de l'eau (reprise si l'application est tuée), export GPX horodaté.
- **Retour au départ** : point de départ mémorisé (début d'enregistrement, « ici », ou appui long sur la carte),
  flèche boussole, distance à vol d'oiseau et par le chemin suivi, navigation.
- **Services OpenStreetMap** : campings, aires de bivouac, ravitaillement (boulangeries, épiceries, supermarchés… avec
  « ouvert maintenant » d'après `opening_hours`), défibrillateurs (DEA le plus proche dans Sécurité), toilettes publiques, gares.
  Les services sont masqués par défaut sur la carte (filtres Ravito, DEA, WC, Gares).
- **Favoris & hors ligne** : favoris consultables sans réseau, téléchargement des points d'une zone
  ou d'un massif entier, téléchargement de la carte d'une zone (IGN/SwissTopo), export GPX.
- **Sécurité** : appel 112, position à dicter/envoyer par SMS, coucher du soleil, batterie,
  numéros utiles, bulletins avalanche, signaux de détresse.

- **Widget d'accueil** (4×2, redimensionnable) : abri et point d'eau les plus proches avec distance et direction,
  heure du coucher du soleil, bouton d'actualisation ; un appui ouvre la fiche du point. Mise à jour toutes les 30 min.

## Design
Palette SiteV26, domaine « Création, loisirs et voyages » (chartreuse), accent rando **#3F5813** (clair) / **#92CD2D** (sombre),
teinte #E9EFD8, fonds #F3F4EF / #070809. Police Inter, icônes Lucide (ISC), rayons 6/8 px. Thème clair et sombre.
Aperçus d'écrans (Paparazzi, sans émulateur) : `./gradlew recordPaparazziGithubDebug` → `app/src/test/snapshots/images/`.

## Publier une nouvelle version
1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts` (ex. `3` / `"1.2"`).
2. Ajouter les notes de version dans `fastlane/metadata/android/fr-FR/changelogs/<versionCode>.txt`.
3. `git commit -am "Version 1.2" && git push` : GitHub Actions voit une version non publiée, compile, signe et crée la Release `v1.2` avec l'APK (et l'AAB Play Store en artefact).

Secrets du dépôt nécessaires (Settings → Secrets and variables → Actions) :
`KEYSTORE_BASE64` (le fichier `.jks` encodé en base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Sans ces secrets, le workflow ne fait rien : publier alors à la main depuis un poste qui a `keystore.properties` :
`./gradlew assembleGithubRelease && gh release create v1.2 app/build/outputs/apk/github/release/app-github-release.apk#Kataphygiotaku-1.2.apk`.
La clé de signature n'est jamais versionnée : la perdre empêche toute mise à jour des installations existantes.

## Compiler
JDK 17+ et Android SDK 35. Deux variantes :
- **github** : `./gradlew assembleGithubRelease` → APK, vérifie les nouvelles versions publiées sur GitHub ;
- **play** : `./gradlew bundlePlayRelease` → AAB pour le Play Store (pas d'auto-mise à jour, règle Google Play).

Signature avec `keystore.properties` s'il existe, sinon clé de debug. Tests : `./gradlew testGithubDebugUnitTest`.
Captures Play Store (1080×1920 réduites) : `./gradlew testGithubDebugUnitTest -Pstore`. Publication Play : voir [PLAY_STORE.md](PLAY_STORE.md).

## Sources de données
- https://www.refuges.info/api (bbox, point, commentaires, polygones, massif)
- Overpass API (OpenStreetMap), Nominatim (recherche de lieux)
- Open-Meteo (météo), Géoplateforme IGN, swisstopo, OpenTopoMap

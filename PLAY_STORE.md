# Publier Kataphygiotaku sur le Play Store — pas à pas

Tout le contenu de la fiche est prêt dans `fastlane/metadata/android/fr-FR/` (textes, icône, bannière, captures).
Le fichier à téléverser est **`Kataphygiotaku-play.aab`** (variante Play, sans vérification de mise à jour GitHub,
conformément aux règles de Google Play).

## 1. Créer l'application
Play Console → **Créer une application**
- Nom : `Kataphygiotaku` · Langue par défaut : **Français (France) – fr-FR**
- Application · **Gratuite**
- Cocher les déclarations (règles du programme, lois d'exportation des États-Unis).

## 2. Signature (une seule fois)
Au premier téléversement, accepter **« Signature d'application Play »** (Google gère la clé finale).
Ta clé `kataphygiotaku.jks` devient la **clé d'importation** : garde-la, elle sert à envoyer chaque mise à jour.

## 3. Fiche Play Store principale (Croissance → Présence sur le Play Store)
| Champ | Contenu |
|---|---|
| Nom | `title.txt` |
| Description courte (80 car.) | `short_description.txt` |
| Description complète | `full_description.txt` |
| Icône 512×512 | `images/icon.png` |
| Image de présentation 1024×500 | `images/featureGraphic.png` |
| Captures téléphone (2 à 8) | `images/phoneScreenshots/*.png` |

Conseil : ajoute 1 ou 2 **vraies captures de ton téléphone** montrant la carte avec des points (bouton marche + volume bas),
c'est l'écran le plus parlant et il ne peut pas être généré automatiquement.

## 4. Contenu de l'application (Règles → Contenu de l'application)
**Règles de confidentialité** — URL :
`https://github.com/bocal-pol/kataphygiotaku/blob/main/CONFIDENTIALITE.md` (dépôt public requis)

**Accès aux applications** — « Toutes les fonctionnalités sont disponibles sans restrictions » (pas de compte).

**Annonces** — « Non, mon application ne contient pas d'annonces ».

**Classification du contenu** — Catégorie « Toutes les autres applications » (Utilitaire / Référence) :
violence, sexe, langage, drogues, jeux d'argent → **Non** partout. Interaction entre utilisateurs : **Non**
(les commentaires refuges.info sont seulement affichés, on ne peut pas en écrire depuis l'app). Partage de la position
avec d'autres utilisateurs : **Non**. Achats numériques : **Non**. → Classification attendue : PEGI 3 / Tout public.

**Public cible** — 18 ans et plus (ou 13+). Pas destinée aux enfants.

**Sécurité des données**
- L'application collecte-t-elle ou partage-t-elle des données ? → **Oui**
- Toutes les données sont-elles chiffrées en transit ? → **Oui** (HTTPS)
- Possibilité de demander la suppression ? → pas de compte : « Les utilisateurs peuvent supprimer leurs données en désinstallant l'application » / aucune donnée conservée par le développeur.
- Types de données :
  - **Position → Position approximative** : *Collectée* oui · *Partagée* oui (envoyée à des services tiers — refuges.info, OpenStreetMap, Open-Meteo — pour afficher les points autour de l'utilisateur) · Traitement éphémère : non · **Facultative** (l'utilisateur peut refuser la localisation) · Finalité : **Fonctionnalité de l'application**.
  - Position précise : **non** (elle reste sur le téléphone ; seule une zone est transmise).
  - Rien d'autre (pas d'e-mail, d'identifiants, d'historique, de diagnostics, d'analyses).

**Application d'actualités / gouvernementale / santé / finance** → Non.

**Autorisations de service de premier plan** (depuis la version 1.2) — type **Localisation** :
- Fonctionnalité : « Enregistrement d'une trace et guidage sur une trace, lancés par l'utilisateur ; la position est suivie écran éteint pour mesurer distance et dénivelé et pour alerter (vibration) quand le randonneur quitte le chemin, avec une notification permanente et un bouton d'arrêt. »
- Google demande une **courte vidéo** (lien YouTube non répertorié) : filmer l'écran → onglet Traces → « Démarrer l'enregistrement » → la notification apparaît → écran éteint → rallumer → « Terminer ».
- La position en arrière-plan (`ACCESS_BACKGROUND_LOCATION`) n'est **pas** demandée.

**Sécurité des données (mise à jour 1.2)** — ajouter **Position précise** : *Collectée* **non** (reste sur l'appareil, traces enregistrées localement). Si Google insiste parce qu'elle est lue écran éteint, la déclarer : collectée, **non partagée**, facultative, finalité « Fonctionnalité de l'application ».

## 5. Test fermé (obligatoire pour un compte personnel)
Tester → **Tests fermés** → Créer un canal (ex. « Testeurs »)
1. Téléverser `Kataphygiotaku-play.aab`, nom de version `1.1`, notes : `changelogs/2.txt`.
2. Testeurs : créer une **liste d'adresses e-mail** (comptes Google) ou un **groupe Google**.
3. Pays : Belgique, France, Suisse… (ou tous).
4. Envoyer en examen. Une fois validé, partager le **lien d'inscription** aux testeurs : ils acceptent puis installent depuis le Play Store.
5. Garder **au moins 12 testeurs inscrits pendant 14 jours consécutifs**, puis demander l'**accès à la production**
   (questionnaire sur le test : comment tu as recruté, retours reçus, changements faits).

## 6. Mises à jour
1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. `./gradlew bundlePlayRelease` (ou pousser un tag `v…` : le workflow GitHub produit l'AAB en artefact `play-store-aab`).
3. Play Console → canal → Créer une version → téléverser l'AAB.

## À ne pas oublier
- L'identifiant `io.github.bocalpol.kataphygiotaku` est **définitif** une fois publié.
- Les versions Play et GitHub sont signées différemment une fois la signature Play activée : on ne peut pas passer de l'une à l'autre sans désinstaller.
- Tant que l'application est gratuite et sans achat, ton adresse postale n'est pas affichée.

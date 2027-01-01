# Politique de confidentialité — Kataphygiotaku

*Dernière mise à jour : 1er janvier 2027*

Kataphygiotaku est une application de randonnée gratuite, sans publicité, sans compte utilisateur et sans outil de mesure d'audience. Son éditeur ne collecte, ne reçoit et ne conserve **aucune donnée personnelle** sur ses propres serveurs : il n'en possède pas.

## Données utilisées sur votre téléphone

| Donnée | Pourquoi | Où elle reste |
|---|---|---|
| Position GPS (précise) | Afficher les refuges et points d'eau autour de vous, la distance et la direction, le widget | Sur le téléphone uniquement |
| Favoris, traces GPX importées, zones téléchargées hors ligne | Fonctionnement hors ligne | Sur le téléphone uniquement |
| Dernière position connue | Mise à jour du widget d'écran d'accueil | Sur le téléphone uniquement |
| Traces enregistrées (positions horodatées) | Enregistrement de votre randonnée, export GPX | Sur le téléphone uniquement, jusqu'à ce que vous les supprimiez ou les partagiez vous-même |
| Point de départ mémorisé | Fonction « Retour au départ » | Sur le téléphone uniquement |

L'autorisation de localisation est facultative : sans elle, la carte et la recherche restent utilisables.
La position n'est utilisée écran éteint que pendant un **enregistrement de trace ou un guidage que vous avez lancé** : une notification permanente l'indique et permet de le mettre en pause ; il s'arrête quand vous le terminez. Les positions enregistrées ne quittent pas le téléphone.

Désinstaller l'application supprime toutes ces données.

## Données envoyées à des services tiers

Pour afficher les informations, l'application interroge directement des services publics, en HTTPS. Ces requêtes contiennent une **zone géographique** (proche de votre position quand vous cherchez autour de vous) mais aucun identifiant personnel :

| Service | Ce qui est envoyé | Pour |
|---|---|---|
| refuges.info | Zone affichée, identifiant d'un refuge | Refuges, cabanes, points d'eau, commentaires |
| OpenStreetMap (serveurs Overpass) | Zone affichée, texte recherché, tracé d'un itinéraire | Fontaines, sources, cimetières, campings, commerces, défibrillateurs, toilettes, gares, itinéraires balisés et localités traversées |
| Waymarked Trails (tile.waymarkedtrails.org) | Zone affichée | Couche des sentiers balisés |
| BRouter (brouter.de), en secours OSRM (routing.openstreetmap.de) | Points posés lors de la création d'un parcours | Tracé par les sentiers |
| Open-Meteo (altitudes) | Points d'une trace sans altitude | Altitudes |
| Open-Meteo | Coordonnées du refuge consulté | Météo |
| Nominatim (OpenStreetMap) | Texte de la recherche de lieu | Recherche |
| Serveurs de cartes (IGN, swisstopo, OpenTopoMap, OpenStreetMap) | Coordonnées des tuiles de carte affichées | Fond de carte |
| GitHub (version distribuée via GitHub uniquement) | Requête « dernière version » sans donnée personnelle | Signaler les mises à jour |

Comme pour toute connexion Internet, ces services voient l'adresse IP de votre téléphone. Leur traitement relève de leurs propres politiques de confidentialité.

## Partage

Aucune donnée n'est vendue, louée ni partagée à des fins publicitaires ou commerciales.

## Enfants

L'application ne s'adresse pas spécifiquement aux enfants et ne collecte aucune donnée les concernant.

## Contact

Pour toute question : bocalspam@gmail.com, ou ouvrez un ticket sur le dépôt GitHub du projet.

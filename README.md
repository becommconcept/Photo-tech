# Photo-tech

Application Android de tri de photos : doublons, photos similaires, captures d'écran,
images de messageries, tri rapide par balayage, chronologie par année et mois, corbeille,
rappels de rangement, photos ratées, albums souvenirs, 20 filtres, compression, sauvegarde ZIP
et coffre privé chiffré. Toute l'analyse se fait sur le téléphone.

## Installer l'application

Chaque push construit une APK dans GitHub Actions (onglet **Actions** › dernier build › **Artifacts**).
Sur la branche `main`, l'APK est aussi publiée dans les **Releases** du dépôt.

Toutes les APK sont signées avec la même clé (`androidApp/keystore/phototech-debug.jks`) :
une nouvelle version s'installe par-dessus l'ancienne sans perdre les réglages.
Cette clé est publique ; il faudra une vraie clé secrète avant une publication sur le Play Store.

## Organisation du code

| Dossier | Contenu |
| --- | --- |
| `shared/src/commonMain` | Écrans (Compose Multiplatform), logique de tri, détection des doublons. Réutilisable pour Windows, iPhone et Mac. |
| `androidApp` | Partie propre à Android : lecture de la galerie (MediaStore), corbeille système, permissions, rappels (WorkManager). |

## Vidéos

Les vidéos suivent les mêmes règles que les photos : tri, tags, albums, doublons, recherche, carte, souvenirs, coffre.
L'analyse porte sur trois images par vidéo. Les filtres (`FilterEffect`) reprennent en OpenGL les calculs de `FilterEngine` :
modifier l'un oblige à modifier l'autre. Au partage, `Mp4Location` efface la position GPS sans réencoder.

## Informations

Le bouton « Informations » d'une photo ou d'une vidéo ouverte lit ses métadonnées à la demande (`DetailsReader`) : heure, lieu,
appareil, réglages, codec. Une information absente du fichier n'est pas affichée.

## Coffre privé

Les photos et les vidéos du coffre sont chiffrées (AES-256-GCM) dans les fichiers internes de l'application. La clé est protégée
par le code de l'utilisateur et par le Keystore du téléphone : sans le code (ou l'empreinte), rien n'est récupérable,
et désinstaller l'application efface le coffre. Une vidéo du coffre est déchiffrée par blocs en mémoire pendant la lecture, jamais sur le disque.

## Construire en local

JDK 21 et SDK Android requis :

```
./gradlew :androidApp:testDebugUnitTest
./gradlew :androidApp:assembleRelease
```

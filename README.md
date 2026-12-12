# S3ARCH

Cherchez un film, une série ou un album, envoyez-le sur votre Freebox en un appui, regardez-le.

[![Release](https://img.shields.io/github/v/release/lucas76-max/S3ARCH?label=release&color=4f46e5)](https://github.com/lucas76-max/S3ARCH/releases/latest)
[![Android 8+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)](#installation)

S3ARCH est une application Android qui interroge plusieurs sources en même temps, envoie le torrent
choisi à votre Freebox (ou le télécharge sur le téléphone) et vous laisse suivre l'avancement puis lire
le fichier, sans quitter l'appli.

**L'application ne fournit aucun tracker.** Elle ne contient ni adresse, ni nom, ni clé d'un tracker
illégal. C'est vous qui ajoutez vos propres sources. Seul Archive.org, une archive publique de médias
légaux, est proposé.

<!-- Ajoutez ici 2 ou 3 captures d'écran : recherche, transferts, lecteur -->

## Ce que vous pouvez faire

**Chercher partout d'un coup.** Une seule recherche interroge toutes les sources que vous avez ajoutées en quelques secondes. Vous pouvez ajouter n'importe quel tracker compatible Torznab.
Les résultats se trient par taille, seeders, date ou nom, et se filtrent par type de contenu. Les
torrents sans seeder sont masqués par défaut. Vous pouvez ajouter une clé d'API TMDB afin d'afficher les images des films.

**Télécharger en un appui.** Le fichier `.torrent` part directement sur votre Freebox, dans
`/Disque dur/Téléchargements/S3ARCH`. Si vous préférez, il peut être téléchargé sur le téléphone
(réglable dans les paramètres). Si l'envoi du fichier échoue, l'appli se rabat sur le lien magnet.

**Suivre vos transferts.** Débit, temps restant et progression s'affichent en direct. Vous pouvez
annuler un transfert ou le supprimer du disque depuis l'appli.

**Regarder tout de suite.** Lecteur intégré ou VLC, au choix. La lecture passe par un petit proxy
local qui se connecte à la Freebox à votre place.

**Rester connecté hors de chez vous.** L'appli crée un VPN WireGuard sur la box et bascule
toute seule entre le réseau local et le VPN selon l'endroit où vous êtes. Vous pouvez continuer à accéder à votre bibliothèque depuis n'importe où.

**Se mettre à jour facilement.** Quand une nouvelle version sort, un bandeau apparaît avec le
changelog. Un appui suffit pour télécharger et installer l'APK depuis GitHub.

## Installation

1. Téléchargez le dernier `S3ARCH-<version>.apk` depuis la [page des releases](https://github.com/lucas76-max/S3ARCH/releases/latest).
2. Autorisez l'installation d'applications depuis cette source quand Android vous le demande.
3. Ouvrez le fichier et installez-le.

Android 8.0 ou plus récent est nécessaire.

## Premier lancement

Au premier démarrage, l'appli vous guide : vous ajoutez les sources que vous voulez utiliser, puis vous
appairez votre Freebox en suivant les étapes à l'écran. Tout reste modifiable ensuite dans les
paramètres.

## Ajouter vos propres trackers

S3ARCH ne fournit aucun tracker et ne référence aucun site de téléchargement. Le seul service
proposé est Archive.org, une archive publique de médias légaux, qui ne demande pas de clé.

Pour les autres sources, c'est vous qui les ajoutez. Il faut un tracker compatible Torznab, avec son
adresse d'API et votre clé (ou passkey), que vous récupérez sur votre compte. Dans l'appli, ouvrez
Réglages → Trackers, puis appuyez sur « Ajouter mon tracker Torznab ». L'adresse de l'API reste
modifiable à tout moment.

## Avertissement

S3ARCH est un outil de téléchargement pair-à-pair. Elle ne promeut pas le piratage et n'en assume
aucune responsabilité : c'est à vous de vérifier que vous avez le droit de télécharger et de partager
ce que vous récupérez, et que cela respecte la loi de votre pays.

## Pour les développeurs

Stack : Kotlin 2.0.21, Jetpack Compose (Material 3, couleurs dynamiques), OkHttp, Coil, DataStore,
Media3/ExoPlayer et `wireguard-android`. minSdk 26, targetSdk 35.

Les recherches utilisent l'API Torznab standard :
`?t=search&apikey=…&q=…&limit=100&extended=1` (jusqu'à 50 résultats par source).

Pour compiler (JDK 17, Android SDK avec platform 35 et build-tools 35.0.0) :

```bash
export JAVA_HOME=/chemin/vers/jdk-17
export ANDROID_HOME=/chemin/vers/android-sdk
./gradlew :app:assembleRelease
```

L'APK se trouve dans `app/build/outputs/apk/release/`. La signature de release lit un fichier
`keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), volontairement absent
du dépôt comme le keystore. Sans lui, Gradle produit un APK signé en debug, que vous ne pouvez pas publier.

## Liens

[Releases](https://github.com/lucas76-max/S3ARCH/releases) · [Signaler un problème](https://github.com/lucas76-max/S3ARCH/issues)

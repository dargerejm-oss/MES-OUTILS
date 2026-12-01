# WiFi Libre

Application Android minimale qui liste les réseaux Wi-Fi **ouverts** (sans mot de passe) autour de toi et permet de s'y connecter.

## Fonctionnalités

- Bouton « Scanner » : recherche les réseaux Wi-Fi proches.
- Ne garde que les réseaux sans chiffrement (ni WEP, WPA, WPA2/3, SAE, PSK, EAP).
- Doublons (même nom) fusionnés, tri par force du signal.
- Affichage : nom, force du signal (dBm), bande (2,4 / 5 / 6 GHz).
- Tap sur un réseau : demande de connexion via le système Android.
- Favoris : touche ☆ sur un réseau pour le garder en favori (sauvegardé sur le téléphone).
- Historique : chaque tentative de connexion (réussie ou échouée), les 50 dernières.
- Onglets : Scanner / Favoris / Historique.

## Tests

`./gradlew testDebugUnitTest` (logique favoris/historique, sans téléphone).

## Limites à connaître

- **Android 10 minimum** (API 29).
- **Pas d'iPhone** : iOS ne laisse pas une app tierce scanner ni se connecter librement aux Wi-Fi.
- Android limite les scans (environ 4 par 2 minutes en premier plan) : l'app affiche alors les derniers résultats.
- Le Wi-Fi doit être activé à la main (Android 10+ n'autorise plus l'activation par une app).
- **Portails captifs** (page de connexion d'un café, d'un hôtel…) : la connexion Wi-Fi s'établit, mais il faut valider sur la page dans le navigateur.
- Un réseau ouvert n'est pas chiffré : d'autres personnes sur le même réseau peuvent voir le trafic non chiffré. Évite de saisir des mots de passe ou des données sensibles dessus.

## Permissions

- `ACCESS_FINE_LOCATION` : obligatoire pour qu'Android donne la liste des réseaux Wi-Fi.
- `CHANGE_NETWORK_STATE` : pour demander la connexion à un réseau.

## Compiler

Prérequis : Android Studio (ou SDK Android + JDK 17), Android API 34.

1. Ouvrir le dossier `wifi-libre/` dans Android Studio.
2. Laisser la synchronisation Gradle se terminer.
3. Lancer sur un téléphone Android, ou en ligne de commande : `./gradlew assembleDebug` (APK dans `app/build/outputs/apk/debug/`).

## Structure

```
wifi-libre/
├── build.gradle, settings.gradle, gradle.properties
└── app/
    ├── build.gradle
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/fr/wifilibre/app/
        │   ├── MainActivity.java   # scan, filtrage, connexion
        │   └── WifiAdapter.java    # liste affichée
        └── res/                    # layouts, textes, thème
```

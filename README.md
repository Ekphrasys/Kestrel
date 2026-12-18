# Kestrel

Bloqueur de Reels Instagram pour Android, à usage personnel. Un service d'accessibilité
observe l'app Instagram officielle et revient en arrière dès qu'une zone interdite
s'affiche (onglet Reels, Explorer, enchaînement de reels…). Instagram n'est jamais modifié.

Projet 100 % Kotlin (Jetpack Compose), compilé en ligne de commande sous WSL Ubuntu, sans
Android Studio.

## Structure

| Module  | Rôle |
|---------|------|
| `core/` | Kotlin/JVM pur : logique de décision (quelle règle pour quel écran). Aucune dépendance Android, testé par des tests unitaires. |
| `app/`  | App Android : service d'accessibilité, interface Compose, réglages. |

Versions : JDK 17+ (testé avec 21), Gradle 9.9.4 (wrapper), AGP 9.5.3, Kotlin 2.5.0,
compileSdk 37.2, targetSdk 37, minSdk 26 (Android 8.0).

## 1. Installer l'environnement (Ubuntu sous WSL)

### JDK

```bash
sudo apt update && sudo apt install -y openjdk-17-jdk unzip curl
```

(Un JDK plus récent, par exemple 21, convient aussi.)

### SDK Android (command-line tools)

```bash
mkdir -p ~/Android/Sdk/cmdline-tools
cd /tmp && curl -LO https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip
unzip -q commandlinetools-linux-17093898_latest.zip -d /tmp/clt
mv /tmp/clt/cmdline-tools ~/Android/Sdk/cmdline-tools/latest
```

Ajouter à la fin de `~/.bashrc`, puis ouvrir un nouveau terminal :

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools"
```

Installer les paquets (la commande demande d'accepter les licences du SDK) :

```bash
sdkmanager "platform-tools" "platforms;android-37.2" "build-tools;37.0.0"
```

Dans le dossier du projet, indiquer à Gradle où est le SDK (fichier non versionné) :

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
```

## 2. Compiler

```bash
./gradlew assembleDebug
```

L'APK est produit dans `app/build/outputs/apk/debug/app-debug.apk`.

Tests unitaires de la logique de décision :

```bash
./gradlew :core:test
```

## 3. Installer sur le téléphone

Le téléphone et le PC doivent être sur le **même Wi-Fi**.

### Méthode principale : débogage sans fil (Android 11+)

1. Sur le téléphone : **Paramètres → À propos du téléphone →** taper 7 fois sur
   « Numéro de build » pour activer les Options pour les développeurs.
2. **Options pour les développeurs → Débogage sans fil →** activer, puis
   **« Associer l'appareil avec un code d'association »**. Le téléphone affiche une
   adresse `IP:PORT` d'association et un code à 6 chiffres.
3. Dans WSL (une seule fois) :

   ```bash
   adb pair <ip>:<port-association>
   ```

   puis saisir le code à 6 chiffres.
4. Se connecter avec l'adresse affichée sur l'écran **Débogage sans fil** (le port est
   différent de celui de l'association, et change à chaque réactivation) :

   ```bash
   adb connect <ip>:<port>
   ```

   ```bash
   adb devices
   ```

5. Installer (ou mettre à jour) l'app :

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

Les fois suivantes, seuls `adb connect` puis `adb install -r` sont nécessaires.

**Si WSL ne voit pas le téléphone** (échec de `adb pair` / `adb connect`), activer le
réseau en mode miroir. Côté Windows, créer ou compléter `%USERPROFILE%\.wslconfig` :

```ini
[wsl2]
networkingMode=mirrored
```

puis, dans PowerShell :

```powershell
wsl --shutdown
```

et rouvrir Ubuntu.

### Méthode de secours : copie manuelle de l'APK

Envoyer `app-debug.apk` sur le téléphone (câble, cloud, message à soi-même), l'ouvrir, et
autoriser « Installer des applis inconnues » pour l'app utilisée. Aucun log n'est
disponible dans ce mode.

> Android 13+ : une app installée de cette façon peut se voir refuser l'activation du
> service d'accessibilité (« Paramètre restreint »). Dans ce cas : **Paramètres → Applis →
> Kestrel → ⋮ → Autoriser les paramètres restreints**. L'installation par `adb install`
> n'est pas concernée.

## 4. Lire les logs

Toutes les traces de l'app utilisent le tag `Kestrel` :

```bash
adb logcat -s Kestrel
```

Filtrer sur Kestrel et effacer l'historique avant de commencer :

```bash
adb logcat -c && adb logcat -s Kestrel
```

Le service écrit une ligne à chaque changement d'écran d'Instagram (onglet sélectionné, listes
défilantes, temps de traitement), ainsi que les clics et défilements.

## 5. Mode debug : capturer un écran d'Instagram

Une capture enregistre l'arbre d'accessibilité de l'écran Instagram visible dans un fichier
texte (une ligne par vue : classe, identifiant, texte, description, position, état).

**Depuis le PC (recommandé)** : afficher l'écran voulu dans Instagram, puis :

```bash
adb shell am broadcast --receiver-foreground -a app.kestrel.action.DUMP -n app.kestrel/.debug.DumpReceiver --es label onglet_reels
```

L'étiquette (`label`) est ajoutée au nom du fichier ; elle est facultative. L'option
`--receiver-foreground` est indispensable : sans elle, Android peut retarder le message de
plus d'une minute quand Kestrel est en arrière-plan.

> Les captures contiennent tout le texte visible à l'écran (messages privés, noms de
> comptes). Ne pas les versionner telles quelles : `debug-dumps/` est ignoré par git.

**Depuis le téléphone** : quitter Instagram sur l'écran voulu, ouvrir Kestrel, appuyer sur
« Capturer l'écran Instagram ». Instagram revient au premier plan et la capture a lieu
3 secondes plus tard.

**Récupérer les fichiers** :

```bash
adb pull /sdcard/Android/data/app.kestrel/files/dumps ./debug-dumps
```

## Secours

Si l'app bogue et bloque le téléphone : redémarrer en **mode sans échec** (désactive toutes
les apps tierces), puis la désinstaller normalement.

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

## 6. Utiliser Kestrel

Au **premier lancement**, l'app guide trois étapes : activer le service d'accessibilité,
exclure Kestrel de l'optimisation de batterie, puis (facultatif) enregistrer le code d'un
proche. Tant que « Terminer » n'est pas pressé, rien n'est verrouillé.

> Android 13+ : un APK installé par copie manuelle peut se voir refuser l'accessibilité.
> Dans Paramètres → Applications → Kestrel → ⋮, choisir « Autoriser les paramètres
> restreints ». L'installation par `adb install` n'est pas concernée.

| Règle | Effet |
|-------|-------|
| F1, F2 | Onglet Reels et grille Explorer → retour au fil d'accueil. La recherche de comptes reste libre. |
| F3 à F5 | Un reel ouvert (MP, fil, profil, recherche) se lit ; le swipe vers le suivant ramène en arrière. |
| F6b | Un reel ouvert depuis un carrousel « Reels suggérés » est refermé avant lecture. |
| F7, F9 | Message « Reel bloqué » (désactivable) et compteur de blocages du jour. |
| F10 | Plages libres par jour de la semaine : aucune règle ne s'applique ; une notification au début et à la fin. |

**Tout ce qui affaiblit la protection passe par le délai A1** (24 h par défaut, de 1 h à
72 h) : couper le blocage, ajouter ou allonger une plage libre, désactiver F6b, raccourcir le
délai, ajouter, changer ou retirer le code (sauf au premier lancement). Le blocage reste actif pendant le compte à rebours, et la
demande peut être annulée. À la fin du délai : pause de 15 min ou désactivation complète,
réactivation instantanée. Supprimer ou raccourcir une plage, allonger le délai ou
réactiver se fait tout de suite.

- **Horloge** : le compte à rebours suit le temps écoulé depuis le démarrage du téléphone ;
  changer l'heure ne l'accélère pas, et il est en pause quand le téléphone est éteint. Les
  plages libres suivent l'heure réseau quand Android la connaît.
- **Code d'un proche (A5)** : s'il est configuré, il permet une désactivation immédiate depuis
  l'écran « Délai en cours ». Seule une empreinte (PBKDF2) est conservée.
- **Réglages protégés (A4)** : tant que le blocage est actif, ouvrir la page d'accessibilité de
  Kestrel ou sa page « Infos de l'appli » ramène à l'écran d'accueil d'Android. Les autres
  pages des Paramètres restent libres.
- **Service coupé (A6)** : alerte rouge dans l'app et notification persistante.
- **Mise à jour d'Instagram** : une notification invite à refaire la recette (section 8).

## 7. Réparer la détection après une mise à jour d'Instagram

Objectif : moins de 15 minutes. Tous les repères sont dans
[`core/src/main/resources/selectors.json`](core/src/main/resources/selectors.json) ; ce fichier
n'est modifiable qu'en recompilant.

1. **Repérer la règle cassée.** Reproduire le scénario (section 8) avec les logs ouverts
   (`adb logcat -s Kestrel`). Une règle qui ne se déclenche plus n'écrit pas de ligne
   « BLOCAGE » ; les lignes d'écran indiquent ce que le service voit.
2. **Capturer l'écran** fautif avec le mode debug (section 5), puis le récupérer avec
   `adb pull`.
3. **Comparer** la capture au repère de `selectors.json` (et à
   [`docs/reperes-instagram.md`](docs/reperes-instagram.md)) : identifiant de vue renommé,
   description ou texte changés, nouveau libellé anglais…
4. **Corriger `selectors.json`** : ajouter de préférence un sélecteur de secours dans le
   groupe concerné plutôt que remplacer l'ancien. Champs possibles : `id` (sans le préfixe
   `com.instagram.android:id/`), `text`, `desc`, `label` (texte ou description), `class`,
   `flags` (`clickable`, `selected`, `editable`…), `match` (`exact` ou `prefix`), `visible`.
   Penser à mettre à jour `instagram_version`.
5. **Ajouter l'écran aux tests** après l'avoir anonymisé, puis relire le fichier produit
   (aucun nom ni message ne doit rester) :

   ```bash
   ./gradlew -q :core:anonymiser --args="debug-dumps/dump-AAAAMMJJ-HHMMSS-nom.txt core/src/test/resources/screens/nom.txt"
   ```

   Ajouter `nom` à `Fixtures.ALL` et un test dans `BlockingEngineTest`.
6. **Tester, compiler, installer :**

   ```bash
   ./gradlew :core:test assembleDebug && adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## 8. Recette (V1)

À refaire après chaque mise à jour d'Instagram, en français puis en anglais (langue de
l'app Instagram : Paramètres Android → Applications → Instagram → Langue).

- [ ] T1 – Taper sur l'onglet Reels ramène au fil d'accueil.
- [ ] T2 – Ouvrir Explorer ramène à l'accueil ; taper dans la recherche et trouver un compte fonctionne.
- [ ] T3 – Un reel reçu en MP se lit en entier ; le swiper vers le haut ramène à la conversation.
- [ ] T4 – Deux reels dans la même conversation se lisent l'un après l'autre en repassant par la conversation.
- [ ] T5 – Un reel d'un compte suivi, ouvert depuis le fil, se lit ; le swipe suivant ramène au fil.
- [ ] T6 – Un reel d'un compte non suivi, ouvert depuis la recherche, se lit ; le swipe suivant ramène au profil ou à la recherche.
- [ ] T7 – Liker, commenter, partager un reel autorisé et ouvrir le profil de l'auteur ne déclenche aucun blocage.
- [ ] T8 – (F6 abandonnée : le fil reste en « Pour vous », voir `docs/reperes-instagram.md`.)
- [ ] T9 – Taper sur un reel d'un carrousel « Reels suggérés » ramène au fil sans lecture.
- [ ] T10 – Demander la désactivation lance le délai ; le blocage reste actif ; changer l'heure ne raccourcit pas le délai.
- [ ] T11 – Pendant une plage libre, l'onglet Reels s'ouvre et défile ; à la fin, le blocage reprend en moins d'une minute.
- [ ] T12 – Ajouter une plage libre lance le délai A1 ; en supprimer une est immédiat.
- [ ] T13 – Sans code, aucune option de code dans « Délai en cours » ; avec un code, désactivation immédiate.
- [ ] T14 – La page d'accessibilité de Kestrel et sa page « Infos de l'appli » ramènent à l'accueil.
- [ ] T15 – Après un redémarrage, le blocage est actif sans rien faire.
- [ ] T16 – Toutes les règles marchent avec Instagram en français puis en anglais.
- [ ] T17 – Le mode debug produit un fichier d'arbre d'écran lisible, récupérable avec `adb pull`.

Vérifier aussi dans Paramètres → Batterie que Kestrel n'apparaît pas parmi les gros
consommateurs.

## Secours

Si l'app bogue et bloque le téléphone : redémarrer en **mode sans échec** (désactive toutes
les apps tierces), puis la désinstaller normalement.

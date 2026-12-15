# Lancement sur Mac

Dépôt : **https://bitbucket.org/q-guard/qguard-poc-selenium-java**

## 1. Prérequis (une seule fois)

| Prérequis | Vérification | Installation si absent |
|---|---|---|
| JDK 17 ou plus | `java -version` affiche 17 ou plus | `brew install --cask temurin`, ou le .pkg de https://adoptium.net |
| Git | `git --version` | macOS propose d'installer les Command Line Tools au premier appel |
| Accès à l'application | `curl -sI https://bank-demo.test.internal.q-leap.eu:8007/ \| head -1` affiche `HTTP/... 200` | L'application est publique (pas de VPN) : vérifier la connexion internet, ou un proxy / pare-feu local |

Ce qu'il n'est **pas** nécessaire d'installer :
- **Maven** : téléchargé par `mvnw` au premier lancement.
- **chromedriver** : téléchargé par Selenium Manager.
- **Chrome** : utilisé s'il est installé. Sinon, Chrome for Testing est téléchargé automatiquement.

`curl` et `unzip`, utilisés par `mvnw`, sont déjà présents sur macOS.

## 2. Récupérer le projet

```sh
git clone https://bitbucket.org/q-guard/qguard-poc-selenium-java.git
cd qguard-poc-selenium-java
```

Git demande l'identification Bitbucket au premier clone. Il faut un **API token** Bitbucket, pas ton mot de passe : Bitbucket > Personal settings > API tokens, avec au minimum le droit de lecture sur les dépôts. Le nom d'utilisateur à saisir avec le token est indiqué sur la page de création du token. Le trousseau macOS le mémorise ensuite.

## 3. Lancer la run

```sh
sh scripts/run.sh
```

Pour voir le navigateur pendant la run :

```sh
sh scripts/run.sh -Dbrowser.headless=false
```

> **Premier lancement : compter 1 à 3 minutes de plus.** Maven, les dépendances, le chromedriver et éventuellement Chrome for Testing sont téléchargés, puis mis en cache. Les lancements suivants prennent environ 30 s.

## 4. Vérifications

### 4.1 Dans la console

| Ligne attendue | Ce qu'elle prouve |
|---|---|
| `SANITY selenium=4.xx.x java=…` | les dépendances sont résolues, Java est trouvé |
| `SANITY browser=chrome 1xx.x… driver=1xx.x…` | le Chrome et le driver ont **la même version majeure**. Selenium Manager a fait son travail |
| `SANITY app=https://bank-demo…/signin title=Cypress Real World App` | l'application est joignable et le certificat est accepté |
| `RUN user=poc… bank=POC Bank …` | utilisateur créé pour cette run |
| `Tests run: 1, Failures: 0, Errors: 0` (deux fois : sanity, puis test) | les deux étapes sont vertes |
| `Report: …/target/reports/surefire.html` | le rapport est généré |

Pour vérifier le code de sortie, lancer `echo $?` juste après la run. Il doit valoir `0`.

| Code | Signification |
|---|---|
| `0` | tout est vert |
| `1` | sanity check en échec : problème d'environnement, test non lancé |
| `2` | le test de bout en bout a échoué |

### 4.2 Dans le rapport HTML

Ouvrir le rapport :

```sh
open target/reports/surefire.html
```

Le rapport n'a pas de mise en forme : la run ne génère pas la feuille de style du site Maven. Le contenu est complet.

| Section | Attendu |
|---|---|
| **Summary** | Tests `2`, Errors `0`, Failures `0`, Skipped `0`, Success Rate `100%` |
| **Package List** | `eu.qleap.poc` (1 test, le sanity) et `eu.qleap.poc.bank` (1 test), tous deux à 100 % |
| **Test Cases** | `browserDriverAndApplicationReachable` et `newUserCreatesBankAccount`, chacun avec une coche verte et une durée (environ 3 s et 6 à 10 s) |

En cas d'échec, la ligne du test affiche le message. Cliquer dessus déplie la pile d'appels. Les fichiers bruts sont dans `target/surefire-reports/`, au format JUnit XML (lu par Jenkins) et `.txt`.

## 5. Optionnel : mise à jour automatique des dépendances

```sh
sh scripts/update-deps.sh
```

Le script affiche l'un de ces résultats :
- `Already up to date.` ;
- `UPDATE KEPT`, si le sanity check est vert avec les nouvelles versions ;
- `UPDATE REJECTED`, si ces versions cassent le sanity check. L'ancien `pom.xml` est alors restauré.

## 6. En cas de problème

| Symptôme | Cause probable | Action |
|---|---|---|
| `JAVA_HOME not found` ou `java: command not found` | pas de JDK | installer Temurin (étape 1) |
| `Unsupported class file major version` ou `release version 17 not supported` | JDK trop ancien | installer un JDK 17 ou plus |
| Le sanity échoue sur `ERR_NAME_NOT_RESOLVED` ou un timeout de connexion | application non joignable (connexion, proxy, ou application arrêtée) | refaire le test `curl` de l'étape 1 ; s'il échoue aussi, vérifier que la Bank demo est démarrée |
| Le sanity échoue sur `ERR_CERT_…` | certificat non reconnu (le serveur bank-demo n'envoie pas le certificat intermédiaire) | mettre Chrome à jour. Si le problème persiste, le signaler à l'équipe infra |
| `SessionNotCreatedException` ou versions Chrome / driver différentes | cache de Selenium Manager corrompu | supprimer `~/.cache/selenium`, puis relancer |
| macOS bloque `chromedriver` (« développeur non identifié ») | quarantaine Gatekeeper | `xattr -dr com.apple.quarantine ~/.cache/selenium`, puis relancer |
| Le test échoue alors que le sanity est vert | comportement de l'application, ou synchro | envoyer les 30 dernières lignes de la console et le fichier `target/surefire-reports/*.txt` |

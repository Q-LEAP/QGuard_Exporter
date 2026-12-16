# POC – Run Selenium Java auto-maintenu

Objectif : cloner le projet sur n'importe quelle machine et lancer une run sans rien configurer sur cette machine. L'environnement (dépendances, driver, navigateur) se maintient seul.

Test de validation : `BankAccountCreationE2ETest`, sur la Bank demo en environnement de test. Il déroule ces étapes :
1. inscription d'un nouvel utilisateur, avec un nom unique à chaque run ;
2. connexion ;
3. création d'un compte bancaire pendant l'onboarding ;
4. vérification que le compte apparaît dans « Bank Accounts ».

Le test crée ses propres données : il ne dépend ni de l'état de l'application ni des runs précédentes.

**Documentation**
- [docs/CI.md](docs/CI.md) : runs sur GitHub Actions (macOS, Linux, Windows) et sur Jenkins, miroir vers Bitbucket
- [docs/LANCEMENT-MAC.md](docs/LANCEMENT-MAC.md) : lancement et vérification sur Mac
- [docs/DECISIONS.md](docs/DECISIONS.md) : journal des décisions et de leurs raisons
- [docs/QGUARD-WATCH.md](docs/QGUARD-WATCH.md) : veille des versions Q-Guard (export et run chaque nuit sur DEV et TEST, rapport par e-mail)
- [docs/PROTECTION-MAIN.md](docs/PROTECTION-MAIN.md) : procédure de protection de `main` sur GitHub (à valider)
- [CHANGELOG.md](CHANGELOG.md) : historique des changements

Source de référence : le dépôt GitHub. Bitbucket en est une sauvegarde (décision D6).

## Prérequis sur la machine

| Prérequis | Pourquoi |
|---|---|
| **JDK 17 ou plus** | seul outil à installer |
| Accès internet (Maven Central, Chrome for Testing) | téléchargement de Maven, des dépendances et du driver |
| Accès réseau à l'application testée | cible des tests |

Ce qu'il n'est **pas** nécessaire d'installer :
- **Maven** : le wrapper `mvnw` télécharge la bonne version au premier lancement.
- **chromedriver** : Selenium Manager télécharge celui qui correspond au Chrome installé. Un chromedriver présent dans le PATH est volontairement ignoré (`SE_SKIP_DRIVER_IN_PATH`).
- **Chrome** : il est utilisé s'il est installé. Sinon, Selenium Manager télécharge Chrome for Testing.
- **Variables d'environnement** : la configuration est dans `config/poc.properties`.

## Lancer une run

> Procédure pas à pas pour Mac, avec les vérifications du rapport : [docs/LANCEMENT-MAC.md](docs/LANCEMENT-MAC.md).

Windows :
```powershell
powershell -ExecutionPolicy Bypass -File scripts\run.ps1
```

Linux / macOS :
```sh
sh scripts/run.sh
```

Déroulé :
1. **Sanity check** (`SanityTest`) : navigateur et driver, application joignable. S'il échoue, la run s'arrête là, puisqu'un échec viendrait de l'environnement et non de l'application.
2. **Tests de bout en bout** : toutes les classes `*E2ETest`.
3. **Rapport** : `target/reports/surefire.html`. Les fichiers JUnit XML sont dans `target/surefire-reports/` (format lu par Jenkins).

Codes de sortie :
- `0` : tout est vert ;
- `1` : sanity check en échec ;
- `2` : au moins un test en échec.

Les arguments passés au script sont transmis à Maven. Pour voir le navigateur pendant la run :
- Windows : `scripts\run.ps1 '-Dbrowser.headless=false'`
- Mac / Linux : `sh scripts/run.sh -Dbrowser.headless=false`

On peut aussi mettre `browser.headless=false` dans la configuration.

## Mettre à jour les dépendances

Windows :
```powershell
powershell -ExecutionPolicy Bypass -File scripts\update-deps.ps1
```

Linux / macOS :
```sh
sh scripts/update-deps.sh
```

Le script :
1. passe toutes les versions du `pom.xml` (Selenium, JUnit, plugins Maven) à la dernière version **stable**, sans changement de version majeure ;
2. relance le sanity check avec ces versions ;
3. si le sanity check est vert, garde le nouveau `pom.xml`. S'il est rouge, **restaure l'ancien** et sort en code `1`.

Pour partager une mise à jour retenue, il faut committer le `pom.xml` mis à jour.

Le navigateur et le driver n'ont pas besoin de ce script : ils sont résolus à chaque run.

## Configuration et identifiants

Fichier : `config/poc.properties`.

| Clé | Rôle |
|---|---|
| `bank.url` | URL de l'application testée |
| `bank.password` | mot de passe de l'utilisateur créé par la run. **Absent du fichier** : il est généré aléatoirement à chaque run s'il n'est pas fourni, et n'est jamais affiché |
| `browser.headless` | `true` (défaut) ou `false` pour voir le navigateur |
| `wait.timeout.seconds` | attente maximale d'un élément (défaut : 20) |

Pour chaque clé, la première valeur trouvée l'emporte, dans cet ordre :
1. une propriété JVM, par exemple `-Dbank.password=...` ;
2. une variable d'environnement : nom de la clé en majuscules, points remplacés par des underscores (par exemple `BANK_PASSWORD`). Jenkins utilisera ce mécanisme, avec le trousseau de credentials injecté par `withCredentials` ;
3. le fichier `config/poc.properties`.

On peut pointer vers un autre fichier avec `-Dpoc.config=<chemin>`.

> ⚠️ **Aucun secret dans le dépôt.** Le dépôt peut devenir public, et `config/poc.properties` est versionné : il ne doit contenir aucun identifiant, mot de passe ou URL interne non publique. Les secrets passent par une variable d'environnement, par le trousseau Jenkins ou par les secrets GitHub, ou par un fichier hors du dépôt indiqué avec `-Dpoc.config`.

## Synchronisation : règles appliquées

Toutes les actions passent par `eu.qleap.poc.Browser`. **Il n'y a aucun `Thread.sleep`** : chaque attente se termine dès que sa condition est remplie.

| Action | Synchronisation |
|---|---|
| `get(url)` | attend `document.readyState == complete` |
| `click(locator)` | attend que l'élément soit affiché et actif, puis clique. Réessaie si un overlay (animation de dialog MUI) intercepte le clic ou si l'élément est re-rendu |
| `type(locator, valeur)` | vide le champ, saisit, puis **vérifie que la valeur est bien dans le champ**. Ressaisit si l'input React a été re-rendu pendant la frappe |
| `fill(field(...), ...)` | remplit tout un formulaire, puis revérifie **tous** les champs avant de rendre la main : ressaisit ceux qu'un re-rendu de la page a vidés. Le formulaire est considéré rempli après un passage où toutes les valeurs sont restées en place |
| `textContains`, `urlContains`, `invisible` | attentes d'état explicites entre les étapes : changement d'écran, étape de l'onboarding, fermeture du dialog |

Ces attentes réessaient toutes les 200 ms, jusqu'à `wait.timeout.seconds`.

## Diagnostic d'un échec

Chaque test ouvre son navigateur par `BrowserRule`. Si le test échoue, la règle enregistre ce
que le navigateur affichait avant de le fermer :
- dans la console : `FAILURE <test> url=... title=...` ;
- dans `target/reports/failures/` : `<test>.png` (capture d'écran) et `<test>.html` (HTML de la page).

Ces fichiers sont publiés avec les rapports : artefact `reports-<système>` sur GitHub, artefacts
archivés du build sur Jenkins.

## Structure

```
pom.xml                     versions en propriétés, Selenium Manager configuré
mvnw / mvnw.cmd / .mvn/     wrapper Maven (aucune installation de Maven)
config/poc.properties       URL et options du navigateur (aucun secret)
scripts/run.*               sanity check, puis tests, puis rapport
scripts/update-deps.*       mise à jour automatique protégée par le sanity check
scripts/run-export.*        sanity check puis script exporté par Q-Guard (veille des versions)
qguard-watch/               veille des versions Q-Guard : Jenkinsfile et outil QGuardWatch.java
src/test/java/eu/qleap/poc/
  PocConfig                 lecture de la configuration
  Browser                   création du driver et actions synchronisées
  BrowserRule               un navigateur par test, capture en cas d'échec
  SanityTest                garde-fou de l'environnement
  bank/BankAccountCreationE2ETest   test de validation du POC
Jenkinsfile                 pipeline Jenkins
.github/workflows/poc.yml   run GitHub Actions sur macOS, Linux et Windows
docs/                       CI, procédure Mac, journal des décisions
CHANGELOG.md                historique des changements
```

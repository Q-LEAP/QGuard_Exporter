# CLAUDE.md – POC Selenium Java auto-maintenu (QGuard_Exporter)

Contexte pour Claude Code. À lire en entier avant toute modification.

## Le projet en bref

- **But** : cloner et lancer une run de tests sur n'importe quelle machine (Windows, macOS, Linux,
  Jenkins, GitHub Actions) **sans rien configurer**. Seul prérequis : un JDK 17+.
- **Contexte Q-Leap** : POC de la story Jira QG-5331 (« Export service – Validation of exported
  scripts », epic QG-3952). Les exports Q-Guard couvrent 7 frameworks ; on valide d'abord la
  chaîne sur **Selenium Java** (décision D1), les 6 autres suivront sur le même modèle.
- **Test de validation** : `BankAccountCreationE2ETest` sur la Bank demo (inscription d'un
  utilisateur unique, connexion, création d'un compte bancaire, vérification). Il crée ses propres
  données. On n'utilise **pas** encore l'export Q-Guard QG-7986 : ses problèmes de synchro sont
  traités dans QG-8043 (décision D3).
- **Statut au 2026-12-16** : POC validé sur macOS Intel, Linux et Windows (GitHub run n°6) et sur
  Jenkins local (build n°1). Dépôt transféré dans l'organisation GitHub Q-LEAP.

## Où sont les choses

| Quoi | Où |
|---|---|
| Dépôt de référence | https://github.com/Q-LEAP/QGuard_Exporter (public, branche `main`) |
| Copie locale (Windows) | dossier `QGuard exports\poc-selenium-java` du poste de développement |
| Scripts exportés par Q-Guard (7 frameworks, runs du 09/12) | `..\run\` et `..\test\*.zip`, **hors dépôt** |
| Bitbucket | `q-guard/qguard-poc-selenium-java`, privé, miroir en lecture seule de GitHub (D6) : voir `docs/CI.md` § « Miroir vers Bitbucket » |
| Jira / Confluence | via le connecteur Atlassian de Claude (projet QG) |
| Veille des versions Q-Guard | `docs/QGUARD-WATCH.md` ; config (URL, IDs de test case, e-mail) et compte `qguard-account` **dans Jenkins uniquement** |
| Configuration du poste local (Jenkins toujours démarré, token API pour Claude, fichier hosts, accès à distance, alimentation) | `docs/POSTE-LOCAL.md` : **à consulter avant de chercher un fichier ou un réglage local, et à compléter dès qu'on en crée un** (emplacement et usage, jamais la valeur) |
| Exports Q-Guard de travail | `..\exports\<date>-tc<id>\`, **hors dépôt** |

## Commandes

```powershell
# Run complète : sanity check, puis tests E2E, puis rapport
powershell -ExecutionPolicy Bypass -File scripts\run.ps1
scripts\run.ps1 '-Dbrowser.headless=false'      # voir le navigateur

# Mise à jour des dépendances (gardée seulement si le sanity check passe)
powershell -ExecutionPolicy Bypass -File scripts\update-deps.ps1

# Suivi GitHub Actions
gh run list -R Q-LEAP/QGuard_Exporter -L 5
gh run view <id> --log-failed -R Q-LEAP/QGuard_Exporter
gh workflow run poc.yml -f systems=all -R Q-LEAP/QGuard_Exporter   # all | macos | macos-arm64 | linux | windows
```

```powershell
# Veille des versions Q-Guard (outil JDK seul)
java -Dcom.sun.security.enableAIAcaIssuers=true qguard-watch/QGuardWatch.java version <frontUrl>
scripts\run-export.ps1 <appUrl> <TestClass>    # sanity check puis classe exportée (dans src/test/java)
```

Sur macOS / Linux : `sh scripts/run.sh`, `sh scripts/update-deps.sh` et `sh scripts/run-export.sh`.

Codes de sortie de `run.*` : `0` tout vert · `1` sanity check en échec (environnement, tests non
lancés) · `2` au moins un test E2E en échec. Jenkins : 1 → FAILURE, 2 → UNSTABLE.

Rapports : `target/reports/surefire.html`, JUnit XML dans `target/surefire-reports/`, captures
d'échec (PNG + HTML) dans `target/reports/failures/`.

## Architecture (`src/test/java/eu/qleap/poc/`)

| Classe | Rôle |
|---|---|
| `PocConfig` | configuration : propriété JVM `-Dcle`, puis variable d'env `CLE_EN_MAJUSCULES`, puis `config/poc.properties` (`-Dpoc.config=` pour un autre fichier) |
| `Browser` | création du driver (Selenium Manager) et **toutes** les actions synchronisées |
| `BrowserRule` | un navigateur par test, capture URL/titre/screenshot/HTML en cas d'échec |
| `SanityTest` | garde-fou : navigateur, driver, application joignable |
| `bank/BankAccountCreationE2ETest` | test de validation du POC |

Versions : Java 17 (`maven.compiler.release`), Selenium 4.55.0, JUnit 4.13.2, toutes en
propriétés dans `pom.xml`. Maven via `mvnw` uniquement.

## Règles à respecter

1. **Aucun secret dans le dépôt** (D4). Le dépôt est public et son historique aussi. Pas de mot
   de passe, token, URL interne non publique, ni d'export Q-Guard brut dans le code, la config ou
   les commits. `bank.password` est généré à chaque run s'il n'est pas fourni. Les secrets passent
   par variable d'env, trousseau Jenkins (`bank-password`) ou secrets GitHub. Vérifie le diff
   avant chaque commit.
2. **Synchronisation** : jamais de `Thread.sleep` ni de pause fixe. Toute action passe par
   `Browser` (attentes conditionnelles, polling 200 ms, timeout `wait.timeout.seconds` : 20 s en
   local, 30 s sur GitHub via `WAIT_TIMEOUT_SECONDS`). Pas d'attente sur l'inactivité réseau.
3. **Environnement auto-maintenu** (D2) : ne pas ajouter de prérequis machine (pas de
   chromedriver dans le PATH, pas de Maven installé, pas de variable obligatoire).
4. **Même entrée partout** : GitHub Actions et Jenkins appellent `scripts/run.*`. Une évolution
   de la run se fait dans les scripts, pas dans le workflow ou le `Jenkinsfile`.
5. **Garder les scripts `.ps1` et `.sh` équivalents.**
6. **Tester avant de pousser** : `scripts\run.ps1` doit sortir en `0`.

## Documentation à tenir à jour

À chaque changement notable, dans le même commit :
- `CHANGELOG.md` : entrée datée en haut (Ajouté / Modifié / Sécurité), avec l'id du commit concerné ;
- `docs/DECISIONS.md` : nouvelle décision `Dn` (contexte, décision, pourquoi). Une décision
  remplacée n'est pas effacée : on la marque « remplacée par Dn » ;
- `docs/CI.md` : tableau « Historique des runs de validation » après une run notable ;
- `README.md` / `docs/LANCEMENT-MAC.md` si l'usage change.

Langue : documentation en **français** ; code, commentaires et messages de commit en **anglais**
(style : `docs: ...`, `Workflow: ...`, phrase courte au présent).

## Git

- Le push se fait depuis ce poste avec les identifiants Git de l'utilisateur.
- **Demander avant tout `git push`**, et ne jamais réécrire l'historique de `main`
  (pas de `push --force`) sans accord explicite.
- Un push sur `main` qui touche la run (code, build, scripts, config, workflow : D9) lance la CI sur macOS
  Intel, Linux et Windows : vérifier le résultat avec `gh run watch -R Q-LEAP/QGuard_Exporter`. Un push de
  documentation seule ne la lance pas (le miroir Bitbucket, si).
- Quand la protection de `main` sera en place, passer par une branche et une PR.

## Reste à faire

1. **Organisation GitHub (D6)** : protéger `main` (PR obligatoire, 1 revue, checks
   `ubuntu-latest`, `windows-latest`, `macos-15-intel`) est **à discuter avec le PO et le CTO** ;
   ne pas le proposer d'office. Procédure prête : `docs/PROTECTION-MAIN.md`. Limiter les actions autorisées, créer les secrets d'organisation.
2. **Miroir vers Bitbucket** : actif depuis le 2026-12-16 (`mirror-bitbucket.yml`, secret
   `BITBUCKET_MIRROR_TOKEN`). Dépôt Bitbucket privé. Reste à restreindre l'écriture sur la `main` de
   Bitbucket au seul token `github-mirror` (en cours avec l'admin Bitbucket).
3. **Jenkins d'équipe** : outil JDK déclaré, agent Linux en conteneur (Chrome en `--no-sandbox`,
   `--disable-dev-shm-usage`), un stage ou un job par framework.
4. **6 autres frameworks** (Selenium Python, JS/Mocha, C#/xUnit, Robot Selenium, Robot Browser,
   Playwright TS) sur le même modèle : environnement auto-maintenu, sanity check, mêmes codes de sortie.
5. **Réintégrer les exports Q-Guard** quand QG-8043 (synchro) et les bugs d'export QG-8042, QG-8050,
   QG-8062 seront corrigés. Points relevés sur QG-7121 : noms de fichiers pytest `test_*.py`,
   un export = un projet Maven autonome, `playwright.config.ts` minimal dans l'export Playwright.
6. **macOS Apple Silicon** : remettre `macos-15` dans les runs par défaut avant le retrait des
   runners Intel par GitHub (annoncé pour août 2027).
7. **Veille des versions Q-Guard (D8)** : job `qguard-version-watch` en place (Jenkins local, depuis GitHub,
   5 h 00) ; configuration par `qguard-watch/jenkins-setup.groovy` + fichier de valeurs hors dépôt. **Suite :
   tableau « Reste à faire » de `docs/QGUARD-WATCH.md`** (run de 5 h à vérifier, certificat TEST,
   captures, valeurs masquées ; SMTP fait le 2026-12-17). Job d'essai `qguard-version-watch-trial` désactivé, à supprimer.

> **Priorités (décision du 2026-12-16)** : d'abord fiabiliser le pipeline (Jenkins, miroir
> Bitbucket). Les points 4 et 5 attendent la fin de ces préparatifs. Ne pas modifier les stories
> ni les tickets Jira pour le moment : lecture seule.

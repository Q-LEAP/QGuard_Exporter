# Historique des changements

Format : une entrée par évolution notable, la plus récente en haut. Les identifiants de commit
renvoient à l'historique Git (`git show <id>`). Les décisions qui expliquent ces changements sont
dans [docs/DECISIONS.md](docs/DECISIONS.md).

## 2026-12-18

### Ajouté
- Veille des versions : **compte de test vérifié avant l'export**. La connexion est exécutée dans Q-Guard par
  l'API (`POST /api/v1/test-cases/commands/playwright`, suivi `PENDING` / `RUNNING` / `PASSED` / `FAILED`) ; si
  elle échoue, le test case de setup recrée le compte (`QGUARD_<ENV>_SETUP_TESTCASE`, DEV 1007, TEST 3014), puis
  la connexion est rejouée. Colonne « Compte de test » dans le rapport. Essai : job d'essai build n°4, tout vert
  sur DEV et TEST ; chemin d'échec vérifié sur une copie jetable (`9c01569`).
- Q-Guard, dossier « DO NOT TOUCH PoC Exporter » sur DEV et TEST : test cases BankApp de référence pour
  l'export, connexion seule (DEV 1004, TEST 3011) et clone avec vérification d'URL absolue (DEV 1006,
  TEST 3013) ; 3 runs verts chacun. Compte fictif `poc_exporter` noté dans `docs/POSTE-LOCAL.md`.
- Test case « setup compte » (DEV 1007, TEST 3014) à lancer seulement si la connexion échoue après un
  redéploiement ; validé par un clone CHECK (DEV run 1731, TEST run 17892, Passed), supprimé ensuite.
- Exports des 4 test cases dans les 7 formats, hors dépôt : `..\exports\2026-12-18-poc-exporter\`.
- Veille des versions (D10) : l'export vise la **version courante** du test case (`details` → UUID → `byUUID`,
  `QGUARD_<ENV>_TESTCASE` accepte un id de n'importe quelle version ou l'UUID) ; le mot de passe du compte fictif
  est **injecté** à la place de `********` depuis l'identifiant Jenkins `bankapp-poc-password` (créé par
  `jenkins-setup.groovy`, clé facultative `bankapp.password`). Test cases de référence : DEV 1004, TEST 3011.
  Essai sur le job d'essai (build n°3) : export, sanity check et run verts sur DEV et TEST (`b2ac521`).

## 2026-12-17

### Ajouté
- `docs/POSTE-LOCAL.md` : configuration du poste local, notée à sa création (emplacement, usage, vérification,
  retour arrière ; jamais de valeur secrète). Jenkins toujours démarré, fichier du token API utilisé par Claude
  (`jenkins-poc\claude-api.token`), fichier hosts, accès à distance (Chrome Remote Desktop), alimentation,
  dossier des exports de travail. `CLAUDE.md` y renvoie : à consulter avant de chercher un réglage local.
- Veille des versions : **e-mail configuré** (boîte Microsoft 365 dédiée, SMTP AUTH). Build `FORCE` n°2
  UNSTABLE comme attendu, premier rapport reçu.

### Modifié
- **CI** (D9) : `poc.yml` ne se lance plus automatiquement pour un changement de documentation ou de fichiers
  propres à Jenkins ; seulement pour le code, le build, les scripts, la config et le workflow. Lancement manuel
  inchangé, miroir Bitbucket toujours sur chaque push. `docs/PROTECTION-MAIN.md` : conséquence pour les checks
  exigés, à régler avant d'appliquer la protection. Commit `97faaf2` (comme le reste de cette entrée) ; validé par
  un tir à blanc : ce commit de documentation seule n'a lancé que le miroir.
- Jenkins local : tâche planifiée « Jenkins POC » réenregistrée (scripts hors dépôt `install-jenkins-task.ps1`,
  `start-jenkins.ps1`, `stop-jenkins.ps1`) : démarrage avec Windows, à l'ouverture de session, à la sortie de
  veille et à 4 h 45 ; **sans session ouverte** (S4U), sans limite de durée, relance en cas de plantage ; arrêt
  seulement avec le PC ou sur demande. Motif : run de 5 h 00 du 17/12 manquée (PC éteint).
- Poste local : entrées « réseau du bureau » du fichier hosts commentées ; DEV et TEST sont joignables par le
  DNS public, aussi hors du bureau. `docs/QGUARD-WATCH.md` corrigé (« seul le réseau Q-Leap » était faux) et
  cas ajouté au dépannage.
- `docs/QGUARD-WATCH.md`, `docs/CI.md` : état au 2026-12-17, « Reste à faire » mis à jour, historique des runs.

## 2026-12-16

### Ajouté
- **Veille des versions Q-Guard** (D8, `docs/QGUARD-WATCH.md`) : job Jenkins quotidien à 5 h 00
  (`qguard-watch/Jenkinsfile`) qui lit la version de DEV et TEST, exporte un test case de référence en
  Selenium Java, lance le sanity check puis le script exporté et envoie un rapport HTML détaillé. Outil
  `qguard-watch/QGuardWatch.java` (JDK seul) et scripts `scripts/run-export.ps1` / `.sh` (mêmes codes de
  sortie que `run.*`). Validé sur le Jenkins local : chaîne complète sur DEV v1.18.6 et TEST v1.18.5, runs des
  scripts exportés en échec comme attendu (QG-8043, mot de passe exporté `********`). E-mail : SMTP à
  configurer. Configuration de Jenkins en une commande : `qguard-watch/jenkins-setup.groovy` (propriétés,
  identifiants, SMTP, job) et modèle de valeurs `qguard-watch/jenkins-setup.example.properties` (la copie
  remplie reste hors du dépôt). Job `qguard-version-watch` lu depuis GitHub : build n°1 validé.
- `docs/PROTECTION-MAIN.md` : procédure de protection de `main` par un ruleset GitHub, avec
  vérification et retour arrière. Réglages décidés : PR obligatoire, CI verte sur les 3 systèmes,
  0 approbation exigée, aucun contournement ; droit d'écriture géré par l'admin. À présenter au PO
  et au CTO avant application.
- **Miroir vers Bitbucket** : workflow `.github/workflows/mirror-bitbucket.yml`. Chaque push sur
  `main` est recopié sur Bitbucket, en avance rapide seulement. Secret `BITBUCKET_MIRROR_TOKEN`
  créé le jour même, première copie automatique réussie (procédure dans `docs/CI.md`, section
  « Miroir vers Bitbucket »). Bitbucket remis à jour à la main au même moment (`e1bc7e2` → `3e5277e`).
- `Browser.fill(...)` : remplit un formulaire entier et vérifie que tous les champs gardent leur
  valeur avant de continuer. Utilisé pour l'inscription, la connexion et le compte bancaire.
  Motif : runs GitHub de `ea3d4c0` et `8b0b4ee` en échec sur Windows, « First Name » (et une fois
  « Last Name ») vidé après la saisie, bouton « Sign up » resté désactivé.
- `CLAUDE.md` : contexte du projet pour Claude Code (règles, commandes, architecture, reste à
  faire). Aucun chemin local, URL interne ni secret : Jira et Confluence sont consultés par le
  connecteur Atlassian.

### Modifié
- GitHub Actions : la CI se lance aussi sur les PR vers `main` (prérequis de la protection : ses
  3 jobs seront les checks exigés).
- Windows : `run.ps1` est lancé par `powershell -File` dans le workflow GitHub et le
  `Jenkinsfile`. L'appel précédent (`-command`, et l'étape `powershell` de Jenkins) transformait le
  code 2 (tests en échec) en 1 (sanity en échec) : les échecs E2E Windows passaient pour des
  problèmes d'environnement (et Jenkins risquait FAILURE au lieu de UNSTABLE).
- Dépôt transféré dans l'organisation GitHub Q-LEAP : `https://github.com/Q-LEAP/QGuard_Exporter`
  (l'ancienne adresse `MarcAntoineGuislain/QGuard_Exporter` redirige). URL mises à jour dans
  `docs/CI.md` (commandes `gh`, job Jenkins).
- `docs/LANCEMENT-MAC.md` : clone depuis GitHub (public, sans token) au lieu de Bitbucket, conforme à D6.
- `docs/DECISIONS.md` : D6, transfert fait ; restent les règles sur `main`, les actions autorisées,
  les secrets d'organisation et le miroir vers Bitbucket.

## 2026-12-15

### Ajouté
- **Capture en cas d'échec** (`BrowserRule`) : URL et titre de la page dans la console, capture
  d'écran et HTML de la page dans `target/reports/failures/`, publiés avec les rapports (artefacts
  GitHub, archive Jenkins). Motif : un échec du sanity check sur un runner Windows GitHub
  n'était pas diagnosticable (run n°4).
- **Jenkins** : `Jenkinsfile` déclaratif (`285e351`). Lance `run.ps1` ou `run.sh`, publie les
  résultats JUnit et le rapport HTML. Code 1 (sanity) → FAILURE, code 2 (tests) → UNSTABLE.
  `BANK_PASSWORD` optionnel depuis le trousseau (`bank-password`). Validé : build n°1 vert.
- **GitHub Actions** : workflow `.github/workflows/poc.yml` sur macOS, Linux et Windows
  (`666ff0d`). Choix du système au lancement manuel : `all`, `macos`, `linux`, `windows` (`93a13e8`).
- `docs/CI.md` : mise en place et utilisation de Jenkins et de GitHub Actions.

### Modifié
- macOS Apple Silicon (`macos-15`) retiré des runs par défaut, lancé seulement à la demande
  (choix `macos-arm64`). Corrige `86902fa` : `continue-on-error` ne suffisait pas, un job
  abandonné faute de runner est « annulé » et met quand même la run en échec (runs n°3 à 7).
- GitHub Actions : attente maximale portée à 30 s (`WAIT_TIMEOUT_SECONDS`), 20 s en local.
  Les runners GitHub sont loin du serveur de la Bank demo : sanity à 17 s sur macOS, plus de
  20 s une fois sur Windows (run n°4).
- macOS : `macos-latest` remplacé par `macos-15` (Apple Silicon) et `macos-15-intel` (`93a13e8`).
  Le job Apple Silicon ne bloque plus la run (`86902fa`) : insuffisant, voir plus haut.
- Actions GitHub à jour : `checkout` v7, `setup-java` v6, `upload-artifact` v7 (`86902fa`).
- Documentation Mac : la Bank demo est publique, pas de VPN (`666ff0d`).

### Sécurité
- **Aucun secret dans le dépôt** (`77a1dc5`) : `bank.password` retiré de `config/poc.properties`
  (généré aléatoirement à chaque run s'il n'est pas fourni, jamais affiché). Export Q-Guard
  `exports-pending/` retiré. **Historique Git réécrit** pour en effacer toute trace, avant la
  publication sur GitHub en public. Les commits antérieurs au 15/12 ont changé d'identifiant.

## 2026-12-11

### Ajouté
- **POC initial** (`27dc7fb`) : Selenium 4 Java, Maven Wrapper (seul un JDK 17+ est requis),
  driver résolu par Selenium Manager, sanity check d'environnement, test E2E « création de compte
  bancaire » sur la Bank demo, scripts `run` et `update-deps` (mise à jour des dépendances validée
  par le sanity check, sinon retour arrière). Validé : 20 runs sur 20 en headless, 3 sur 3 en
  mode fenêtré.
- **Support macOS** (`bc7ca7e`) : scripts `.sh`, raccourci clavier adapté, procédure
  `docs/LANCEMENT-MAC.md`.

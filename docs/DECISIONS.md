# Journal des décisions

Une entrée par décision : le contexte, ce qui a été décidé, et pourquoi. Une décision remplacée
n'est pas effacée : elle est marquée « remplacée par » la nouvelle.

---

## D1 – Un POC sur un seul framework, sans « run engine » multi-framework
**Date** : 2026-12-11 · **Statut** : adoptée

- **Contexte** : les exports Q-Guard couvrent 7 frameworks. Un moteur commun qui les piloterait
  tous a été envisagé.
- **Décision** : un POC sur Selenium Java d'abord. Les 7 frameworks seront orchestrés par
  Jenkins (un job ou un stage par framework), pas par un outil maison.
- **Pourquoi** : Jenkins fournit déjà l'orchestration, les rapports et le trousseau. Un moteur
  maison serait un « frankenframework » coûteux à maintenir.

## D2 – Environnement auto-maintenu
**Date** : 2026-12-11 · **Statut** : adoptée

- **Décision** : seul un JDK est requis sur la machine. Maven est fourni par le Maven Wrapper, le
  driver par Selenium Manager (qui ignore les drivers du PATH), Chrome par Chrome for Testing
  s'il est absent. Les dépendances sont mises à jour par `update-deps`, gardées seulement si le
  sanity check passe.
- **Pourquoi** : pouvoir cloner et lancer sur n'importe quelle machine (poste, Mac, Jenkins,
  GitHub) sans configuration particulière.

## D3 – Test de validation sur la Bank demo au lieu de l'export QG-7986
**Date** : 2026-12-11 · **Statut** : adoptée

- **Contexte** : l'export Q-Guard QG-7986 a des problèmes de synchronisation (story QG-8043).
- **Décision** : un test simple et stable sur la Bank demo (création de compte bancaire), avec
  des attentes explicites (FluentWait, aucune pause fixe).
- **Pourquoi** : valider le POC avec un test qui passe à chaque fois. Les exports seront
  réintégrés quand QG-8043 sera traitée.

## D4 – Aucun secret dans le dépôt
**Date** : 2026-12-15 · **Statut** : adoptée

- **Contexte** : le dépôt devait devenir public sur GitHub.
- **Décision** : aucun identifiant, mot de passe ou URL interne non publique dans le code, la
  config ou l'historique. Les secrets passent par variable d'environnement, trousseau Jenkins ou
  secrets GitHub. L'historique a été réécrit pour retirer l'export Q-Guard et l'ancien mot de passe
  de test.
- **Pourquoi** : un dépôt public expose tout son historique. La règle vaut aussi pour les 6 autres
  frameworks.

## D5 – GitHub Actions pour tester macOS, Linux et Windows
**Date** : 2026-12-15 · **Statut** : adoptée

- **Contexte** : pas de Linux à disposition, un Mac seulement ponctuellement. Bitbucket Pipelines
  n'offre que des runners Linux hébergés.
- **Décision** : workflow GitHub Actions sur macOS Intel, Linux et Windows à chaque push, dépôt
  **public** (minutes gratuites et illimitées). macOS Apple Silicon est lancé à la demande
  seulement : le groupe de runners arm64 de GitHub ne nous a jamais attribué de machine, et un job
  abandonné met toute la run en échec.
- **À revoir** : remettre Apple Silicon par défaut avant le retrait des runners Intel par GitHub
  (annoncé pour août 2027).
- **Pourquoi** : 7 frameworks sur 3 systèmes épuiseraient vite le quota d'un dépôt privé
  (une minute macOS compte pour 10).

## D6 – GitHub en source de référence, Bitbucket en sauvegarde
**Date** : 2026-12-15 · **Statut** : adoptée, en cours de mise en œuvre

- **Décision** : GitHub est la source de référence (« golden source ») : PR obligatoires et checks
  verts sur `main`. Bitbucket devient une sauvegarde en miroir, sans développement direct.
- **Pourquoi** : les checks multi-systèmes tournent sur GitHub. Deux dépôts modifiables
  finiraient par diverger.
- **Fait (2026-12-16)** : dépôt transféré dans l'organisation : `Q-LEAP/QGuard_Exporter`.
  Bitbucket remis à jour (avance rapide). Workflow `mirror-bitbucket.yml` : chaque push sur `main`
  est recopié sur Bitbucket, en avance rapide seulement (jamais `--force` : un commit fait
  directement sur Bitbucket bloque le miroir au lieu d'être effacé). Il s'authentifie par un token
  d'accès au dépôt Bitbucket, limité à ce dépôt, plutôt qu'un token personnel.
  Secret `BITBUCKET_MIRROR_TOKEN` créé ; première copie automatique réussie (`4538dc6`).
  Dépôt Bitbucket passé en privé.
- **À faire** : restreindre
  l'écriture sur la `main` de Bitbucket (avec l'admin Bitbucket) ; règles sur `main` côté GitHub (PR, checks
  `ubuntu-latest`, `windows-latest`, `macos-15-intel`, revue), **à discuter avec le PO et le CTO** ;
  actions autorisées limitées, secrets d'organisation.

## D7 – Jenkins local pour valider la chaîne
**Date** : 2026-12-15 · **Statut** : adoptée (temporaire)

- **Décision** : Jenkins LTS en local (`jenkins.war`, JDK 21, `localhost:8080`, sans service
  Windows), plugins suggérés + HTML Publisher + PowerShell. Pipeline Graph View plutôt que Blue
  Ocean (en maintenance seulement, lourd).
- **Pourquoi** : valider le `Jenkinsfile` avant le Jenkins de l'équipe. Limite : l'agent est un
  poste Windows, pas un conteneur Linux.

## D8 – Veille des versions Q-Guard par Jenkins
**Date** : 2026-12-16 · **Statut** : adoptée (Jenkins local, temporaire)

- **Contexte** : chaque nouvelle version de Q-Guard sur DEV et TEST peut casser le service d'export. On
  veut le savoir sans action manuelle, avec un rapport détaillé.
- **Décision** :
  - un job Jenkins quotidien (5 h 00) lit la version **dans le front, sans connexion** ; s'il y a une
    nouvelle version, il exporte en Selenium Java un **test case de référence propre à chaque
    environnement** (les bases DEV et TEST ne sont pas répliquées), lance le sanity check puis le script
    exporté, et envoie le rapport par e-mail ;
  - l'export passe par l'appel du bouton « Export » du front (`/api/test-cases/exporter`), avec un compte
    Q-Guard rangé dans le trousseau Jenkins ;
  - l'export est exécuté **tel quel**, sauf Chrome en headless ; toute modification est listée dans le
    rapport ;
  - l'outillage est un seul programme Java lancé par le JDK (`qguard-watch/QGuardWatch.java`) : aucun
    prérequis ajouté (D2), même code sous Windows et Linux ;
  - adresses, IDs de test case, comptes, destinataires et exports restent dans Jenkins (D4).
- **Pourquoi** : DEV et TEST ne sont joignables que du réseau Q-Leap (pas de GitHub Actions possible). La
  version n'a pas d'adresse officielle, mais le front l'embarque dans un fichier public. Retoucher l'export
  au minimum garde visibles les vrais bugs d'export.
- **Limites** : l'appel d'export n'est pas une API documentée et la gateway doit disparaître (QG-7005) ;
  Jenkins local = poste allumé (tâche planifiée « Jenkins POC », réveil à 4 h 45, sur secteur).

---

## D9 – CI lancée seulement par les changements qui touchent la run

- **Date** : 2026-12-17
- **Contexte** : chaque push sur `main` lançait la CI sur 3 systèmes, même pour une modification de
  documentation, ce qui ne peut rien changer au résultat.
- **Décision** : `poc.yml` ne se déclenche automatiquement (push sur `main`, PR vers `main`) que si le changement
  touche `src/`, `pom.xml`, `.mvn/`, `mvnw*`, `scripts/`, `config/`, `.gitattributes` ou le workflow lui-même.
  Documentation (`*.md`, `docs/`) et fichiers propres à Jenkins (`Jenkinsfile`, `qguard-watch/`) ne la lancent
  plus. Le lancement manuel reste possible à tout moment. Le miroir vers Bitbucket, lui, suit **chaque** push.
- **Pourquoi** : pas de minutes de CI ni de bruit pour un changement de texte ; la liste est positive (ce qui
  lance la CI) pour qu'un nouveau dossier de code oublié se voie, et elle se complète dans le workflow.
- **Limites** : si un nouveau fichier influence la run, l'ajouter à la liste. Avec la protection de `main`
  (D6, `docs/PROTECTION-MAIN.md`), une PR de documentation seule n'aurait pas les checks exigés et ne pourrait
  pas être fusionnée : à régler au moment d'appliquer la protection (voir ce document).

## D10 – Mot de passe du compte fictif injecté après l'export, version courante du test case

- **Date** : 2026-12-18
- **Contexte** : Q-Guard n'exporte **jamais** une valeur masquée en clair, même fournie par un jeu de données
  (confirmé par Marc-Antoine) : le script exporté contient `obfuscated1 = "********"` et sa connexion échoue.
  Par ailleurs, chaque modification d'un test case (ou d'un page object / d'une action qu'il utilise) crée une
  version avec un **nouvel id**, et l'ancien id exporte l'ancien contenu.
- **Décision** : la préparation remplace les valeurs masquées par le mot de passe du compte fictif BankApp
  `poc_exporter`, lu dans l'identifiant Jenkins `bankapp-poc-password` (Secret text), jamais dans le dépôt
  (D4, même si l'application est une démo publique). La modification est listée dans le rapport, l'export brut
  est conservé. L'export résout d'abord la version courante (`details` → UUID → `byUUID`). Les test cases de
  référence sont ceux du dossier Q-Guard « DO NOT TOUCH PoC Exporter » (connexion seule, DEV 1004, TEST 3011).
- **Pourquoi** : un PoC ne doit montrer **aucun faux échec** ; un mot de passe masqué ou un id périmé en
  produiraient à coup sûr.
- **Compte de test** : la base BankApp est vidée à chaque redéploiement complet. Avant l'export, la veille exécute
  la connexion **dans Q-Guard** par l'API ; si elle échoue, elle exécute le test case de setup du compte
  (DEV 1007, TEST 3014), puis la connexion à nouveau. Sans compte, le script exporté n'est pas lancé et le rapport
  le dit (« compte de test indisponible ») au lieu d'un échec du script exporté.
- **Limites** : un seul mot de passe pour toutes les valeurs masquées d'un test case. Si la connexion échoue pour
  une autre raison que le compte, le setup échoue aussi (compte déjà existant) : le rapport montre les deux
  résultats.

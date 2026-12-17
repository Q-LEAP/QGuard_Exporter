# Intégration continue : GitHub Actions et Jenkins

Les deux lancent exactement la même chose qu'une run locale : `scripts/run.sh` (macOS, Linux) ou
`scripts/run.ps1` (Windows). Aucun secret n'est nécessaire : le mot de passe de l'utilisateur de
test est généré à chaque run.

Codes de sortie des scripts :

| Code | Signification | GitHub Actions | Jenkins |
|---|---|---|---|
| 0 | tout est vert | job vert | SUCCESS |
| 1 | sanity check en échec : environnement pas prêt, tests non lancés | job rouge | FAILURE |
| 2 | au moins un test E2E en échec | job rouge | UNSTABLE |

---

## GitHub Actions

Dépôt : https://github.com/Q-LEAP/QGuard_Exporter (public, source de référence,
voir décision D6). Workflow : `.github/workflows/poc.yml`.

### Systèmes

| Job | Système | Quand |
|---|---|---|
| `macos-15-intel` | macOS 15, Intel | à chaque push et en manuel (`all`, `macos`) |
| `ubuntu-latest` | Linux | à chaque push et en manuel (`all`, `linux`) |
| `windows-latest` | Windows | à chaque push et en manuel (`all`, `windows`) |
| `macos-15` | macOS 15, Apple Silicon | **en manuel seulement** (`macos-arm64`) |

Pourquoi Apple Silicon est à part : le groupe de runners arm64 de GitHub ne nous a jamais
attribué de machine (runs n°1 à 7). Un job sans runner est abandonné au bout de 15 min avec le
statut « annulé », ce qui met **toute la run en échec**, même avec `continue-on-error` (qui ne
couvre que les jobs en échec). À relancer à la main de temps en temps, et à remettre dans les
runs par défaut avant le retrait des runners Intel par GitHub (annoncé pour août 2027).

Chaque job installe un JDK 17. Chrome est préinstallé sur les runners ; Maven et le driver sont
téléchargés par la run. L'attente maximale y est de 30 s (`WAIT_TIMEOUT_SECONDS`), contre 20 s en
local : les runners sont loin du serveur de la Bank demo et le premier chargement est plus lent.

### Lancer une run
- **Automatiquement** : à chaque push sur `main`, sur les 4 systèmes.
- **À la main** : onglet **Actions** > **POC run (macOS / Linux / Windows)** > **Run workflow**,
  puis choisir `all`, `macos` (Intel), `macos-arm64`, `linux` ou `windows`.

### Lire le résultat
- Console en direct : cliquer sur le job dans la run.
- Rapports : artefact `reports-<job>` en bas de la page de la run. Il contient
  `target/reports/surefire.html`, les fichiers JUnit, et `failures/` (capture d'écran et HTML)
  si un test a échoué.

### Avec GitHub CLI (`gh`)
```powershell
gh run list -R Q-LEAP/QGuard_Exporter -L 5      # dernières runs
gh run watch -R Q-LEAP/QGuard_Exporter          # suivre une run en direct
gh run view <id> --log-failed -R Q-LEAP/QGuard_Exporter   # logs des jobs en échec
gh run rerun <id> --failed -R Q-LEAP/QGuard_Exporter      # relancer les jobs en échec
gh workflow run poc.yml -f systems=macos -R Q-LEAP/QGuard_Exporter   # run manuelle
```
Les logs ne sont disponibles qu'une fois la run terminée, y compris les jobs encore en attente
d'un runner. L'API publique sans connexion est limitée à 60 requêtes par heure ; connecté, 5 000.

---

## Jenkins

### Installation locale (POC)
Jenkins LTS sans service Windows, utilisable par un seul poste :

| Élément | Valeur |
|---|---|
| Version | 2.580.3 (`jenkins.war`, checksum SHA-256 vérifié) |
| Java | JDK 21 (`C:\Program Files\Java\jdk-21`) |
| Adresse | http://localhost:8080, écoute sur 127.0.0.1 uniquement |
| Données | `C:\Users\<utilisateur>\jenkins-poc\home` ; journal : `jenkins-poc\jenkins.log` |
| Plugins | sélection suggérée (Pipeline, Git, JUnit, Credentials Binding, Timestamper, Pipeline Graph View…) + **HTML Publisher** + **PowerShell** |

Démarrage automatique (depuis le 2026-12-17) : tâche planifiée Windows **« Jenkins POC »**, au démarrage de
Windows, à l'ouverture de session, à la sortie de veille et chaque jour à 4 h 45 (réveil du PC), **sans session
ouverte** et sans limite de durée ; Jenkins ne s'arrête qu'avec le PC ou par `jenkins-poc\bin\stop-jenkins.ps1`.
Détail, vérification et limites : [POSTE-LOCAL.md](POSTE-LOCAL.md).

Lancement à la main (Jenkins tourne tant que le processus est ouvert) :
```powershell
$env:JENKINS_HOME = "$env:USERPROFILE\jenkins-poc\home"
& "C:\Program Files\Java\jdk-21\bin\java.exe" -jar "$env:USERPROFILE\jenkins-poc\bin\jenkins.war" --httpPort=8080 --httpListenAddress=127.0.0.1
```
Désinstallation : arrêter le processus, supprimer le dossier `jenkins-poc`.

### Job
- Nom : `poc-selenium-java`, type **Pipeline**.
- Définition : **Pipeline script from SCM**, Git,
  `https://github.com/Q-LEAP/QGuard_Exporter.git`, branche `*/main`,
  script `Jenkinsfile`. Aucun identifiant : le dépôt est public.

### Ce que publie un build
- **Console** horodatée, et vue graphique par étape (Pipeline Graph View).
- **Test Result** : résultats JUnit, tendance sur les builds.
- **Surefire report** : rapport HTML, lien sur la page du build et du job.
- **Artefacts** : `target/reports/failures/` si un test a échoué.

### Paramètres (à partir du 2ᵉ build, « Build with Parameters »)
| Paramètre | Défaut | Effet |
|---|---|---|
| `HEADLESS` | coché | Chrome sans fenêtre |
| `USE_BANK_PASSWORD_CREDENTIAL` | décoché | utilise le credential Jenkins `bank-password` (type *Secret text*) comme `BANK_PASSWORD` |

### Piloter Jenkins en ligne de commande (API)
Utile pour un script ou un agent. La sécurité de Jenkins est activée : l'API refuse les appels
anonymes (HTTP 403).

1. Créer un token : http://localhost:8080/me/security > **API Token** > **Add new Token**.
2. L'enregistrer **hors du dépôt**, dans un fichier d'une seule ligne `<utilisateur>:<token>`, sans
   espace ni retour à la ligne (le Bloc-notes ajoute parfois `.txt` au nom : le vérifier).
   Ne jamais le coller dans un terminal partagé, un ticket ou une conversation.
3. Commandes (Git Bash ; `-g` est nécessaire quand l'URL contient des crochets) :

```sh
AUTH=$(cat /chemin/vers/jenkins-token.txt)
JOB=http://127.0.0.1:8080/job/poc-selenium-java
curl -s -o /dev/null -w "%{http_code}\n" -u "$AUTH" http://127.0.0.1:8080/me/api/json   # 200 attendu
curl -s -X POST -u "$AUTH" "$JOB/buildWithParameters?HEADLESS=true&USE_BANK_PASSWORD_CREDENTIAL=false"  # 201 : build en file
curl -sg -u "$AUTH" "$JOB/lastBuild/api/json?tree=number,building,result,duration"   # état du dernier build
curl -s  -u "$AUTH" "$JOB/lastBuild/consoleText"                                     # console complète
```
Résultat attendu d'un build sain : `"building":false,"result":"SUCCESS"`, et dans la console
`Finished: SUCCESS`.

### Pour le Jenkins de l'équipe
- Déclarer un outil JDK (17 ou plus) et l'utiliser dans le pipeline : en local, le build prend le
  Java du PATH (22), pas celui de Jenkins (21).
- Agent Linux en conteneur : Chrome est lancé avec `--no-sandbox` et `--disable-dev-shm-usage`.
- Secrets dans le trousseau Jenkins uniquement (voir décision D4).
- Les 7 frameworks : un stage ou un job par framework, sur le même modèle (D1).

---

## Miroir vers Bitbucket

Bitbucket est une **sauvegarde en lecture seule** de GitHub (décision D6). On ne développe pas
dessus : toute modification passe par GitHub, puis est recopiée.

| Élément | Valeur |
|---|---|
| Dépôt Bitbucket | `q-guard/qguard-poc-selenium-java` (privé depuis le 2026-12-16) |
| Workflow | `.github/workflows/mirror-bitbucket.yml` |
| Déclenchement | chaque push sur `main`, ou à la main (**Actions** > **Mirror to Bitbucket** > **Run workflow**) |
| Ce qui est copié | la branche `main` uniquement |
| Mode | avance rapide (fast-forward) seulement, **jamais `--force`** |
| Secret requis | `BITBUCKET_MIRROR_TOKEN` (secret du dépôt GitHub) |
| État au 2026-12-16 | **actif** : secret créé, première copie automatique réussie (`4538dc6`) |

### Mise en place (une seule fois)
1. Dans Bitbucket : dépôt > **Repository settings** > **Access tokens** > **Create access token**.
   Nom : `github-mirror`. Permission : **Repositories: Write**, rien d'autre. Copier le token
   (il n'est affiché qu'une fois).
2. Dans GitHub, l'enregistrer comme secret du dépôt, sans qu'il apparaisse dans l'historique du
   shell : `gh secret set BITBUCKET_MIRROR_TOKEN -R Q-LEAP/QGuard_Exporter` (la commande demande
   la valeur).
3. Lancer une copie pour vérifier : `gh workflow run mirror-bitbucket.yml -R Q-LEAP/QGuard_Exporter`.

Sans le secret, le job ne fait rien et affiche l'avertissement `BITBUCKET_MIRROR_TOKEN is not
set` : la run reste verte.

### Vérifier que les deux dépôts sont alignés
```sh
git ls-remote https://github.com/Q-LEAP/QGuard_Exporter.git refs/heads/main
git ls-remote https://bitbucket.org/q-guard/qguard-poc-selenium-java.git refs/heads/main
```
Les deux commandes doivent afficher le même identifiant de commit. La seconde demande une
connexion Bitbucket (dépôt privé) ; sans compte Bitbucket, regarder plutôt la dernière run du
workflow **Mirror to Bitbucket** dans l'onglet **Actions** de GitHub : elle doit être verte.

### Si le miroir échoue
| Message | Cause | Action |
|---|---|---|
| `rejected ... (fetch first)` ou `non-fast-forward` | un commit a été poussé directement sur Bitbucket | ne pas forcer : récupérer ce commit, le reporter sur GitHub par une PR, puis relancer le workflow |
| `Authentication failed` / `403` | token expiré, révoqué ou sans droit d'écriture | recréer le token (étape 1) et mettre à jour le secret (étape 2) |

Copie manuelle depuis un poste (identifiants Bitbucket personnels, même règle : pas de `--force`) :
`git push https://bitbucket.org/q-guard/qguard-poc-selenium-java.git main:main`

---

## Historique des runs de validation

| Date | Où | Résultat | Remarque |
|---|---|---|---|
| 2026-12-11 | Windows (local) | 20/20 headless, 3/3 fenêtré | test stable dès le premier essai |
| 2026-12-15 | GitHub run n°1 | Linux ✅, Windows ✅, macOS ⚠️ | `macos-latest` : aucun runner obtenu (capacité GitHub) |
| 2026-12-15 | Jenkins local, build n°1 | ✅ SUCCESS en 42 s | JUnit et rapport HTML publiés |
| 2026-12-15 | GitHub run n°3 | macOS Intel ✅, Linux ✅, Windows ✅ | premier passage sur Mac ; Apple Silicon toujours sans runner |
| 2026-12-15 | GitHub run n°4 | macOS Intel ✅, Linux ✅, Windows ❌ puis ✅ | sanity Windows : page de connexion non affichée en 20 s, ponctuel (relance verte). Ajout de la capture en cas d'échec |
| 2026-12-15 | GitHub run n°6 (`d02223f`) | macOS Intel ✅, Linux ✅, Windows ✅ | actions v7/v6/v7, capture en cas d'échec, attente 30 s : aucun avertissement GitHub. **POC validé sur les 3 systèmes** |
| 2026-12-15 | GitHub runs n°1 à 7 | macOS Apple Silicon : 7 annulations | aucun runner arm64 attribué ; la run apparaît en échec malgré `continue-on-error`. Apple Silicon passe en lancement manuel |
| 2026-12-16 | GitHub runs n°10 et 11 (`ea3d4c0`, `8b0b4ee`) | macOS Intel ✅, Linux ✅, Windows ❌ | E2E Windows : formulaire d'inscription vidé après la saisie, bouton « Sign up » désactivé. Code de sortie 1 au lieu de 2 (appel `-command`) |
| 2026-12-16 | GitHub run n°12 (`e0a2f73`) | macOS Intel ✅, Linux ✅, Windows ✅ | `Browser.fill` (revérifie tout le formulaire) et `run.ps1` lancé par `powershell -File` |
| 2026-12-16 | Jenkins local, build n°2 (`3e5277e`) | ✅ SUCCESS en 46 s | `Jenkinsfile` : `run.ps1` lancé par `powershell -File` (étape `bat`). Build lancé par l'API |
| 2026-12-16 | Jenkins local, veille Q-Guard (job d'essai, builds n°1 et 2) | n°1 UNSTABLE (attendu), n°2 SUCCESS | n°1 forcé : version, export, préparation, sanity ✅ sur DEV v1.18.6 et TEST v1.18.5, scripts exportés ❌ (QG-8043, mot de passe `********`), e-mail non envoyé (SMTP). n°2 : « aucune nouvelle version » en 15 s |
| 2026-12-16 | Jenkins local, `qguard-version-watch` build n°1 (`0cce3c4`) | UNSTABLE (attendu) | job définitif lu depuis GitHub ; même résultat que l'essai ; planification 5 h 00 enregistrée |
| 2026-12-17 | Jenkins local, `qguard-version-watch` 5 h 00 | — aucun build | PC éteint la veille à 16 h 34 ; Jenkins ne rattrape pas une exécution manquée. Tâche « Jenkins POC » revue (démarrage avec Windows, sans session) |
| 2026-12-17 | Jenkins local, `qguard-version-watch` build n°2 (`d01eea9`, FORCE) | UNSTABLE (attendu) | premier build avec Jenkins sans session (Chrome headless OK) ; DEV v1.18.6 et TEST v1.18.5 joints par le DNS public ; scripts exportés ❌ (QG-8043, `********`) ; **premier e-mail envoyé et reçu** |

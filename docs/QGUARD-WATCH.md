# Veille des versions Q-Guard (pipeline Jenkins)

| | |
|---|---|
| **But** | à chaque nouvelle version de Q-Guard sur DEV et TEST, vérifier que l'export Selenium Java d'un test case de référence fonctionne toujours, et envoyer un rapport détaillé |
| **Quand** | chaque jour à **5 h 00** ; rien n'est fait pour un environnement dont la version n'a pas changé |
| **Où** | Jenkins **local** ; DEV et TEST sont joignables par le DNS public, aussi hors du bureau (constaté le 2026-12-17) ; à migrer sur le Jenkins d'équipe |
| **Fichiers** | `qguard-watch/Jenkinsfile`, `qguard-watch/QGuardWatch.java`, `scripts/run-export.ps1` / `.sh` |
| **Décision** | D8, D10 (`docs/DECISIONS.md`) |
| **État au 2026-12-17** | job `qguard-version-watch` en place sur le Jenkins local (lu depuis GitHub, planifié à 5 h 00), Jenkins toujours démarré ([POSTE-LOCAL.md](POSTE-LOCAL.md)) ; chaîne validée de bout en bout sur DEV (v1.18.6) et TEST (v1.18.5) ; runs des scripts exportés **en échec, attendu** (QG-8043) ; **e-mail configuré**, premier rapport reçu (build n°2) |
| **Depuis le 2026-12-18** | test cases de référence = **connexion BankApp** du dossier Q-Guard « DO NOT TOUCH PoC Exporter » (DEV 1004, TEST 3011) ; l'export vise toujours la **version courante** du test case ; le mot de passe du compte fictif est **injecté** à la place de `********` (D10). Essai sur le job d'essai (build n°3) : export, sanity check et run **verts** sur DEV et TEST |

---

## Ce que fait une run

Pour chaque environnement de `QGUARD_ENVS` (par défaut `DEV,TEST`) :

| Étape | Détail | Si elle échoue |
|---|---|---|
| 1. Version | lue **sans connexion** dans le front : `index.html` → `main-*.js` → petit fichier JS qui contient `"vX.Y.Z"` (celui affiché en bas du menu latéral). Comparée à la dernière version vue | statut « version illisible », build **FAILURE** |
| — | version identique et `FORCE` décoché : **arrêt pour cet environnement**, pas d'e-mail | — |
| 1b. Compte de test | si `QGUARD_<ENV>_SETUP_TESTCASE` est défini : le test case de connexion est **exécuté dans Q-Guard** (`POST /api/v1/test-cases/commands/playwright`, environnement par défaut de l'application, puis `GET /api/testExecution/last/testcase/<id>` jusqu'à `PASSED` ou `FAILED`, après `PENDING` / `RUNNING`, 10 min au plus) ; s'il échoue (base BankApp vidée par un redéploiement complet), le test case de setup recrée le compte, puis la connexion est rejouée. Résultat dans la colonne « Compte de test » : OK, recréé ou KO | KO : statut « compte de test indisponible », export et script exporté non lancés, build **FAILURE** |
| 2. Export | connexion `POST /auth/token/authenticate` (compte du trousseau) ; **résolution de la version courante** : `GET /api/v1/test-cases/<id>/details` → `testCaseUUID` → `GET /api/v1/test-cases/byUUID/<uuid>` (ligne `RESOLVED` dans `export.log`, remarque dans le rapport si l'id configuré est périmé) ; puis `GET /api/test-cases/exporter?ids=<id courant>&exportType=SELENIUM_JUNIT` (appel du bouton « Export » du front). Résultat : un zip contenant une classe Java | statut « export en échec » (message HTTP de Q-Guard), build **FAILURE** ; la version n'est pas mémorisée, la run est retentée la nuit suivante |
| 3. Préparation | la classe est copiée dans `src/test/java` ; **modifications, listées dans le rapport** : Chrome en headless, et valeurs masquées `"********"` remplacées par le mot de passe du compte fictif (identifiant Jenkins `bankapp-poc-password`, valeur jamais affichée ; Q-Guard n'exporte jamais une valeur masquée en clair, D10). L'export brut (`export.java`) reste tel quel. Comparaison ligne à ligne avec l'export précédent du **même** environnement | statut « export inexploitable », build **FAILURE** |
| 4. Sanity check | `SanityTest` contre l'application de l'export (`appUrl`), par `scripts/run-export.*` | statut sanity KO, script exporté non lancé, build **FAILURE** |
| 5. Run | la classe exportée, par `scripts/run-export.*` | statut run KO, build **UNSTABLE** |
| 6. Rapport | `out/report.html` : tableau de synthèse, puis par environnement : version précédente → nouvelle, test case, analyse de l'export (lignes, vérifications, attentes, valeurs masquées `********`, XPath absolus, regex mal exportées QG-8050), modifications faites, différences avec l'export précédent, chaque test en échec avec son message, sa trace et la fin de sa console | — |
| 7. E-mail | rapport en corps de message ; en pièces jointes : rapport, exports (`export.zip`), différences, rapport Surefire, log du build | l'échec d'envoi est écrit dans la console, il ne change pas le résultat du build |

**Le test case est propre à chaque environnement** : la base de DEV n'est pas répliquée en TEST. On compare
donc chaque environnement **à lui-même** d'une version à l'autre, jamais DEV à TEST.

**Les exports ne quittent jamais Jenkins** (D4) : ils peuvent contenir des identifiants en clair (constaté
sur TEST). Ils sont dans les artefacts du build et dans l'état du job, jamais dans le dépôt.

---

## Configuration Jenkins (une seule fois)

Rien d'interne n'est écrit dans le dépôt : tout est dans Jenkins.

### En une commande (recommandé)
1. Copier `qguard-watch/jenkins-setup.example.properties` **hors du dépôt**, dans
   `$JENKINS_HOME/qguard-watch.properties` (poste local : `%USERPROFILE%\jenkins-poc\home\qguard-watch.properties`,
   déjà rempli), et le compléter : URL et test case par environnement, compte Q-Guard, destinataires, SMTP.
2. Lancer `qguard-watch/jenkins-setup.groovy` en admin : **Manage Jenkins** > **Script Console** (coller le
   fichier), ou
   `curl -u <utilisateur>:<token API> --data-urlencode "script@qguard-watch/jenkins-setup.groovy" <jenkins>/scriptText`.
3. Le script affiche ce qu'il a créé ou mis à jour (propriétés, identifiants `qguard-account` et
   `qguard-smtp`, SMTP, job). Il peut être relancé après chaque changement de valeur.
4. Nouveau job seulement : le lancer une fois (**Build with Parameters**) pour enregistrer ses paramètres et
   la planification de 5 h 00.

Le détail de ce que fait le script, pour une configuration à la main :

### Propriétés globales
**Manage Jenkins** > **System** > **Global properties** > **Environment variables** :

| Nom | Exemple | Rôle |
|---|---|---|
| `QGUARD_ENVS` | `DEV,TEST` | environnements surveillés |
| `QGUARD_DEV_URL` | `https://<front Q-Guard DEV>` | adresse du front Q-Guard (sans `/` final) |
| `QGUARD_DEV_TESTCASE` | `<id>` ou UUID | test case de référence : un id de n'importe quelle version (dernier nombre de l'URL `…/test-case/<id>`) ou son UUID ; la version courante est exportée |
| `QGUARD_DEV_SETUP_TESTCASE` | `<id>` ou UUID | facultatif : test case qui recrée le compte de test de l'application (lancé seulement si la connexion échoue dans Q-Guard) ; clé `qguard.DEV.setup` du fichier de valeurs |
| `QGUARD_TEST_URL` / `QGUARD_TEST_TESTCASE` / `QGUARD_TEST_SETUP_TESTCASE` | | idem pour TEST |
| `QGUARD_REPORT_TO` | adresse(s) e-mail | destinataires du rapport |
| `QGUARD_LOCAL_SOURCE` | dossier local | **job d'essai uniquement** ; à supprimer pour le job définitif |

Pour un nouvel environnement (par exemple `CLIENT2`) : ajouter `QGUARD_CLIENT2_URL`, `QGUARD_CLIENT2_TESTCASE`
et le nom dans `QGUARD_ENVS`.

### Identifiants
**Manage Jenkins** > **Credentials** > **System** > **Global** > **Add Credentials** :
type **Username with password**, ID **`qguard-account`**, le compte Q-Guard utilisé pour l'export
(il doit exister sur chaque environnement surveillé et voir le test case de référence).
Facultatif : type **Secret text**, ID **`bankapp-poc-password`**, le mot de passe du compte fictif de l'application
testée, injecté dans l'export (clé `bankapp.password` du fichier de valeurs ; sans lui, les valeurs masquées
restent `********` et la connexion du script exporté échoue).

### Job
- Nom : `qguard-version-watch`, type **Pipeline**.
- **Pipeline script from SCM**, Git, `https://github.com/Q-LEAP/QGuard_Exporter.git`, branche `*/main`,
  **Script Path** : `qguard-watch/Jenkinsfile`.
- Lancer une première fois à la main (**Build with Parameters**) : Jenkins lit alors les paramètres et la
  planification de 5 h 00 du `Jenkinsfile`.

### Paramètres d'une run manuelle
| Paramètre | Défaut | Effet |
|---|---|---|
| `FORCE` | décoché | lancer même si la version n'a pas changé |
| `ENVIRONMENTS` | vide | limiter à `DEV` ou `TEST` (vide : `QGUARD_ENVS`) |
| `HEADLESS` | coché | Chrome sans fenêtre |
| `SEND_EMAIL` | coché | envoyer le rapport |
| `LOCAL_SOURCE` | vide | essai : copier un dossier local au lieu de lire GitHub |

### État mémorisé
`$JENKINS_HOME/qguard-watch-state/<ENV>/` : `version.txt` (dernière version vue) et `export.java` (dernier
export brut). Pour refaire une run complète sans `FORCE`, supprimer `version.txt`.

### Jenkins à 5 h 00 (poste Windows)
- Tâche planifiée Windows **« Jenkins POC »** (revue le 2026-12-17) : Jenkins démarre avec Windows, tourne
  **sans session ouverte** et ne s'arrête qu'avec le PC ; réveil du PC à **4 h 45**. Détail :
  [POSTE-LOCAL.md](POSTE-LOCAL.md).
- Condition : PC **allumé ou en veille, branché**. Un PC **éteint** ne lance rien, et Jenkins ne rattrape
  pas une exécution manquée (cas du 2026-12-17 : pas de build à 5 h 00).
- Vérifier : `Get-ScheduledTask -TaskName 'Jenkins POC'` (état `Running`).

---

## Lancer et lire

| Action | Comment |
|---|---|
| Run manuelle | job `qguard-version-watch` > **Build with Parameters** (cocher `FORCE` pour ignorer la version) |
| Rapport | page du build > **Q-Guard watch report** ; ou artefact `out/report.html` |
| Résultats JUnit | page du build > **Test Result** (sanity check et script exporté) |
| Exports et logs | artefacts `out/<ENV>/` : `export.zip`, `export.java`, `export.diff`, `*.log`, `status.properties` |
| Description du build | par exemple `DEV v1.18.6 · TEST v1.18.5`, ou `aucune nouvelle version` |

Outil en ligne de commande (JDK seul), utile pour diagnostiquer :

```sh
java -Dcom.sun.security.enableAIAcaIssuers=true qguard-watch/QGuardWatch.java version <frontUrl>
QGUARD_USERNAME=... QGUARD_PASSWORD=... java -Dcom.sun.security.enableAIAcaIssuers=true \
  qguard-watch/QGuardWatch.java export <frontUrl> <testCaseId> out/export.zip
```

---

## Limites connues et dépannage

| Symptôme | Cause | Action |
|---|---|---|
| `PKIX path building failed` | le serveur n'envoie pas son certificat intermédiaire (TEST, constaté le 2026-12-16 : « GandiCert » manquant) | contourné par `-Dcom.sun.security.enableAIAcaIssuers=true` (le certificat reste vérifié) ; correction durable : servir la chaîne complète (`fullchain`) dans nginx |
| « version illisible » | le front a changé sa façon d'embarquer la version | adapter `QGuardWatch.version()` ; idéalement, demander aux développeurs une adresse officielle de version |
| Export HTTP 401 | compte `qguard-account` invalide sur cet environnement | corriger l'identifiant Jenkins |
| Export HTTP 404 `TEST_CASE_NOT_FOUND` / `HTTP 404 on /api/v1/test-cases/…` | test case supprimé (toutes ses versions) ou base Q-Guard réinitialisée | corriger `QGUARD_<ENV>_TESTCASE` |
| Export HTTP 500 | bug d'export, par exemple commande de calcul (QG-8042) | le rapport contient le message de Q-Guard |
| Export HTTP 404 sur `/api/test-cases/exporter` | adresse d'export déplacée (la gateway doit disparaître, QG-7005) | relever le nouvel appel dans le code du front ou l'onglet Réseau, adapter `QGuardWatch.export()` |
| Run KO sur la première attente après la connexion | identifiant `bankapp-poc-password` absent (valeurs restées `********`) ou synchronisation (QG-8043) | vérifier la ligne « patches » du rapport |
| « Compte de test indisponible » | la connexion échoue dans Q-Guard même après le setup : BankApp arrêté, setup en échec, ou connexion cassée pour une autre raison (le setup échoue alors aussi, le compte existant déjà) | lire dans le rapport les résultats des exécutions (ids des Test Runs Q-Guard) et les ouvrir dans Q-Guard |
| `EMAIL NOT SENT` / `Connection error sending email` | SMTP non configuré dans Jenkins | voir ci-dessous |
| Version ou export : délai de connexion dépassé (`HttpConnectTimeoutException`) | le poste force les hôtes `*.internal.q-leap.eu` vers des adresses du réseau du bureau (fichier hosts) et n'est pas au bureau | voir [POSTE-LOCAL.md](POSTE-LOCAL.md) § « Réseau : fichier hosts » |

### E-mail
**Configuré le 2026-12-17** (boîte d'envoi Microsoft 365 dédiée, SMTP AUTH activé par l'admin, valeurs dans
`qguard-watch.properties` appliquées par `jenkins-setup.groovy`). Pour mémoire :
**Manage Jenkins** > **System** > **Extended E-mail Notification** : serveur SMTP de la messagerie Q-Leap
(Microsoft 365 : `smtp.office365.com`, port 587, TLS) et un compte autorisé à envoyer, rangé dans les
identifiants Jenkins. Microsoft 365 limite l'authentification SMTP par mot de passe : selon le tenant, l'admin
doit activer « SMTP AUTH » pour la boîte d'envoi, ou créer une application Entra ID autorisée à envoyer.

### À venir
- Capture d'écran et HTML de la page en cas d'échec du script exporté (comme `BrowserRule` pour le POC).
- Injection du mot de passe pour les 6 autres formats (Robot : `--variable obfuscated_1:…`).
- Les 6 autres frameworks, sur le même modèle (point 4 du « Reste à faire »).

---

## Reste à faire (au 2026-12-17)

| # | Tâche | Qui | Détail |
|---|---|---|---|
| 1 | **Vérifier la run de 5 h 00 du 18/12** | Claude, le matin | page du job `qguard-version-watch` : un build vers 5 h 00 (déclenché par le planificateur), `SUCCESS`, « aucune nouvelle version » (sauf déploiement dans la nuit). Sinon : `Get-ScheduledTask -TaskName 'Jenkins POC'`, `jenkins-poc\jenkins.err.log` et les événements de veille / arrêt de Windows. Condition : PC **allumé ou en veille, branché**. Le 17/12 : pas de build, PC éteint (voir [POSTE-LOCAL.md](POSTE-LOCAL.md)) |
| 2 | ~~SMTP~~ | — | **fait le 2026-12-17** : boîte Microsoft 365 dédiée, SMTP AUTH activé, `jenkins-setup.groovy` relancé, build `FORCE` n°2 UNSTABLE (attendu), rapport reçu |
| 3 | **Certificat de TEST** | admin serveurs | servir la chaîne complète (`fullchain`, intermédiaire « GandiCert ») sur les hôtes `*.test.internal` ; DEV est correct. Ensuite, l'option `enableAIAcaIssuers` devient inutile |
| 4 | **Captures d'échec des scripts exportés** | Claude | capture d'écran et HTML de la page au moment de l'échec, dans le rapport (aujourd'hui : message et trace seulement) |
| 5 | ~~Valeurs masquées~~ | — | **fait le 2026-12-18** (D10) : injection depuis l'identifiant `bankapp-poc-password` ; ids fixes remplacés par la résolution de la version courante |
| 6 | **Révoquer le token API Jenkins** utilisé par Claude | Marc-Antoine | quand le pilotage par l'API n'est plus utile : http://localhost:8080/me/security, puis supprimer `jenkins-poc\claude-api.token` (voir [POSTE-LOCAL.md](POSTE-LOCAL.md)) |
| 7 | **Jenkins d'équipe** | plus tard | même job par `jenkins-setup.groovy` ; agent Linux (scripts `.sh`) |


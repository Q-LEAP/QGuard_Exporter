# Veille des versions Q-Guard (pipeline Jenkins)

| | |
|---|---|
| **But** | à chaque nouvelle version de Q-Guard sur DEV et TEST, vérifier que l'export Selenium Java d'un test case de référence fonctionne toujours, et envoyer un rapport détaillé |
| **Quand** | chaque jour à **5 h 00** ; rien n'est fait pour un environnement dont la version n'a pas changé |
| **Où** | Jenkins **local** (seul un Jenkins du réseau Q-Leap joint DEV et TEST) ; à migrer sur le Jenkins d'équipe |
| **Fichiers** | `qguard-watch/Jenkinsfile`, `qguard-watch/QGuardWatch.java`, `scripts/run-export.ps1` / `.sh` |
| **Décision** | D8 (`docs/DECISIONS.md`) |
| **État au 2026-12-16** | job `qguard-version-watch` en place sur le Jenkins local (lu depuis GitHub, planifié à 5 h 00) ; chaîne validée de bout en bout sur DEV (v1.18.6) et TEST (v1.18.5) ; runs des scripts exportés **en échec, attendu** (QG-8043) ; **e-mail non configuré** : voir « Reste à faire » en fin de page |

---

## Ce que fait une run

Pour chaque environnement de `QGUARD_ENVS` (par défaut `DEV,TEST`) :

| Étape | Détail | Si elle échoue |
|---|---|---|
| 1. Version | lue **sans connexion** dans le front : `index.html` → `main-*.js` → petit fichier JS qui contient `"vX.Y.Z"` (celui affiché en bas du menu latéral). Comparée à la dernière version vue | statut « version illisible », build **FAILURE** |
| — | version identique et `FORCE` décoché : **arrêt pour cet environnement**, pas d'e-mail | — |
| 2. Export | connexion `POST /auth/token/authenticate` (compte du trousseau), puis `GET /api/test-cases/exporter?ids=<id>&exportType=SELENIUM_JUNIT` (appel du bouton « Export » du front). Résultat : un zip contenant une classe Java | statut « export en échec » (message HTTP de Q-Guard), build **FAILURE** ; la version n'est pas mémorisée, la run est retentée la nuit suivante |
| 3. Préparation | la classe est copiée dans `src/test/java` ; **seule modification : Chrome en headless** (listée dans le rapport). Comparaison ligne à ligne avec l'export précédent du **même** environnement | statut « export inexploitable », build **FAILURE** |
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
| `QGUARD_DEV_TESTCASE` | `<id>` | ID du test case de référence (dernier nombre de l'URL `…/test-case/<id>`) |
| `QGUARD_TEST_URL` / `QGUARD_TEST_TESTCASE` | | idem pour TEST |
| `QGUARD_REPORT_TO` | adresse(s) e-mail | destinataires du rapport |
| `QGUARD_LOCAL_SOURCE` | dossier local | **job d'essai uniquement** ; à supprimer pour le job définitif |

Pour un nouvel environnement (par exemple `CLIENT2`) : ajouter `QGUARD_CLIENT2_URL`, `QGUARD_CLIENT2_TESTCASE`
et le nom dans `QGUARD_ENVS`.

### Identifiants
**Manage Jenkins** > **Credentials** > **System** > **Global** > **Add Credentials** :
type **Username with password**, ID **`qguard-account`**, le compte Q-Guard utilisé pour l'export
(il doit exister sur chaque environnement surveillé et voir le test case de référence).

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
- Tâche planifiée Windows **« Jenkins POC »** : lance `%USERPROFILE%\jenkins-poc\bin\start-jenkins.ps1` à
  l'ouverture de session et chaque jour à **4 h 45**, en **sortant le PC de veille**. Le script ne fait rien
  si Jenkins tourne déjà.
- Conditions : session ouverte (écran verrouillé possible), PC **en veille et branché** (les réveils
  programmés sont désactivés sur batterie), pas éteint.
- Vérifier : `Get-ScheduledTaskInfo -TaskName 'Jenkins POC'` (dernier résultat `0`, prochaine exécution).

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
| Export HTTP 404 `TEST_CASE_NOT_FOUND` | ID de test case absent (base réinitialisée ?) | corriger `QGUARD_<ENV>_TESTCASE` |
| Export HTTP 500 | bug d'export, par exemple commande de calcul (QG-8042) | le rapport contient le message de Q-Guard |
| Export HTTP 404 sur `/api/test-cases/exporter` | adresse d'export déplacée (la gateway doit disparaître, QG-7005) | relever le nouvel appel dans le code du front ou l'onglet Réseau, adapter `QGuardWatch.export()` |
| Run KO sur la première attente après la connexion | mot de passe exporté `********` (valeurs masquées) ou synchronisation (QG-8043) | attendu à ce jour ; voir le message et la console dans le rapport |
| `EMAIL NOT SENT` / `Connection error sending email` | SMTP non configuré dans Jenkins | voir ci-dessous |

### E-mail (à configurer)
**Manage Jenkins** > **System** > **Extended E-mail Notification** : serveur SMTP de la messagerie Q-Leap
(Microsoft 365 : `smtp.office365.com`, port 587, TLS) et un compte autorisé à envoyer, rangé dans les
identifiants Jenkins. Microsoft 365 limite l'authentification SMTP par mot de passe : selon le tenant, l'admin
doit activer « SMTP AUTH » pour la boîte d'envoi, ou créer une application Entra ID autorisée à envoyer.

### À venir
- Capture d'écran et HTML de la page en cas d'échec du script exporté (comme `BrowserRule` pour le POC).
- Injection des valeurs masquées (`obfuscated1`…) depuis le trousseau Jenkins, pour que la connexion réussisse.
- Les 6 autres frameworks, sur le même modèle (point 4 du « Reste à faire »).

---

## Reste à faire (au 2026-12-16 au soir)

| # | Tâche | Qui | Détail |
|---|---|---|---|
| 1 | **Vérifier la run de 5 h 00 du 17/12** | Claude, le matin | page du job `qguard-version-watch` : un build vers 5 h 00, `SUCCESS`, « aucune nouvelle version » (sauf déploiement dans la nuit). Sinon : `Get-ScheduledTaskInfo -TaskName 'Jenkins POC'` et `jenkins-poc\jenkins.err.log`. Condition : PC **en veille, branché**, session ouverte |
| 2 | **SMTP** | Marc-Antoine, puis Claude | choisir la boîte d'envoi Microsoft 365 ; faire activer **SMTP AUTH** pour elle par l'admin Microsoft 365 ; remplir `smtp.host=smtp.office365.com`, `smtp.username`, `smtp.password`, `smtp.from` dans `jenkins-poc\home\qguard-watch.properties` ; puis relancer `jenkins-setup.groovy` et un build `FORCE` pour recevoir le premier rapport. Si SMTP AUTH est refusé : Direct Send ou application Entra ID (Graph), voir « E-mail » plus haut |
| 3 | **Certificat de TEST** | admin serveurs | servir la chaîne complète (`fullchain`, intermédiaire « GandiCert ») sur les hôtes `*.test.internal` ; DEV est correct. Ensuite, l'option `enableAIAcaIssuers` devient inutile |
| 4 | **Captures d'échec des scripts exportés** | Claude | capture d'écran et HTML de la page au moment de l'échec, dans le rapport (aujourd'hui : message et trace seulement) |
| 5 | **Valeurs masquées** | à décider | DEV exporte le mot de passe en `********` : injecter `obfuscated1`, `obfuscated2`… depuis le trousseau Jenkins pour que la connexion réussisse, ou choisir un test case sans valeur masquée |
| 6 | **Révoquer le token API Jenkins** utilisé par Claude | Marc-Antoine | quand le pilotage par l'API n'est plus utile : http://localhost:8080/me/security |
| 7 | **Jenkins d'équipe** | plus tard | même job par `jenkins-setup.groovy` ; agent Linux (scripts `.sh`) |


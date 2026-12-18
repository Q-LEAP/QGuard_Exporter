# Poste local (Windows) : configuration et traçabilité

Tout ce qui est installé ou réglé **sur le poste de développement** pour le POC et le Jenkins local, hors
dépôt. Chaque élément est noté ici **au moment où il est créé** : où il est, à quoi il sert, comment le
vérifier ou le défaire. **Jamais de valeur secrète dans cette page** (le dépôt est public, D4).

Chemins : `%USERPROFILE%` = dossier de l'utilisateur Windows.

## Jenkins local, toujours démarré

| Élément | Détail |
|---|---|
| Tâche planifiée | **« Jenkins POC »**, réenregistrée le 2026-12-17 par `%USERPROFILE%\jenkins-poc\bin\install-jenkins-task.ps1` (à lancer en admin) |
| Déclencheurs | démarrage de Windows, ouverture de session, sortie de veille (événement `Power-Troubleshooter` 1), chaque jour à **4 h 45** (réveille le PC) ; une seule instance : les déclenchements suivants sont ignorés si Jenkins tourne |
| Compte | l'utilisateur, **sans session ouverte** (S4U, aucun mot de passe stocké), sans droits admin : Jenkins tourne en session 0 et survit à la fermeture de session. Chrome headless y fonctionne (build n°2 du 2026-12-17) |
| Durée | **sans limite** ; la tâche reste « En cours » tant que Jenkins tourne |
| Plantage | Jenkins relancé toutes les minutes, 10 fois au plus |
| Démarrage | `jenkins-poc\bin\start-jenkins.ps1` : Jenkins au premier plan (le script attend sa fin) ; ne fait rien si le port 8080 écoute déjà ; garde l'ancien journal d'erreurs en `jenkins.err.previous.log` |
| Arrêt | **seulement à l'arrêt du PC ou sur demande explicite** : `jenkins-poc\bin\stop-jenkins.ps1` (arrête la tâche, puis le processus Java). Relance : `Start-ScheduledTask -TaskName 'Jenkins POC'` |
| Vérifier | `Get-ScheduledTask -TaskName 'Jenkins POC'` (état `Running`) ; `Get-ScheduledTaskInfo -TaskName 'Jenkins POC'` ; http://localhost:8080 |

Limites :
- **PC éteint = rien ne tourne** : le réveil de 4 h 45 sort le PC de **veille**, pas de l'arrêt. Le 2026-12-17,
  la run de 5 h 00 n'a pas eu lieu : PC éteint la veille à 16 h 34, rallumé à 9 h 38. Jenkins ne rattrape pas
  une exécution planifiée manquée.
- **Démarrage rapide de Windows actif** (`HiberbootEnabled=1`) : « Arrêter » est une hibernation, le
  déclencheur « démarrage » peut ne pas jouer ; l'ouverture de session et la sortie de veille prennent le relais.

## Accès à l'API Jenkins (pilotage par Claude)

| Élément | Détail |
|---|---|
| Fichier | `%USERPROFILE%\jenkins-poc\claude-api.token` (créé le 2026-12-16, déplacé ici le 2026-12-17 depuis un dossier temporaire) |
| Format | une ligne `<utilisateur Jenkins>:<token API>`, sans espace en début de ligne, sans retour à la ligne superflu, extension `.token` seule |
| Usage | `curl -u "$(cat …/claude-api.token)" http://localhost:8080/...` : lancer un build, lire un résultat, appliquer `jenkins-setup.groovy` par `/scriptText`. La valeur n'est jamais affichée |
| Vérifier | `http://localhost:8080/whoAmI/api/json` avec ce fichier : `"authenticated":true` |
| Révoquer | http://localhost:8080/me/security (supprimer le token), puis supprimer le fichier |

## Compte fictif BankApp du PoC Exporter

| Élément | Détail |
|---|---|
| Fichier | `%USERPROFILE%\jenkins-poc\bankapp-poc-exporter-test-account.txt` (créé le 2026-12-18 par l'agent Q-Guard, copié ici depuis un dossier temporaire) |
| Contenu | identifiant et mot de passe du compte fictif `poc_exporter` créé sur BankApp DEV et TEST (application de démo, pas un vrai compte). La valeur n'est jamais affichée |
| Usage | test cases Q-Guard du dossier « DO NOT TOUCH PoC Exporter » (DEV 1004 / 1006, TEST 3011 / 3013, step #3) ; injecté dans les scripts exportés par la veille, où le mot de passe sort masqué `********` : copié le 2026-12-18 dans `qguard-watch.properties` (clé `bankapp.password`), d'où `jenkins-setup.groovy` crée l'identifiant Jenkins **`bankapp-poc-password`** (Secret text) |
| Si BankApp est réinitialisé | (base vidée à chaque redéploiement complet) **automatique dans la veille** : la connexion (DEV 1004 / TEST 3011) est exécutée dans Q-Guard avant l'export ; si elle échoue, le test case « PoC Exporter - BankApp setup compte » (DEV 1007 / TEST 3014) recrée le compte et termine l'onboarding. À la main : même ordre dans Q-Guard. Le setup a été validé une fois par un clone CHECK (runs 1731 DEV, 17892 TEST), supprimé ensuite |

## Valeurs de la veille des versions

`%USERPROFILE%\jenkins-poc\home\qguard-watch.properties` : URL et test case par environnement, compte Q-Guard,
destinataires, SMTP. Appliqué à Jenkins par `qguard-watch/jenkins-setup.groovy` (voir
[QGUARD-WATCH.md](QGUARD-WATCH.md)). **SMTP configuré le 2026-12-17** : boîte d'envoi Microsoft 365 dédiée,
SMTP AUTH activé, `smtp.office365.com:587` TLS ; premier rapport reçu (build n°2).

## Réseau : fichier hosts

`C:\Windows\System32\drivers\etc\hosts` contenait 12 entrées qui forçaient les hôtes Q-Guard, Shop demo et Bank
demo (`*.internal.q-leap.eu`) vers les adresses du **réseau du bureau**. Hors du
bureau, DEV et TEST étaient injoignables (délai dépassé). Le 2026-12-17, ces lignes ont été **commentées**
(préfixe `# (office LAN only, disabled 2026-12-17)`) : le poste passe par le DNS public, DEV et TEST répondent
d'ailleurs. Sauvegarde : `hosts.bak-2026-12-17` dans le même dossier. Si l'adresse publique ne répond pas
depuis le bureau, décommenter ces lignes (droits admin).

## Accès à distance

| Élément | Détail |
|---|---|
| Chrome Remote Desktop | installé le 2026-12-17 (hôte signé Google LLC), service Windows `chromoting` en démarrage **automatique**, relancé en cas d'échec ; poste associé au compte Google de l'utilisateur, accès par code PIN. Connexions sortantes seulement |
| Claude Code Remote Control | **non disponible** : désactivé par la politique de l'organisation Claude (`allow_remote_control: false`) ; abandonné |
| Vérifier | `Get-Service chromoting` (Running, Automatic) ; le poste apparaît sur https://remotedesktop.google.com/access |
| Désinstaller | Paramètres Windows > Applications > « Chrome Remote Desktop Host » |

## Alimentation

| Réglage | Secteur | Batterie |
|---|---|---|
| Mise en veille automatique | jamais | jamais |
| Fermeture du couvercle | **ne rien faire** (réglé le 2026-12-17) | mise en veille |

Ces réglages valent pour le mode d'alimentation actif (« Utilisation normale »). Vérifier :
`powercfg /qh SCHEME_CURRENT SUB_BUTTONS LIDACTION`.

## Exports Q-Guard de travail

`QGuard exports\exports\<date>-tc<id>\` (à côté du dépôt, **hors dépôt**, D4) : un zip par framework et son
extraction. Le 2026-12-17 : TC 755 BankDemo sur DEV v1.18.6, 7 frameworks.

# Procédure : protéger la branche `main` sur GitHub

| | |
|---|---|
| **Dépôt** | `Q-LEAP/QGuard_Exporter` |
| **Décision** | D6 (GitHub source de référence : PR obligatoire, checks verts) |
| **Statut** | réglages décidés le 2026-12-16 ; **à présenter au PO et au CTO**, puis à appliquer par un admin du dépôt |
| **Durée** | 15 min, plus une PR de test |
| **Réversible** | oui : désactiver le ruleset (étape 6) |

Une fois en place, plus personne ne pousse directement sur `main`. Toute modification passe par une
branche et une pull request (PR), avec la CI verte sur les 3 systèmes. La relecture est faite par
le responsable du projet ou un développeur, sans approbation bloquante.
Le miroir vers Bitbucket et Jenkins continuent de suivre `main` sans changement.

---

## Réglages décidés

| Question | Décision | Conséquence |
|---|---|---|
| Qui a le droit d'écriture | **retenu** : tout utilisateur ayant le droit d'écriture sur le dépôt, **géré par l'admin** | l'admin ajoute ou retire les personnes ; les autres contribuent par un fork et une PR |
| Passage par une PR | **retenu** : **toute** modification de `main` passe par une PR | plus aucun push direct sur `main`, pour personne |
| Contournement (bypass) | **retenu** : **aucun** | aucune exception, admins compris ; en urgence, un admin désactive le ruleset puis le réactive (étape 6), ce qui reste tracé |
| Checks obligatoires | **retenu** : CI verte sur les 3 systèmes, `ubuntu-latest`, `windows-latest`, `macos-15-intel` | une PR ne fusionne que si le test passe sur les 3 systèmes ; Apple Silicon (`macos-15`) n'est pas exigé, faute de runner |
| Branche à jour avant fusion | proposé : **oui** (va avec la CI obligatoire) | la CI a validé exactement ce qui arrive sur `main` ; il faut parfois cliquer sur **Update branch** |
| Nombre de relectures (approbations exigées avant fusion) | **retenu : 0** | PR et CI verte obligatoires ; l'auteur peut fusionner lui-même. La relecture se fait sans bloquer (responsable du projet ou un développeur). Passer à 1 plus tard demandera au moins 2 personnes ayant le droit d'écriture |

---

## Étape 1 – Prérequis : lancer la CI sur les PR

> **Depuis D9 (2026-12-17)**, la CI ne se lance que pour les changements qui touchent la run (filtre `paths`
> de `poc.yml`). Une PR qui ne modifie que de la documentation n'aurait donc **jamais** les checks exigés et
> resterait bloquée. Avant d'appliquer la protection, choisir : retirer le filtre `paths` de `pull_request`
> (la CI tourne sur toutes les PR, pas sur les push de documentation), ou ajouter un job léger qui répond
> « vert » sous le même nom quand rien ne touche la run.

**Pourquoi** : le workflow `.github/workflows/poc.yml` ne se déclenche aujourd'hui que sur un push
sur `main` et à la main. Sans déclenchement sur les PR, les checks exigés n'arriveraient jamais et
**aucune PR ne pourrait être fusionnée**.

Dans `poc.yml`, ajouter `pull_request` au bloc `on:` :

```yaml
on:
  workflow_dispatch:
    # (inchangé)
  push:
    branches: [main]
  pull_request:
    branches: [main]
```

Le workflow de miroir (`mirror-bitbucket.yml`) ne change pas : il ne tourne que sur un push sur
`main`. Pour une PR :

| Étape de la PR | Effet sur `main` | Miroir vers Bitbucket |
|---|---|---|
| ouverture, nouveaux commits | aucun (commits sur la branche de la PR) | non (seule la CI tourne) |
| approbation | aucun (simple avis) | non |
| **fusion** (**Merge**) | commit de fusion ajouté à `main` = un push | **oui**, automatiquement |

Bitbucket ne reçoit donc que ce qui est réellement fusionné dans `main`.

**État** : fait le 2026-12-16.

**Vérification** : ouvrir une PR de test. Les 3 jobs `ubuntu-latest`,
`windows-latest` et `macos-15-intel` doivent apparaître et passer dans l'onglet **Checks** de la PR.
**Ne passer à l'étape 2 qu'une fois ces 3 checks verts au moins une fois** : GitHub ne propose
dans la liste que des checks qu'il a déjà vus.

## Étape 2 – Limiter les actions autorisées

GitHub > dépôt > **Settings** > **Actions** > **General** :

| Réglage | Valeur |
|---|---|
| Actions permissions | **Allow Q-LEAP, and select non-Q-LEAP, actions and reusable workflows**, avec **Allow actions created by GitHub** coché |
| Workflow permissions | **Read repository contents and packages permissions** |
| Allow GitHub Actions to create and approve pull requests | **décoché** |

Le projet n'utilise que des actions de GitHub (`actions/checkout`, `actions/setup-java`,
`actions/upload-artifact`) : rien d'autre à autoriser.

## Étape 3 – Créer la règle de protection (ruleset)

GitHub > dépôt > **Settings** > **Rules** > **Rulesets** > **New ruleset** > **New branch ruleset** :

| Champ | Valeur |
|---|---|
| Ruleset name | `main protection` |
| Enforcement status | **Active** |
| Bypass list | vide |
| Target branches | **Add target** > **Include default branch** |
| Restrict deletions | coché |
| Block force pushes | coché |
| Require a pull request before merging | coché : **Required approvals = 0**, **Require conversation resolution before merging** (un commentaire de relecture doit être résolu avant la fusion) |
| Require status checks to pass | coché : **Require branches to be up to date before merging** ; **Add checks** : `ubuntu-latest`, `windows-latest`, `macos-15-intel` (source : **GitHub Actions**) |

Puis **Create**.

### Variante en ligne de commande (admin du dépôt, `gh` connecté)

Même règle, en un appel. `15368` est l'identifiant de l'application GitHub Actions : seuls ses
résultats comptent pour les checks.

```sh
gh api -X POST repos/Q-LEAP/QGuard_Exporter/rulesets --input - <<'EOF'
{
  "name": "main protection",
  "target": "branch",
  "enforcement": "active",
  "bypass_actors": [],
  "conditions": { "ref_name": { "include": ["~DEFAULT_BRANCH"], "exclude": [] } },
  "rules": [
    { "type": "deletion" },
    { "type": "non_fast_forward" },
    { "type": "pull_request", "parameters": {
        "required_approving_review_count": 0,
        "dismiss_stale_reviews_on_push": false,
        "require_code_owner_review": false,
        "require_last_push_approval": false,
        "required_review_thread_resolution": true } },
    { "type": "required_status_checks", "parameters": {
        "strict_required_status_checks_policy": true,
        "required_status_checks": [
          { "context": "ubuntu-latest",  "integration_id": 15368 },
          { "context": "windows-latest", "integration_id": 15368 },
          { "context": "macos-15-intel", "integration_id": 15368 } ] } }
  ]
}
EOF
```

## Étape 4 – Vérifier

| Test | Commande ou action | Résultat attendu |
|---|---|---|
| La règle existe | `gh api repos/Q-LEAP/QGuard_Exporter/rulesets` | un ruleset `main protection`, `"enforcement": "active"` |
| Push direct refusé | un commit de test sur `main`, puis `git push origin main` | refus : `GH013: Repository rule violations found` (annuler ensuite le commit local avec `git reset --hard origin/main`) |
| Une PR passe | branche de test, puis PR | bouton **Merge** actif seulement une fois les 3 checks verts |
| Le miroir suit | après la fusion : onglet **Actions** > **Mirror to Bitbucket** | run verte, `main` Bitbucket au commit de fusion |

## Étape 5 – Mettre à jour la documentation (dans une PR)

- `docs/DECISIONS.md` : D6, protection en place (date, réglages retenus).
- `CHANGELOG.md` : entrée datée.
- `CLAUDE.md`, section Git : remplacer « Quand la protection de `main` sera en place, passer par
  une branche et une PR » par la règle effective ; retirer le point 1 du « Reste à faire ».

## Étape 6 – Retour arrière ou urgence

GitHub > **Settings** > **Rules** > **Rulesets** > `main protection` > **Enforcement status** :
**Disabled**, puis **Save changes**. La règle est conservée et se réactive de la même façon.

En ligne de commande : `gh api repos/Q-LEAP/QGuard_Exporter/rulesets` donne l'`id`, puis
`gh api -X PUT repos/Q-LEAP/QGuard_Exporter/rulesets/<id> -f enforcement=disabled`.

---

## Nouveau mode de travail pour un développeur

```sh
git switch -c feature/ma-modif          # une branche par changement
# ... modifications, puis run locale : scripts/run.* doit sortir en 0
git push -u origin feature/ma-modif
gh pr create --base main --fill         # la CI se lance sur la PR
# 3 checks verts (relecture conseillée), puis fusion : bouton Merge ou gh pr merge
```

Après la fusion, `main` est recopiée automatiquement sur Bitbucket.

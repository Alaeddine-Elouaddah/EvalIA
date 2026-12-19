# EvalIA • ENSIASD

Plateforme d’évaluation en ligne pour préparer, publier et corriger des QCM. Un enseignant peut rédiger les questions, les importer ou les générer avec Gemini depuis un PDF. L’étudiant rejoint l’épreuve par lien, QR ou code, puis consulte les résultats selon les règles de publication.

**Branche de travail** `amine` · [Installation](#installation-sous-windows) · [Premier examen](#premier-examen) · [Tests](tests/README.md) · [Passation](#passation)

## Architecture

| Composant | Technologies et emplacement |
| --- | --- |
| Interface | React, TypeScript, Vite, Tailwind CSS dans [frontend/src](frontend/src) |
| API | Java 21, Jakarta EE 10, JAX-RS, JDBC et JWT dans [evalia](src/main/java/ma/ensiasd/evalia) |
| Stockage | PostgreSQL 17 et [schéma SQL](schema.sql) |
| Génération | Extraction PDFBox et appels Gemini côté serveur dans [ai](src/main/java/ma/ensiasd/evalia/ai) |
| Déploiement | WildFly 41 EE 10, API sous `/evalia/api`, interface à la racine ou via Vite; [Render](deployment/RENDER.md) |

## Installation sous Windows

Utiliser PowerShell avec Git, JDK 21, Maven 3.9, PostgreSQL 17, Node.js 22.14 et npm. Décompresser WildFly EE 10 dans un dossier dédié. Adapter les chemins à la machine. Les commandes partent de la racine du dépôt.

### 1. Récupérer le code et installer les dépendances

```powershell
git clone --branch amine https://github.com/Alaeddine-Elouaddah/EvalIA.git
Set-Location EvalIA
$env:JBOSS_HOME = 'C:\dev\wildfly-ee-10-41.0.1.Final'
$env:Path = "C:\Program Files\PostgreSQL\17\bin;$env:Path"
java -version
mvn -version
node -v
psql --version
npm.cmd --prefix frontend ci
```

Vérifier que Maven utilise bien Java 21 et que `$env:JBOSS_HOME\bin\standalone.bat` existe.

### 2. Créer une base locale

Sur une installation neuve, créer un rôle PostgreSQL dédié et saisir son mot de passe à l’invite. Le service PostgreSQL doit être démarré.

```powershell
createuser -h 127.0.0.1 -U postgres -P evalia_app
createdb -h 127.0.0.1 -U postgres -O evalia_app -E UTF8 evalia
psql -h 127.0.0.1 -U evalia_app -d evalia -v ON_ERROR_STOP=1 -f schema.sql
```

Pour une base existante, ignorer les commandes de création. Faire une sauvegarde hors du dépôt avant d’appliquer le schéma avec le propriétaire des tables. Le serveur initialise aussi les colonnes manquantes au démarrage.

### 3. Configurer le serveur dans le même terminal

Les variables suivantes sont transmises au processus WildFly. Les secrets sont saisis sans affichage et ne figurent pas dans l’historique des commandes.

```powershell
function Read-EvaliaSecret([string]$Prompt) {
    $value = Read-Host $Prompt -AsSecureString
    return [System.Net.NetworkCredential]::new('', $value).Password
}

$env:DB_URL = 'jdbc:postgresql://127.0.0.1:5432/evalia'
$env:DB_USER = 'evalia_app'
$env:DB_PASSWORD = Read-EvaliaSecret 'Mot de passe du rôle evalia_app'

$bytes = New-Object byte[] 64
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)

# Facultatif pour les examens manuels
$env:AI_API_KEY = Read-EvaliaSecret 'Clé Gemini'
```

- Créer sa propre clé dans [Google AI Studio](https://aistudio.google.com/api-keys). Sans clé, ignorer la dernière ligne. Les examens manuels restent utilisables.
- Le serveur accepte aussi `GEMINI_API_KEY` ou un fichier privé désigné par `EVALIA_ENV_FILE` pour les paramètres IA. Ce chemin ne configure pas PostgreSQL. `AI_MODEL` permet de sélectionner explicitement un modèle. Avec la configuration par défaut, une erreur temporaire peut déclencher un second appel Gemini.
- La commande ci-dessus génère une nouvelle clé JWT par session de configuration. Pour conserver les connexions entre redémarrages, réutiliser une clé aléatoire stable dans un gestionnaire de secrets. Sans `JWT_SECRET`, le serveur génère une clé éphémère.
- Ne jamais mettre un secret dans une variable `VITE_*`. Ne pas envoyer de documents confidentiels à Gemini sans autorisation.

### 4. Compiler et démarrer

**Mode développement** — laisser le premier terminal ouvert pour WildFly.

```powershell
mvn package
Copy-Item target/evalia.war "$env:JBOSS_HOME\standalone\deployments" -Force
& "$env:JBOSS_HOME\bin\standalone.bat" -c standalone.xml -b 127.0.0.1
```

Dans un deuxième terminal, depuis la racine du projet, attendre que WildFly ait déployé l’API puis exécuter les commandes suivantes.

```powershell
.\test_script.ps1
npm.cmd --prefix frontend run dev -- --host 127.0.0.1
```

Ouvrir [EvalIA sur Vite](http://127.0.0.1:5173). Si le port est occupé, utiliser l’URL affichée par Vite. Le [proxy Vite](frontend/vite.config.ts) transmet les requêtes `/evalia` à WildFly sur le port 8080. Le script de contrôle lit uniquement [le point de contrôle API](http://127.0.0.1:8080/evalia/api/ping).

**Mode démonstration** — pour servir aussi React via WildFly, exécuter ces commandes après `mvn package` et avant le lancement du serveur dans le terminal configuré.

```powershell
.\deployment\build-ui.ps1
Copy-Item target/evalia-ui.war "$env:JBOSS_HOME\standalone\deployments" -Force
```

Conserver aussi `evalia.war`. Ouvrir [EvalIA sur WildFly](http://127.0.0.1:8080/). Vite n’est plus nécessaire. Le second WAR utilise le contexte racine `/` et prend en charge les liens directs `/teacher/*` et `/student/*`. Vérifier qu’aucune autre application n’occupe ce contexte.

## Premier examen

1. Créer deux comptes depuis l’interface. L’inscription publique crée uniquement des étudiants.
2. Sur la base locale de développement, ouvrir `psql -h 127.0.0.1 -U evalia_app -d evalia`. Remplacer l’adresse ci-dessous par celle du compte de test destiné au professeur. Vérifier qu’une seule ligne est retournée.

```sql
UPDATE evalia_users SET role = 'TEACHER'
WHERE email = 'prof@example.org' AND role = 'STUDENT'
RETURNING id, role;
```

3. Déconnecter puis reconnecter le professeur pour actualiser son rôle. Ouvrir **Étudiants** et affecter le second compte à une filière.
4. Choisir **Créer un examen**, renseigner une ouverture passée, la même filière et le barème. Pour tester Gemini, sélectionner **Générer avec l’IA**, importer un PDF contenant du texte, relire les réponses puis cliquer sur **Ajouter à l’examen**.
5. Publier et copier le lien. L’ouvrir dans un profil de navigateur séparé pour l’étudiant. Les onglets d’un même profil partagent leur session.
6. Remettre la copie et comparer les notes. Avec deux questions à 3 et 1 points, seule la première correcte donne 75 % et 15/20.

## Dépannage

| Symptôme | Vérification |
| --- | --- |
| API inaccessible | Vérifier le port 8080, le marqueur `evalia.war.deployed` et `standalone/log/server.log`. |
| Connexion PostgreSQL refusée | Vérifier le rôle, la base et les variables du terminal ayant lancé WildFly. Redémarrer après changement de configuration. |
| Examen introuvable | Contrôler l’affectation chez cet enseignant, la période d’ouverture en heure du Maroc, le code et l’activation. |
| Gemini indisponible | Vérifier la clé côté serveur, le quota, le modèle et la présence de texte sélectionnable dans le PDF. |
| QR inaccessible sur téléphone | Les commandes de ce guide écoutent uniquement en local. Prévoir une origine HTTPS accessible aux téléphones. L’interface utilise son origine ou `VITE_PUBLIC_URL` défini avant la compilation. |

## Passation

- **Contrôles rapides** — `npm.cmd --prefix frontend run lint`, `npm.cmd --prefix frontend run build`, `mvn package` et `node --experimental-strip-types tests/examFiles.mjs`.
- **Régression complète** — suivre le [guide des tests](tests/README.md). Utiliser impérativement une base jetable dédiée aux scénarios qui créent des comptes et modifient des examens.
- **Résultats historiques** — [audit des QCM](AUDIT-QCM.md) et [validation du parcours Gemini](VALIDATION-GEMINI-QCM.md).
- **Travaux restants** — hébergement HTTPS, validation du QR sur téléphone physique, tests de charge simultanée et revue des accès avant ouverture publique.

# Tests de régression EvalIA

Ces tests écrivent dans une base PostgreSQL jetable, créent quatre comptes par API et un par navigateur, attribuent deux rôles enseignants, simulent une échéance passée et archivent des examens. Utiliser une instance WildFly de test réservée à cette base. Le contrôle de la base vide concerne psql et ne garantit pas à lui seul que le WAR pointe vers la bonne instance.

## Préparation

- Utiliser Java 21, Maven, PostgreSQL 17 avec psql, WildFly 41, Node 22, Chrome et le module Playwright disponible dans le chemin de résolution Node.
- Depuis la racine, construire le WAR avec `mvn package` et le frontend avec `npm --prefix frontend run build`, après installation des dépendances.
- Créer un cluster temporaire dédié en écoute sur 127.0.0.1 port 55489, puis une base vide et un utilisateur audit. Définir PGHOST=127.0.0.1, PGPORT=55489, PGUSER=audit et PGDATABASE avec le nom de cette base. Charger `psql -v ON_ERROR_STOP=1 -f schema.sql`.
- Démarrer le WAR evalia.war sur une instance WildFly isolée, port HTTP 18890. Définir DB_URL, DB_USER et DB_PASSWORD sur le serveur pour joindre exactement cette même base. Exclure AI_API_KEY de l’environnement et du fichier .env de ce serveur. Le test sans clé attend un statut 503 pour un PDF valide.
- Dans un répertoire temporaire, réunir les deux fichiers .cjs, le fichier test_exam.json de la racine et le répertoire frontend/dist sous le nom dist. Définir EVALIA_MODULES avec le chemin absolu de frontend/node_modules pour le décodage des QR et la lecture des fichiers Excel. Utiliser un répertoire temporaire vide, car les téléchargements y sont enregistrés avec des noms fixes. Pour les tests de partage, ne pas redéfinir VITE_PUBLIC_URL à la compilation. Définir EVALIA_TEST_NO_AI=1 uniquement si le serveur de test ne possède aucune clé. Lancer `node regression.cjs` depuis ce répertoire. Le script lance Chrome, utilise les fichiers compilés et envoie les requêtes HTTP directement au WAR. Le premier échec interrompt la suite avec un code non nul.
- Arrêter les deux instances de test après le passage. Repartir d’une base vide pour chaque exécution.

## Fichiers et impressions

Depuis la racine, exécuter `node --experimental-strip-types tests/examFiles.mjs` avec Node 22.14. Les contrôles couvrent les décimales françaises, les choix multiples et 17 cas invalides.

Après le parcours Chrome, copier tests/CheckPapers.java dans le répertoire temporaire contenant sujet.pdf, corrige.pdf et long.pdf. Y exécuter `java -cp "CHEMIN_DU_PROJET/target/evalia/WEB-INF/lib/*" CheckPapers.java` en remplaçant CHEMIN_DU_PROJET par la racine de la compilation Maven. Le test lit les PDF avec PDFBox et vérifie les pieds de page, la dernière question et la confidentialité des réponses.

## Contrat Gemini hors ligne

Après compilation, placer target/classes et les JAR jakarta.json-api, parsson, jakarta.ws.rs-api et jakarta.enterprise.cdi-api de WildFly dans CLASSPATH. Compiler `javac -encoding UTF-8 -d target/test-classes tests/GeminiContract.java`. Ajouter target/test-classes au CLASSPATH et exécuter `java ma.ensiasd.evalia.ai.GeminiContract`.

Le test vérifie les paramètres du prompt et la validation de réponses JSON construites dans le test. Il ne contacte aucun fournisseur et ne certifie pas la qualité des questions produites par Gemini.

## Filières, statistiques et Gemini

Le test vérifie les restrictions de consultation, de démarrage et de remise après révocation. Les compteurs et la moyenne sont recalculés depuis PostgreSQL, comparés à l’API puis aux valeurs affichées dans Chrome.

Pour le test distant uniquement, retirer EVALIA_TEST_NO_AI, définir EVALIA_TEST_GEMINI=1 pour Node et fournir AI_API_KEY au processus WildFly. Ce scénario envoie un cours synthétique sur les nombres premiers à Gemini et peut consommer du quota. Il demande deux questions en anglais, valide les réponses multiples puis enregistre, relit et archive un brouillon. Aucune clé ne doit être ajoutée au dépôt.

## Configuration serveur Gemini

Le serveur lit AI_API_KEY puis GEMINI_API_KEY. Pour chaque nom, il consulte en priorité la variable du processus WildFly, puis le fichier désigné par EVALIA_ENV_FILE ou, par défaut, .env dans le répertoire de lancement de WildFly. Un fichier .env dans le dossier du projet n’est donc pas automatiquement chargé quand le serveur est lancé ailleurs.

Pour une démo locale, ouvrir un terminal PowerShell 7 dédié dans le répertoire bin de WildFly et utiliser une saisie masquée. Conserver les variables de connexion PostgreSQL déjà requises par l’application.

```powershell
$env:AI_API_KEY = Read-Host 'Clé Gemini' -MaskInput
try {
    if ([string]::IsNullOrWhiteSpace($env:AI_API_KEY)) { throw 'Clé manquante' }
    & .\standalone.bat
} finally {
    Remove-Item Env:AI_API_KEY -ErrorAction SilentlyContinue
}
```

Utiliser un terminal neuf. Cette commande ne stocke pas la clé dans le dépôt ni dans l’historique des commandes. Si WildFly est démarré par un autre lanceur, fournir la variable à ce processus au lieu de démarrer un deuxième serveur. Aucune clé ne doit être placée dans une variable VITE_ ou dans le code du navigateur. Une configuration par fichier exige un emplacement hors du dépôt et de la synchronisation cloud, avec lecture réservée au compte de service.

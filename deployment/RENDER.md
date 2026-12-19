# Déployer EvalIA sur Render

Le Blueprint `render.yaml` crée un service web Docker et une base Render PostgreSQL. Le conteneur construit le WAR Jakarta EE, compile l'interface React dans un second WAR servi à la racine, puis démarre WildFly sur le port Render (`PORT`, par défaut `10000`). L'API répond au contrôle de santé `/evalia/api/ping`.

## Préparer le déploiement

1. Revoir les changements locaux, les committer, puis pousser `amine` vers GitHub. Ils ne sont pas inclus sur Render tant qu'ils ne sont pas poussés.
2. Avant la création, choisir une région et un plan adaptés, puis les définir explicitement dans `render.yaml` pour le service et la base. Ils doivent partager la même région. Sans `region`, Render utilise `oregon`; sans plan de service, Render choisit `0.5c-512mb`. Vérifier les coûts et les limites de rétention/sauvegarde affichés par Render, surtout pour PostgreSQL.
3. Dans Render, connecter le dépôt GitHub, choisir **New > Blueprint**, sélectionner la branche `amine` et vérifier que le fichier Blueprint est `render.yaml`. Vérifier une dernière fois les ressources et leur prix avant de confirmer.
4. Render relie `DATABASE_URL` à la chaîne de connexion interne de `evalia-db` et génère `JWT_SECRET`. Saisir `AI_API_KEY` dans le Dashboard si la génération Gemini est souhaitée; cette clé reste facultative.
5. Attendre la fin du build et le contrôle de santé vert. Ouvrir l'URL `onrender.com` du service. Vérifier `https://<service>.onrender.com/evalia/api/ping` (réponse `EvalIA OK`) puis ouvrir la page d'accueil.
6. Créer un compte avec l'adresse destinée au professeur, puis promouvoir uniquement ce compte via une connexion administrative à la base Render. Vérifier qu'une seule ligne est retournée :

   ```sql
   UPDATE evalia_users SET role = 'TEACHER'
   WHERE email = 'prof@example.org' AND role = 'STUDENT'
   RETURNING id, role;
   ```

7. Se reconnecter avec le compte professeur; vérifier la création, la publication et la passation d'un examen depuis un autre compte étudiant. Tester aussi les QR codes depuis un téléphone.
8. Avant l'ouverture publique, configurer le domaine personnalisé si nécessaire, vérifier HTTPS, les sauvegardes et la rétention PostgreSQL, et surveiller les journaux du service et les coûts.

## Configuration et données

| Variable | Configuration | Usage |
| --- | --- | --- |
| `DATABASE_URL` | Fournie par la base du Blueprint | URI PostgreSQL privée; le serveur la convertit en URL JDBC et en extrait l'utilisateur et le mot de passe si `DB_URL`, `DB_USER` ou `DB_PASSWORD` ne sont pas définis. |
| `JWT_SECRET` | Générée par Render | Clé persistante pour signer les sessions entre redémarrages et déploiements. |
| `AI_API_KEY` | À saisir dans le Dashboard (facultative) | Clé Gemini; ne jamais la préfixer par `VITE_` ni la placer dans le dépôt. |
| `AI_MODEL` | Facultative | Remplacement du modèle Gemini par défaut. |
| `PORT` | Défini par Render | Port HTTP transmis à WildFly. |

Au premier démarrage, l'application crée ou complète son schéma PostgreSQL. Les changements de schéma sont additifs, mais prendre une sauvegarde avant toute migration de données existantes. Ne pas employer une base jetable pour les examens réels. Configurez les sauvegardes et la rétention de la base selon les exigences du projet.

## Redéploiement et diagnostic

- Les nouveaux commits poussés sur `amine` déclenchent un déploiement automatique.
- Contrôler les logs de build, les logs du service, puis l'état du health check si le déploiement échoue.
- Une erreur de connexion à PostgreSQL indique généralement une URL, une région ou un service de base incorrect; utiliser la connexion interne créée par le Blueprint.
- Une erreur de connexion ou d'authentification Gemini se diagnostique séparément de l'API; les examens manuels restent disponibles sans `AI_API_KEY`.
- Vérifier le domaine HTTPS public et la passation depuis un téléphone avant d'imprimer ou de partager les QR codes.

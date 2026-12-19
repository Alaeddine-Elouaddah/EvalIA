# EvalIA — audit de livraison des QCM

## Périmètre

Le contrôle porte sur le code de l’espace de travail. La compilation a été réalisée sur une copie du serveur et dans un dossier de sortie distinct pour le navigateur. Les essais utilisent Chrome, WildFly 41, Java 21 et PostgreSQL 17 sur des instances locales réservées aux tests. Aucun compte réel ni examen universitaire n’a servi aux essais. Aucun déploiement sur l’instance habituelle.

## Utilisation

- Dans **Mes examens**, ouvrir **Importer un QCM**, télécharger un modèle, le remplir et contrôler l’aperçu avant de choisir **Importer en brouillon**. L’import crée une nouvelle évaluation. Définir l’audience, les horaires et les modalités de publication avant de la diffuser.
- À l’étape finale de création, ouvrir **Paramètres avancés**. Les dates sont exprimées à l’heure du Maroc. Un nombre de tentatives vide conserve le fonctionnement sans limite. La fermeture écourte la durée individuelle si elle intervient avant la fin du chronomètre.
- Après publication ou dans **Voir**, copier le lien ou télécharger le QR. Un lien par code préremplit la saisie. Un lien direct ouvre l’aperçu après identification. Le bouton de démarrage lance le chronomètre. Si un code est régénéré, remplacer aussi le lien et le QR distribués.
- Dans **Voir**, choisir **PDF sujet** ou **Imprimer sujet** pour les étudiants. Réserver le corrigé et les fichiers CSV, XLSX et JSON à l’enseignant. Dans **Résultats**, les notes exportées correspondent à la sélection affichée.

## Résultats

| Fonctionnalité | État | Vérification | Point à surveiller | Priorité |
| --- | --- | --- | --- | --- |
| Accès par lien et QR | ✅ | QR décodés à partir des pixels, copie du lien contrôlée, PNG téléchargé, connexion depuis le lien par code et ouverture du lien direct | Une adresse locale ne fonctionne que sur la machine qui héberge l’application | Avant démonstration mobile |
| Contrôle d’accès | ✅ | Deux enseignants, étudiants de filières différentes, retrait d’affectation, accès désactivé et ancien code refusé | La régénération conserve désormais la désactivation | — |
| Import et export | ✅ | Trois exports réimportés, prévisualisés puis relus dans les brouillons. Vérification des points, réponses multiples et explications. Rejet de 17 fichiers ou contenus incorrects | Modèle EvalIA obligatoire, 2 Mo, 1 à 200 questions, 2 à 6 choix, une seule feuille lue | — |
| Notes | ✅ | Lecture des exports CSV et Excel après filtrage par examen | Les fichiers nominatifs restent sous la responsabilité de l’enseignant | — |
| Paramètres | ✅ | Fermeture et limite invalides refusées, examen fermé inaccessible, ordre stable à la reprise, limite atteinte refusée et retrait de la liste disponible | Les réglages de diffusion sont choisis avant les premières copies | — |
| Remise et correction | ✅ | Rechargement et restauration d’une réponse, expiration provoquée en base, remise automatique par WildFly avec 75 sur 100 pour 3 points obtenus sur 4, puis diffusion différée | La remise utilise le dernier enregistrement reçu. Le serveur vérifie les échéances toutes les cinq secondes | — |
| PDF et impression | ✅ logiciel | Sujet et corrigé relus par PDFBox, cases cochées et explications absentes du sujet. Sujet de 36 questions sur 5 pages avec numérotation. Trois fenêtres d’impression ouvertes | Pas de test matériel | Avant impression en série |
| Régression | ✅ | Authentification, brouillon, publication, duplication, banque, recherche, filtres, notifications, statistiques, archivage et historique. Deux soumissions concurrentes ont produit une acceptation et un refus | Les essais ne constituent pas un test de charge | — |
| Interface | ✅ sur les pages contrôlées | Absence de débordement horizontal sur huit pages enseignant à 375, 768 et 1 366 pixels. Parcours étudiant à 375 pixels | Chrome uniquement | — |
| Migration | ✅ | Deux applications successives du schéma sur un ancien schéma de test déjà peuplé. Code, points, résultat et état de session conservés | Sauvegarde habituelle avant mise en service | Avant déploiement |

## Traces et limites

Les 115 appels HTTP du scénario d’intégration sont distincts des requêtes du navigateur. Les refus attendus sont inclus. Les journaux WildFly signalent les tentatives volontaires sans authentification et avec un rôle interdit. Le test Chrome échoue sur les exceptions de page ou les réponses HTTP en erreur. Les statistiques de référence ont été recalculées par SQL. Au point de contrôle du tableau de bord, les six copies donnaient 15,8 sur 20 pour trois examens actifs et un étudiant.

Compilation TypeScript, analyse Oxlint, construction Vite et assemblage Maven réussis. Vite signale des fichiers dépassant 500 ko. Les bibliothèques PDF et tableur se chargent à la demande. Le contrat Gemini a été contrôlé hors ligne, sans appel payant ni nouvelle validation du fournisseur distant.

Pour une démonstration sur téléphone, utiliser une adresse HTTPS accessible aux étudiants et configurer le serveur web pour renvoyer l’application sur /student/join. Le lien reprend par défaut l’origine du navigateur. VITE_PUBLIC_URL peut définir une origine publique à la compilation. Les tests ont utilisé un serveur local avec routage des pages par le banc Chrome. Ni un scan par caméra physique ni la configuration réseau de l’université ne sont certifiés.

Les instructions de reproduction figurent dans [tests/README.md](tests/README.md).

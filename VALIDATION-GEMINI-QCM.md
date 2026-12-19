# EvalIA — validation du parcours Gemini

Deux examens ont été publiés sur le WildFly habituel depuis le navigateur intégré. Les essais ont utilisé un PDF synthétique sur les algorithmes de tri, deux comptes temporaires et de véritables réponses de Gemini. Les quatre notes affichées concordent avec PostgreSQL.

## Résultats

| Examen | Essai | Points | Note étudiant | Note enseignant |
| --- | --- | --- | --- | --- |
| Choix unique | Seule la réponse à trois points est juste | 3/4 | 75 % | 15/20 |
| Choix unique | Deux réponses justes après mélange | 4/4 | 100 % | 20/20 |
| Choix multiple | Une seule des deux bonnes options sur la dernière question | 4/5 | 80 % | 16/20 |
| Choix multiple | Toutes les bonnes options | 5/5 | 100 % | 20/20 |

La moyenne des quatre tentatives est de 17,75/20. Le tableau de bord affiche 17,8/20 après arrondi. Le filtre du second examen affiche 18,0/20. Une sélection partielle rapporte zéro point pour la question concernée.

## Contrôles dans le navigateur

- **Nouvel examen.** Deux questions générées en français sur la complexité et la stabilité des tris. Après rechargement, l’éditeur conserve les énoncés, les réponses correctes et le barème de 3 et 1 points. Le professeur publie pour la première année, avec une durée de 15 minutes et deux tentatives.
- **Passage étudiant.** Le lien ouvre la connexion puis préremplit le code. Le chronomètre démarre à l’ouverture de l’épreuve. Le bouton de remise reste désactivé sur une copie incomplète. Les deux tentatives présentent des ordres différents. Le troisième démarrage est refusé.
- **Brouillon existant.** Gemini propose une question à choix multiple pour la deuxième année. Le tri par insertion et le tri fusion sont marqués corrects. L’ajout conserve les deux questions précédentes et l’identifiant du brouillon. Le serveur enregistre trois questions pour cinq points.
- **Accès.** L’étudiant de première année ne peut pas rejoindre le second examen avant sa réaffectation par le professeur. Après déconnexion, le deuxième onglet quitte l’écran des résultats du professeur.

## Corrections déployées

- Conservation de l’identifiant du brouillon, des questions existantes et des paramètres au retour du générateur. Le niveau initial suit la première filière sélectionnée.
- Transmission de la matière au serveur, verrouillage des réglages pendant la génération et validation des questions avant leur transfert.
- Deux essais au maximum, avec un délai de lecture de 90 secondes par appel. En configuration par défaut, une défaillance temporaire de Gemini 3.8 Flash permet un second essai avec Gemini 3.1 Flash-Lite. Un modèle explicitement configuré est conservé. Aucun nouvel essai automatique sur refus des identifiants ou dépassement de quota.
- Synchronisation des changements de session entre onglets et message explicite quand la limite de tentatives est atteinte.

## Régression et limites

La suite sur instance isolée a effectué 115 appels HTTP, refus attendus compris. Les contrôles Chrome ont couvert les largeurs 375, 768 et 1 366 pixels, les imports et exports, l’archivage, les permissions et la remise automatique. PDFBox a vérifié le sujet, le corrigé et la pagination sur cinq pages. Les contrôles d’import ont rejeté 17 cas invalides. Les archives déployées correspondent aux versions testées.

Le premier appel Gemini a échoué pour indisponibilité du service. Les deux générations suivantes ont abouti. L’attente peut encore durer plusieurs minutes. Le modèle ayant effectivement répondu au second exercice n’a pas été identifié dans les journaux. Ces essais portent sur un seul PDF textuel et ne garantissent pas la qualité pédagogique de tous les supports.

Les comptes, examens et copies de cette validation ont été retirés. Après nettoyage, la base conserve 7 comptes, 5 examens, 25 questions, 100 propositions et 3 copies. Les données pédagogiques d’origine correspondent à la sauvegarde. Les cinq examens préexistants restent soumis aux restrictions de filière et aucune affectation réelle n’a été ajoutée.

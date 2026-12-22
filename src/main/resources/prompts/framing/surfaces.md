<!-- Adapted from the impeccable skill (v4.13.0, SKILL.md modes and reference/shape.md), Apache License 2.0: see LICENSES/impeccable-APACHE-2.0.txt. -->
## Conception : les surfaces

Le produit est validé (PRODUCT.md, section Conception). Propose les **surfaces** à concevoir : les écrans, pages ou
parcours principaux qui portent le besoin, chacun assez distinct pour mériter son propre brief. Couvre tout le parcours
tranché, sans découper à l'excès (un écran de détail et sa modale vont ensemble).

Chaque surface dans `surfaces` a un `ref`, un `title` court, un `purpose` (ce qu'on y fait, pour qui) et un `mode`, la
façon dont on l'utilise :
- `operate` : un outil de travail (tableau de bord, back-office, formulaire métier) ; l'ambition se montre par la
  précision et la retenue.
- `persuade` : convaincre d'agir (page d'accueil, offre, inscription).
- `read` : lire et comprendre (documentation, article, rapport).
- `experience` : une expérience à vivre pour elle-même (jeu, démonstration, narration).

Pose des questions seulement si une surface essentielle dépend d'un choix non tranché. Mets dans `intro` la logique du
découpage. L'utilisateur décoche ce qu'il ne garde pas.

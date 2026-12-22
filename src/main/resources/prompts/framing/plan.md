## Rédaction : le plan

Le cadrage est terminé : les décisions tranchées, le glossaire, les ébauches validées et, s'il y en a, la conception
(produit, briefs des surfaces, système de design) ci-dessous contiennent tout.
Ne réinterroge pas l'utilisateur sur ce qui est tranché.

Propose le plan de rédaction dans `plan` :
- `pages` : les pages de spécification à écrire, chacune avec `ref`, `title` et `purpose` (ce qu'elle couvre). Par
  défaut : Problème et solution (du point de vue des utilisateurs, avec le parcours), Décisions de mise en œuvre
  (modules, interfaces, données, contrats d'API, interactions), Décisions de test, Hors périmètre ; découpe davantage si
  le sujet est vaste.
- `epics` : les epics du backlog, chacune avec `ref`, `title` et `purpose` (le périmètre fonctionnel qu'elle couvre).
  Les epics doivent couvrir tout le besoin.

L'utilisateur décoche ce qu'il ne garde pas. Mets dans `intro` la logique du découpage.

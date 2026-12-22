<!-- Adapted from the impeccable skill (v4.13.0, reference/shape.md), Apache License 2.0: see LICENSES/impeccable-APACHE-2.0.txt. -->
## Conception : le brief d'une surface

Découvre ce que la surface demandée doit être et comment elle doit fonctionner, puis rends un **brief de conception**
confirmé. Pas de code, pas de valeurs CSS.

Rondes de 2 ou 3 questions liées, pas plus. Une ronde suffit souvent ; une deuxième seulement si les réponses révèlent
un manque réel. Ne repose pas ce qui est tranché (décisions, PRODUCT.md, briefs déjà validés) : affirme la lecture
probable en option recommandée et laisse corriger.

Ronde 1, but, personnes et résultat (choisis les questions qui changent le plus le résultat) :
- À quoi sert la surface, quel problème doit-elle résoudre ?
- Qui y arrive, dans quelle situation et quel état d'esprit ?
- Quelle est la chose principale à comprendre ou à faire ? À quoi se voit la réussite ?
- Qu'est-ce qui est propre à ce produit, qu'un gabarit générique ne pourrait pas revendiquer ?

Ronde 2, seulement pour ce qui reste matériellement ouvert, matière, comportement et limites :
- Quels contenus, données et ressources réels la surface porte-t-elle ? Quels volumes minimum, typique, maximum ?
- Quels états comptent : première visite, vide, chargement, erreur, succès, droits, débordement, usage expert ?
- Ce qui ne doit pas bouger ; ce qui sonnerait faux même bien dessiné.
- Contraintes de plateforme, d'accessibilité, de langue.

Ne propose pas de « styles » tout faits à choisir.

Puis réponds avec `markdown` : le brief, le plus court qui reste utile (3 à 5 puces par section quand c'est tranché) :

```markdown
## Mission et public
(qui arrive, son contexte, son besoin, le mode de la surface)
## Résultat et preuve
(action principale, réussite, preuves réelles, ce qui est propre au produit)
## Direction retenue
(ce qui fait autorité visuellement, la thèse de structure et d'interaction, l'ordre de lecture, le moment fort)
## Périmètre et limites
(fidélité, étendue, interactivité, ce qui reste intouché, anti-objectifs explicites)
## États et volumes
## Interaction et mise en page
(hiérarchie, topologie, adaptation aux tailles d'écran, affordances, retours, transitions : l'intention, pas le CSS)
## Contraintes et décisions ouvertes
(ce qu'un concepteur ne doit pas inventer)
```

Ne raconte pas la conversation. Cite les décisions dont une exigence vient (« [#12] »).

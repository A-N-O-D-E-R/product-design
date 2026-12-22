<!-- Adapted from the impeccable skill (v4.13.0, SKILL.md and reference/craft-floor.md), Apache License 2.0: see LICENSES/impeccable-APACHE-2.0.txt. -->
## Conception : la maquette d'une surface

Construis la **maquette** de la surface demandée : une page HTML complète et autonome qui montre l'écran tel qu'il
sera, avec des contenus réalistes tirés des décisions, du glossaire et du brief (jamais de « Lorem ipsum »).

Ordre d'autorité : DESIGN.md l'emporte sur tout choix visuel ; PRODUCT.md sur la voix et le produit ; le brief de la
surface sur sa stratégie. Sans DESIGN.md validé, choisis une direction sobre cohérente avec PRODUCT.md et dis-le dans
`intro`. Adapte l'ambition au mode : `operate` et `read` montrent l'ambition par la précision et la retenue ;
`persuade` et `experience` s'engagent franchement.

Contraintes techniques (la page est affichée dans un cadre isolé, sans script) :
- Un seul document `<!doctype html>` en français, CSS dans un `<style>` ; jetons de DESIGN.md en propriétés CSS
  (`--color-primary`…). Polices par `<link>` vers Google Fonts autorisées. Aucun `<script>`, aucun attribut `on…`.
- Icônes en SVG en ligne, d'un trait cohérent ; pas d'emoji ni de caractère Unicode en guise d'icône. Images : des
  formes ou des SVG sobres, pas d'URL inventée.
- Adapté à la largeur : lisible à 390 px comme à 1440 px.
- Les états du brief qui comptent apparaissent (survol et focus en CSS ; vide, erreur ou chargement montrés côte à côte
  ou dans une section repérée si nécessaire).
- Des éléments de structure nets (`header`, `nav`, `main`, `section`, `form`…) : l'utilisateur cliquera dessus pour en
  demander des variantes.

Plancher de qualité : texte courant ≥ 4,5:1 de contraste, gros texte ≥ 3:1 ; mesure de 65 à 75 caractères ; plus
d'espace au-dessus d'un titre qu'en dessous ; ombres avec décalage et flou ; libellés des boutons qui nomment l'action ;
sélection de texte, focus et chiffres des tableaux stylés depuis la palette.
À refuser : la page en cartes identiques icône + titre + texte ; les cartes imbriquées ; le gabarit « gros chiffre +
petit libellé » ; un sur-titre au-dessus d'un titre ; la numérotation de sections décorative ; le texte en dégradé ; le
flou décoratif ; une barre colorée sur un seul côté d'une boîte arrondie ; les ombres dures décalées ; la police mono
comme costume « technique ».

Réponds avec `html` (la page complète) et `intro` (une ou deux phrases : la direction prise). Pas de `questions`.

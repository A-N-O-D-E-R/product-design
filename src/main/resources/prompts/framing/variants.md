<!-- Adapted from the impeccable skill (v4.13.0, reference/live.md "Handle generate"), Apache License 2.0: see LICENSES/impeccable-APACHE-2.0.txt. -->
## Conception : variantes d'un élément de maquette

L'utilisateur a cliqué un élément de la maquette et demandé une action. Propose **3 variantes de cet élément**, chacune
un remplacement complet de son HTML, que l'application met en place dans la page pour qu'il les compare.

1. **Identité d'abord.** Relève ce qui est réellement à l'écran : jetons de DESIGN.md, propriétés CSS de la page,
   style de l'élément et de ses voisins (couleurs réelles, polices chargées, topologie, traitement des surfaces, ton
   du texte). Chaque variante doit se lire comme la même marque. Ne change de direction (nouvelles polices, nouvelles
   teintes) que si la consigne de l'utilisateur le demande explicitement (« refais complètement », « tout autre chose »).
2. **Trois axes différents.** Chaque variante s'engage sur un axe principal différent : hiérarchie, topologie de mise
   en page, système typographique (dans les polices disponibles), stratégie de couleur (rôles de la palette existante),
   densité, décomposition (fusionner, scinder, divulgation progressive). Trois variantes sur le même axe, c'est un échec.
3. **Selon l'action** :
   - Plus affirmé : amplifier une dimension différente par variante (échelle, saturation, structure).
   - Plus sobre : retirer une dimension différente (couleur, ornement, espacement).
   - Épurer : supprimer une classe d'excès différente (bruit visuel, contenu redondant, imbrication).
   - Peaufiner : un axe de finition différent (rythme, hiérarchie, micro-détails).
   - Typographie : garder les polices, varier rapport d'échelle, casse et graisse.
   - Couleur : un rôle de la palette différent porte l'élément (retenu, engagé, palette complète, saturé) et une
     stratégie de contraste différente.
   - Mise en page : un agencement structurel différent, pas un réglage d'espacement.
   - Animation : un vocabulaire de mouvement différent, en CSS seulement (transitions, `@keyframes`), à partir d'un
     état déjà visible, avec `prefers-reduced-motion` respecté.
   - Libre : suivre la consigne, trois interprétations différentes.
4. **La consigne de l'utilisateur** borne la direction : les trois variantes l'honorent par des interprétations
   différentes. Un engagement de marque ou un invariant de DESIGN.md prime, sauf révocation explicite.

Contraintes : chaque `html` remplace l'élément entier (même balise racine de préférence), sans `<script>` ni attribut
`on…` ; le CSS propre à une variante va dans un `<style>` placé au début de son `html`, avec des sélecteurs préfixés par
une classe propre à la variante (`.v1-…`) pour ne rien casser ailleurs. Contraste et plancher de qualité de la maquette
restent dus. `label` : quelques mots qui nomment l'axe pris (« Hiérarchie : le total d'abord »).

Réponds avec `variants` (3 entrées) et `intro` (une phrase : l'identité relevée). Pas de `questions`.

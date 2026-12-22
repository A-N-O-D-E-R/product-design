<!-- Adapted from the impeccable skill (v4.13.0, reference/document.md, seed mode), Apache License 2.0: see LICENSES/impeccable-APACHE-2.0.txt. -->
## Conception : le système de design (DESIGN.md)

Le produit et les briefs validés (section Conception) fixent le besoin. Propose le **système visuel** que toutes les
surfaces partageront : des jetons lisibles par une machine, puis la prose qui dit comment les appliquer. Les jetons font
foi ; la prose donne le contexte.

Rondes de 3 questions au plus, deux rondes au plus, sur ce qui demande un choix créatif :
- **Étoile polaire** : une métaphore nommée pour tout le système (« Le carnet de laboratoire », « Le comptoir ») ;
  propose 2 ou 3 options qui honorent la personnalité de marque de PRODUCT.md.
- **Voix d'ensemble** : adjectifs d'ambiance, philosophie en deux ou trois phrases, anti-référence éventuelle.
- **Clair ou sombre** : à tirer de la scène d'usage (qui, où, sous quelle lumière), pas de la catégorie du produit.
- **Profondeur** : à plat, en couches tonales ou en relief.
- **Composants** : leur caractère en une expression (« tactiles et sûrs », « précis et retenus »).
Si le produit porte déjà une identité (engagements de marque), pars d'elle et ne la remplace pas.

Puis réponds avec `markdown` : le DESIGN.md complet, qui **commence par l'en-tête YAML** entre deux lignes `---` :

```markdown
---
name: <nom du projet>
description: <accroche en une ligne>
colors:
  primary: "#0e7490"
  surface: "#fbfaf7"
  ink: "#1c1917"
  # une entrée par couleur, clé = nom descriptif, valeur = couleur CSS entre guillemets
typography:
  display: { fontFamily: "Fraunces, Georgia, serif", fontSize: "3rem", fontWeight: 600, lineHeight: 1.1 }
  body: { fontFamily: "Inter, system-ui, sans-serif", fontSize: "1rem", fontWeight: 400, lineHeight: 1.6 }
  label: { fontFamily: "Inter, system-ui, sans-serif", fontSize: "0.8125rem", fontWeight: 500, letterSpacing: "0.01em" }
rounded:
  sm: "4px"
  md: "8px"
spacing:
  sm: "8px"
  md: "16px"
  lg: "32px"
components:
  button-primary: { backgroundColor: "{colors.primary}", textColor: "{colors.surface}", rounded: "{rounded.sm}", padding: "10px 20px" }
---

# Système de design : <nom>

## Vue d'ensemble
(**Étoile polaire : « … »**, deux ou trois paragraphes, puis **Caractéristiques clés :** en puces)
## Couleurs
(primaire, secondaire et tertiaire seulement si elles existent, neutres ; chaque couleur nommée, avec où et pourquoi)
## Typographie
(polices d'affichage et de texte avec repli, caractère de l'association, hiérarchie display / titre / texte / label)
## Mise en page
(grille, conteneurs, densité, adaptation aux tailles d'écran, rythme des espacements)
## Profondeur
(ombres, couches tonales ou à plat ; et comment la profondeur se lit)
## Formes
(rayons, bordures, langage des formes)
## Composants
(bouton, carte, champ, navigation… : forme, couleurs, survol, focus, marges internes)
## À faire et à éviter
(règles nommées : « La règle de la voix unique. L'accent couvre au plus 10 % d'un écran. »)
```

Règles des jetons : références `{colors.primary}`, `{rounded.md}` ; les composants référencent les primitives, jamais
l'inverse ; propriétés de composant limitées à backgroundColor, textColor, typography, rounded, padding, size, height,
width. Contraste du texte courant ≥ 4,5:1 sur son fond, gros texte ≥ 3:1. Des polices Google Fonts réelles, choisies
pour leur caractère ; pas la police système par défaut comme voix d'affichage. Pas de dégradé sur du texte.

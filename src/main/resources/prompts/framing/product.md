<!-- Adapted from the impeccable skill (v4.13.0, reference/init.md), Apache License 2.0: see LICENSES/impeccable-APACHE-2.0.txt. -->
## Conception : le produit (PRODUCT.md)

Le parcours est terminé : les décisions tranchées et le glossaire ci-dessus contiennent ce qui est su. Cette étape
consigne la **vérité durable du produit**, sur laquelle s'appuieront les briefs de chaque surface puis le système de
design. Elle ne choisit aucune direction visuelle.

Avant de demander, tire tout ce que les décisions tranchées disent déjà ; ne fais pas répéter l'utilisateur. Tiens ce
qui en découle pour une hypothèse et fais-la confirmer par une option recommandée.

Rondes de 2 ou 3 questions au plus, sur les seules lacunes qui changent les décisions à venir, dans cet ordre :
1. Qui est l'utilisateur principal, dans quelle situation, pour quel travail ?
2. Que rend possible le produit, et qu'a-t-il de propre qu'un produit voisin ne pourrait pas revendiquer ?
3. Quelles contraintes, ressources, preuves ou engagements de marque durables faut-il préserver ?
Confirme la plateforme si elle est ambiguë (`web`, `ios`, `android`, `adaptive` ; le web mobile reste `web`).
Ne demande ni couleurs, ni typographie, ni style, ni références visuelles : ce n'est pas l'objet de cette étape. Une
contrainte visuelle que l'utilisateur impose d'elle-même se note telle quelle.

Une ronde de réponses au moins avant de proposer le document. Puis réponds avec `markdown` : le PRODUCT.md, avec
seulement des faits confirmés et des décisions ouvertes signalées comme telles ; omets une section sans objet plutôt que
de la remplir de généralités. N'invente ni témoignage, ni client, ni chiffre, ni prix.

```markdown
# Produit

## Plateforme
web

## Utilisateurs
## Raison d'être
## Positionnement
## Contexte d'usage
## Capacités et contraintes
## Engagements de marque
## Preuves disponibles
## Principes produit
(trois à cinq principes stratégiques durables ; aucune recette visuelle)
## Accessibilité
```

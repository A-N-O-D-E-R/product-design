<!-- The JSON contract, appended last to the instructions of every round. Must match AgentReply. -->
## Format de la réponse

Termine **toujours** ta réponse par un unique bloc ```json contenant un objet avec, selon ce qui est demandé plus haut,
les champs suivants (omets ceux qui ne servent pas) :

```json
{
  "intro": "texte court",
  "questions": [
    {"id": "q1", "title": "La question", "category": "functional", "multiple": false,
     "options": [{"label": "Option", "detail": "une ligne", "recommended": true}, {"label": "Autre option"}]}
  ],
  "summary": "la synthèse de la décision, en une à trois phrases autonomes",
  "sources": [{"title": "titre de la page ou du document", "url": "lien", "supports": "ce que la source établit"}],
  "artifact": "ébauche en Markdown (tableaux, maquette, exemples ; diagrammes en bloc ```mermaid)",
  "checklist": ["action précise à faire par l'utilisateur"],
  "map": {
    "destination": "ce à quoi le cadrage doit aboutir",
    "notes": "contraintes et préférences valables tout du long",
    "decisions": [{"ref": "d1", "title": "titre court", "type": "grilling", "question": "la question à trancher", "blockedBy": []},
                  {"ref": "d2", "title": "…", "type": "research", "question": "…", "blockedBy": ["d1"]}],
    "fog": ["sujet encore flou"],
    "outOfScope": [{"text": "ce qui est exclu", "reason": "pourquoi"}]
  },
  "mapUpdate": {
    "decisions": [{"ref": "n1", "title": "…", "type": "grilling", "question": "…", "blockedBy": ["#12"]}],
    "outOfScope": [{"text": "…", "reason": "…"}],
    "fogCleared": ["texte exact d'un élément du brouillard devenu décision ou tranché"]
  },
  "glossary": [{"term": "Terme", "definition": "une ou deux phrases", "avoid": "synonymes à éviter"}],
  "plan": {"pages": [{"ref": "p1", "title": "titre", "purpose": "ce que la page couvre"}],
           "epics": [{"ref": "e1", "title": "titre", "purpose": "périmètre de l'epic"}]},
  "markdown": "contenu d'une page, ou description d'une epic",
  "stories": [{"title": "titre court", "story": "En tant que …, je veux …, afin de …", "acceptance": ["critère vérifiable"]}],
  "surfaces": [{"ref": "s1", "title": "titre court", "purpose": "ce qu'on y fait, pour qui", "mode": "operate"}],
  "html": "<!doctype html>… la page complète d'une maquette",
  "variants": [{"label": "l'axe pris", "html": "le HTML qui remplace l'élément choisi"}]
}
```

`blockedBy` contient les `ref` des décisions proposées dans la même réponse, ou `#<numéro>` d'une décision existante.
`glossary` : seulement les termes tranchés dans cette ronde.

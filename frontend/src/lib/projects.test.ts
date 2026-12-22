import { describe, expect, it } from 'vitest'
import { pageTree, suggestKey } from '@/lib/projects'

describe('pageTree', () => {
  it('nests pages under their parent, in Confluence order', () => {
    const tree = pageTree([
      { id: 'b', title: 'B', parentId: null, position: 1, url: '' },
      { id: 'c', title: 'C', parentId: 'a', position: 0, url: '' },
      { id: 'a', title: 'A', parentId: null, position: 0, url: '' },
      { id: 'd', title: 'D', parentId: 'gone', position: 0, url: '' },
    ])
    expect(tree.map((n) => n.id)).toEqual(['a', 'd', 'b'])
    expect(tree[0].children.map((n) => n.id)).toEqual(['c'])
  })
})

describe('suggestKey', () => {
  it('takes the initials, or the single word, without accents, 2 to 10 characters', () => {
    expect(suggestKey('Portail des fournisseurs')).toBe('PDF')
    expect(suggestKey('Écrans')).toBe('ECRANS')
    expect(suggestKey('Plateforme de gestion intégrée des achats et ventes 2027')).toBe('PDGIDAEV2')
    expect(suggestKey('x')).toBe('')
  })
})

import { describe, expect, it } from 'vitest'
import { mermaidSources } from '@/lib/mermaidPng'

describe('mermaidSources', () => {
  it('finds the mermaid blocks in order, not the other code blocks', () => {
    const md = '## Titre\n\n```mermaid\nflowchart LR\n  A --> B\n```\n\n```json\n{}\n```\n\n```mermaid\nstateDiagram-v2\n```\n'
    expect(mermaidSources(md)).toEqual(['flowchart LR\n  A --> B', 'stateDiagram-v2'])
  })
})

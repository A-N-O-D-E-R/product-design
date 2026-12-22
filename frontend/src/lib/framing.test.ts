import { describe, expect, it } from 'vitest'
import { initialAnswers, isAnswered, toggle } from '@/lib/framing'

const single = { id: 'q1', title: 'Q', multiple: false, options: [{ label: 'A', recommended: true }, { label: 'B', recommended: true }] }
const multi = { id: 'q2', title: 'Q', multiple: true, options: [{ label: 'A', recommended: true }, { label: 'B' }, { label: 'C', recommended: true }] }

describe('answers', () => {
  it('start from the recommendations, one at most for a single choice', () => {
    const a = initialAnswers([single, multi])
    expect(a.q1.choices).toEqual([0])
    expect(a.q2.choices).toEqual([0, 2])
  })

  it('toggle keeps one choice for single-choice questions', () => {
    expect(toggle({ questionId: 'q1', choices: [0], other: '' }, 1, false).choices).toEqual([1])
    expect(toggle({ questionId: 'q2', choices: [0, 2], other: '' }, 0, true).choices).toEqual([2])
    expect(toggle({ questionId: 'q2', choices: [2], other: '' }, 1, true).choices).toEqual([1, 2])
  })

  it('an "autre" text alone answers a question', () => {
    expect(isAnswered({ questionId: 'q', choices: [], other: '  ' })).toBe(false)
    expect(isAnswered({ questionId: 'q', choices: [], other: 'Les deux' })).toBe(true)
  })
})

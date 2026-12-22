import { useState } from 'react'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { initialAnswers, isAnswered, toggle, type Answer, type Question } from '@/lib/framing'

/** One question at a time; the recommendations are checked to start with; "autre" next to the options. */
export function RoundForm({ intro, questions, onSubmit }: { intro?: string | null; questions: Question[]; onSubmit: (answers: Answer[]) => void }) {
  const [answers, setAnswers] = useState(() => initialAnswers(questions))
  const [index, setIndex] = useState(0)
  const q = questions[index]
  const answer = answers[q.id]
  const last = index === questions.length - 1
  const set = (a: Answer) => setAnswers({ ...answers, [q.id]: a })
  return (
    <div>
      <div className="mb-6 flex gap-1.5">{questions.map((x, i) => <span key={x.id} className={`h-1.5 flex-1 rounded-full ${i <= index ? 'bg-primary' : 'bg-muted'}`} />)}</div>
      {index === 0 && intro && <p className="mb-6 text-[15px] leading-relaxed text-muted-foreground">{intro}</p>}
      <h2 className="text-2xl font-semibold leading-snug">{q.title}</h2>
      <p className="mb-5 text-sm text-muted-foreground">{q.category === 'technical' ? 'technique' : 'fonctionnel'} · {q.multiple ? 'plusieurs choix' : 'un seul choix'}</p>
      <div className="space-y-2.5">
        {q.options.map((o, i) => {
          const on = answer.choices.includes(i)
          return (
            <label key={i} className={`flex cursor-pointer items-start gap-3 rounded-[12px] border px-4 py-3 transition hover:bg-muted/40 ${on ? 'border-primary bg-primary/5 ring-1 ring-primary' : ''}`}>
              <input type={q.multiple ? 'checkbox' : 'radio'} name={q.id} checked={on} onChange={() => set(toggle(answer, i, !!q.multiple))}
                     className="mt-1 size-4 accent-[var(--primary)]" />
              <span className="flex-1">{o.label}
                {o.recommended && <Badge variant="outline" className="ml-2 border-primary/30 bg-primary/10 text-primary">Recommandé</Badge>}
                {o.detail && <span className="block text-[13px] text-muted-foreground">{o.detail}</span>}
              </span>
            </label>
          )
        })}
        <Input placeholder="Autre réponse ou précision (facultatif)" value={answer.other} onChange={(e) => set({ ...answer, other: e.target.value })} />
      </div>
      <div className="mt-6 flex items-center justify-between">
        <Button variant="outline" disabled={index === 0} onClick={() => setIndex(index - 1)}>Précédente</Button>
        {last
          ? <Button disabled={!questions.every((x) => isAnswered(answers[x.id]))} onClick={() => onSubmit(Object.values(answers))}>Envoyer les réponses</Button>
          : <Button disabled={!isAnswered(answer)} onClick={() => setIndex(index + 1)}>Suivante</Button>}
      </div>
    </div>
  )
}

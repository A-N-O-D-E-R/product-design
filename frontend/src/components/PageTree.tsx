import { Checkbox } from '@/components/ui/checkbox'
import type { PageNode } from '@/lib/projects'

/** Confluence pages as a tree of checkboxes. */
export function PageTree({ nodes, selected, onToggle, depth = 0 }: {
  nodes: PageNode[]
  selected: Set<string>
  onToggle: (id: string) => void
  depth?: number
}) {
  return (
    <ul className={depth ? 'ml-6 border-l pl-2' : ''}>
      {nodes.map((node) => (
        <li key={node.id}>
          <label className="flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 text-sm hover:bg-muted">
            <Checkbox checked={selected.has(node.id)} onCheckedChange={() => onToggle(node.id)} />
            <span>{node.title}</span>
          </label>
          {node.children.length > 0 && <PageTree nodes={node.children} selected={selected} onToggle={onToggle} depth={depth + 1} />}
        </li>
      ))}
    </ul>
  )
}

package com.anode.designer.publishing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ConfluenceStorageTest {

    static final String MD = """
            ## Suivi

            | N° | Statut |
            |---|---|
            | 1 | <livrée> |

            ```mermaid
            stateDiagram-v2
              A --> B
            ```

            Texte & suite.

            ```mermaid
            flowchart LR
              X --> Y
            ```
            """;

    @Test
    void findsTheMermaidSourcesInOrder() {
        assertThat(ConfluenceStorage.mermaidSources(MD)).containsExactly("stateDiagram-v2\n  A --> B", "flowchart LR\n  X --> Y");
    }

    @Test
    void convertsMarkdownWithTheNoticeImagesAndSources() {
        String page = ConfluenceStorage.page("Page générée par Designer", MD, new boolean[] {true, false});
        assertThat(page).startsWith("<ac:structured-macro ac:name=\"info\"><ac:rich-text-body><p>Page générée par Designer</p>");
        assertThat(page).contains("<h2>Suivi</h2>", "<table>", "<td>&lt;livrée&gt;</td>", "<p>Texte &amp; suite.</p>");
        assertThat(page).contains("<ac:image><ri:attachment ri:filename=\"diagramme-1.png\" /></ac:image>");
        assertThat(page).doesNotContain("diagramme-2.png").contains("Diagramme non rendu");
        assertThat(page).contains("<![CDATA[stateDiagram-v2\n  A --> B]]>", "<![CDATA[flowchart LR\n  X --> Y]]>");
        assertThat(page).doesNotContain("MERMAIDDIAGRAM", "```");
    }
}

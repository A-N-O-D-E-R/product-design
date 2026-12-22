package com.anode.designer.publishing;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/**
 * Markdown of the agent to Confluence storage format (XHTML with macros). Mermaid blocks become, in order, an attached
 * PNG image ("diagramme-<n>.png", exported by the browser) followed by the source in a collapsed Expand macro; a diagram
 * without image keeps only its source, with a "diagramme non rendu" note.
 */
public final class ConfluenceStorage {

    private static final Pattern MERMAID = Pattern.compile("(?m)^```mermaid[ \\t]*\\n(.*?)\\n```[ \\t]*$", Pattern.DOTALL);
    private static final List<org.commonmark.Extension> EXTENSIONS = List.of(TablesExtension.create());
    private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
    private static final HtmlRenderer HTML = HtmlRenderer.builder().extensions(EXTENSIONS).escapeHtml(true).sanitizeUrls(true).build();

    private ConfluenceStorage() {}

    /** The Mermaid sources of a Markdown text, in order (what the browser exports as images). */
    public static List<String> mermaidSources(String markdown) {
        List<String> sources = new ArrayList<>();
        Matcher m = MERMAID.matcher(markdown);
        while (m.find()) {
            sources.add(m.group(1));
        }
        return sources;
    }

    public static String attachmentName(int index) {
        return "diagramme-" + (index + 1) + ".png";
    }

    /** Storage format of the page: the Info macro, then the converted Markdown; rendered[i] tells whether diagram i has an image. */
    public static String page(String notice, String markdown, boolean[] rendered) {
        List<String> diagrams = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        Matcher m = MERMAID.matcher(markdown);
        int last = 0;
        while (m.find()) {
            text.append(markdown, last, m.start()).append("\n\nMERMAIDDIAGRAM").append(diagrams.size()).append("\n\n");
            diagrams.add(m.group(1));
            last = m.end();
        }
        text.append(markdown.substring(last));
        String html = HTML.render(PARSER.parse(text.toString()));
        // From the last: "MERMAIDDIAGRAM1" is a prefix of "MERMAIDDIAGRAM10".
        for (int i = diagrams.size() - 1; i >= 0; i--) {
            boolean image = rendered != null && i < rendered.length && rendered[i];
            String macro = (image ? "<ac:image><ri:attachment ri:filename=\"" + attachmentName(i) + "\" /></ac:image>"
                    : "<p><em>Diagramme non rendu : voir sa source ci-dessous.</em></p>")
                    + "<ac:structured-macro ac:name=\"expand\"><ac:parameter ac:name=\"title\">Source du diagramme</ac:parameter>"
                    + "<ac:rich-text-body><ac:structured-macro ac:name=\"code\"><ac:parameter ac:name=\"language\">text</ac:parameter>"
                    + "<ac:plain-text-body><![CDATA[" + diagrams.get(i).replace("]]>", "]]]]><![CDATA[>") + "]]></ac:plain-text-body>"
                    + "</ac:structured-macro></ac:rich-text-body></ac:structured-macro>";
            html = html.replace("<p>MERMAIDDIAGRAM" + i + "</p>", macro).replace("MERMAIDDIAGRAM" + i, macro);
        }
        return "<ac:structured-macro ac:name=\"info\"><ac:rich-text-body><p>" + escape(notice) + "</p></ac:rich-text-body></ac:structured-macro>"
                + html;
    }

    /** The « Maquette » section of a brief's page: the attached PNG when rendered, and a link to the attached HTML page. */
    public static String mockup(String pngName, String htmlName) {
        return "<h2>Maquette</h2>"
                + (pngName == null ? "<p><em>Maquette non rendue en image.</em></p>" : "<ac:image ac:width=\"1000\"><ri:attachment ri:filename=\"" + pngName + "\" /></ac:image>")
                + "<p>Page HTML de la maquette : <ac:link><ri:attachment ri:filename=\"" + htmlName + "\" /><ac:plain-text-link-body><![CDATA["
                + htmlName + "]]></ac:plain-text-link-body></ac:link> (à ouvrir dans un navigateur).</p>";
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}

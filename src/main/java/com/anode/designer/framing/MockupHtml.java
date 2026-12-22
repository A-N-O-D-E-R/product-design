package com.anode.designer.framing;

import java.util.regex.Pattern;

/**
 * Mockups are agent-written HTML: scripts, event handlers, javascript: links and embedding tags are removed before
 * saving. The page is also shown only in a sandboxed iframe without scripts; this is the second fence.
 */
final class MockupHtml {

    private static final Pattern BLOCKS = Pattern.compile("<(script|iframe|object|embed|frameset)\\b.*?</\\1\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAGS = Pattern.compile("</?(script|iframe|object|embed|frameset|frame|base)\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern REFRESH = Pattern.compile("<meta\\b[^>]*http-equiv\\s*=\\s*[\"']?refresh[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HANDLERS = Pattern.compile("\\s+on[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern JS_URLS = Pattern.compile("(href|src|action|formaction|xlink:href)\\s*=\\s*([\"']?)\\s*javascript:[^\"'\\s>]*\\2", Pattern.CASE_INSENSITIVE);

    private MockupHtml() {}

    static String sanitize(String html) {
        String s = BLOCKS.matcher(html).replaceAll("");
        s = TAGS.matcher(s).replaceAll("");
        s = REFRESH.matcher(s).replaceAll("");
        s = HANDLERS.matcher(s).replaceAll("");
        return JS_URLS.matcher(s).replaceAll("$1=\"#\"").strip();
    }
}

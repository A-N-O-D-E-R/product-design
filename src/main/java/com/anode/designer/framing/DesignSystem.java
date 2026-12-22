package com.anode.designer.framing;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** DESIGN.md: YAML front matter (the tokens), then prose. Only what the app relies on is checked. */
final class DesignSystem {

    private static final Pattern FRONT_MATTER = Pattern.compile("\\A---\\r?\\n(.*?)\\r?\\n---\\r?\\n", Pattern.DOTALL);

    private DesignSystem() {}

    /** What is wrong with this DESIGN.md, in French; null when the tokens can be read. */
    static String check(String markdown) {
        Matcher m = FRONT_MATTER.matcher(markdown.strip() + "\n");
        if (!m.find()) {
            return "\"markdown\" doit commencer par l'en-tête YAML des jetons, entre deux lignes « --- »";
        }
        Object tokens;
        try {
            tokens = new Yaml(new SafeConstructor(new LoaderOptions())).load(m.group(1));
        } catch (RuntimeException e) {
            return "l'en-tête YAML des jetons est illisible : " + e.getMessage().lines().findFirst().orElse("");
        }
        if (!(tokens instanceof Map<?, ?> map) || !(map.get("colors") instanceof Map<?, ?> colors) || colors.isEmpty()
                || !colors.values().stream().allMatch(v -> v instanceof String)) {
            return "l'en-tête YAML doit contenir \"colors\" : une couleur CSS (texte) par jeton";
        }
        return null;
    }
}

package com.anode.designer.token;

/** The action needs the user's token for this tool, and there is no usable one: answered 428 naming the tool. */
public class TokenRequiredException extends RuntimeException {

    private final Tool tool;

    public TokenRequiredException(Tool tool) {
        super("Renseignez votre jeton " + tool.label() + " pour continuer");
        this.tool = tool;
    }

    public Tool tool() {
        return tool;
    }
}

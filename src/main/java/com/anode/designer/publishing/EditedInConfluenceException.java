package com.anode.designer.publishing;

import java.time.Instant;

/** The page was edited in Confluence since the app last published it: the user chooses Écraser or Annuler. */
public class EditedInConfluenceException extends RuntimeException {

    private static final java.time.format.DateTimeFormatter FRENCH = java.time.format.DateTimeFormatter
            .ofPattern("dd/MM/yyyy 'à' HH:mm").withZone(java.time.ZoneId.of("Europe/Paris"));

    private final String title;
    private final String editedBy;
    private final Instant editedAt;
    private final int version;
    private final String pageUrl;
    private final String compareUrl;

    public EditedInConfluenceException(String title, String editedBy, Instant editedAt, int version, String pageUrl, String compareUrl) {
        super("La page « " + title + " » a été modifiée dans Confluence par " + editedBy
                + (editedAt == null ? "" : " le " + FRENCH.format(editedAt)) + " (version " + version + ")");
        this.title = title;
        this.editedBy = editedBy;
        this.editedAt = editedAt;
        this.version = version;
        this.pageUrl = pageUrl;
        this.compareUrl = compareUrl;
    }

    public String title() { return title; }
    public String editedBy() { return editedBy; }
    public Instant editedAt() { return editedAt; }
    public int version() { return version; }
    public String pageUrl() { return pageUrl; }
    public String compareUrl() { return compareUrl; }
}

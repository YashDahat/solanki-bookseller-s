package com.webappfoundation.site.books;

public enum SiteBookGenre {
    GRAPHIC_NOVELS_MANGA("Graphic novels & manga"),
    BOX_SETS("Box sets"),
    LITERARY_FICTION("Literary fiction"),
    BESTSELLERS("Bestsellers"),
    SELF_HELP("Self-help"),
    CHILDRENS("Children's"),
    NON_FICTION("Non-fiction"),
    MARATHI("Marathi");

    private final String label;

    SiteBookGenre(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

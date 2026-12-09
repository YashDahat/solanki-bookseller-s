package com.webappfoundation.site.books;

public enum SitePickupWindow {
    HOLD_2H("Within 2 hours (hold for me)"),
    AFTERNOON("Afternoon 2-5"),
    EVENING("Evening 5-close");

    private final String label;

    SitePickupWindow(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

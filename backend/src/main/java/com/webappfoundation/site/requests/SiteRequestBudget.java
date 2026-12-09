package com.webappfoundation.site.requests;

public enum SiteRequestBudget {
    UNDER_300("Under ₹300"),
    FROM_300_TO_600("₹300–600"),
    FROM_600_TO_1000("₹600–1,000"),
    ABOVE_1000("Above ₹1,000"),
    NO_LIMIT("No fixed budget");

    private final String label;

    SiteRequestBudget(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

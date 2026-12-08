package com.webappfoundation.site.common;

/** Shared input normalisers / validators (static only). */
public final class SiteValidation {

    private SiteValidation() {}

    public static String trimToNull(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    /** Strips spaces, dashes and a leading +91 / 91 / 0; returns the bare 10 digits (or the cleaned input). */
    public static String normalisePhone(String raw) {
        if (raw == null) return null;
        String p = raw.replaceAll("[\\s\\-()]", "");
        if (p.startsWith("+91")) p = p.substring(3);
        else if (p.length() == 12 && p.startsWith("91")) p = p.substring(2);
        else if (p.length() == 11 && p.startsWith("0")) p = p.substring(1);
        return p;
    }

    /** Indian mobile: 10 digits starting 6-9 (after normalisation). */
    public static boolean validMobile(String raw) {
        String p = normalisePhone(raw);
        return p != null && p.matches("^[6-9]\\d{9}$");
    }

    /** Strips spaces and hyphens from an ISBN. */
    public static String normaliseIsbn(String raw) {
        if (raw == null) return null;
        return raw.replaceAll("[\\s\\-]", "").toUpperCase();
    }

    /** ISBN-10 (last char may be X) or ISBN-13 with a valid checksum. */
    public static boolean validIsbn(String raw) {
        String s = normaliseIsbn(raw);
        if (s == null) return false;
        if (s.matches("^\\d{13}$")) return validIsbn13(s);
        if (s.matches("^\\d{9}[\\dX]$")) {
            int sum = 0;
            for (int i = 0; i < 10; i++) {
                char c = s.charAt(i);
                int v = (c == 'X') ? 10 : c - '0';
                sum += v * (10 - i);
            }
            return sum % 11 == 0;
        }
        return false;
    }

    public static boolean validIsbn13(String raw) {
        String s = normaliseIsbn(raw);
        if (s == null || !s.matches("^\\d{13}$")) return false;
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int v = s.charAt(i) - '0';
            sum += (i % 2 == 0) ? v : v * 3;
        }
        int check = (10 - (sum % 10)) % 10;
        return check == s.charAt(12) - '0';
    }

    /**
     * Normalises any valid ISBN (10 or 13, hyphens/spaces allowed) to its 13-digit form;
     * null when the input is blank or not a valid ISBN.
     */
    public static String toIsbn13(String raw) {
        String s = normaliseIsbn(raw);
        if (s == null || s.isEmpty()) return null;
        if (s.matches("^\\d{13}$")) return validIsbn13(s) ? s : null;
        if (s.matches("^\\d{9}[\\dX]$") && validIsbn(s)) {
            String core = "978" + s.substring(0, 9);
            int sum = 0;
            for (int i = 0; i < 12; i++) {
                int v = core.charAt(i) - '0';
                sum += (i % 2 == 0) ? v : v * 3;
            }
            return core + ((10 - (sum % 10)) % 10);
        }
        return null;
    }

    public static int length(String v) {
        return v == null ? 0 : v.trim().length();
    }

    /** URL slug from free text: lower-case ascii words joined by '-'. */
    public static String slugify(String text) {
        if (text == null) return "";
        String s = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (s.length() > 120) s = s.substring(0, 120).replaceAll("-+$", "");
        return s;
    }

    public static boolean parseBool(String v, boolean dflt) {
        if (v == null || v.isBlank()) return dflt;
        String t = v.trim().toLowerCase();
        return t.equals("true") || t.equals("yes") || t.equals("y") || t.equals("1");
    }

    public static Integer parseInt(String v) {
        if (v == null || v.isBlank()) return null;
        try {
            return (int) Math.round(Double.parseDouble(v.trim().replace(",", "")));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

package com.webappfoundation.site.common;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The stall's real opening hours (Asia/Kolkata) and helpers for open-now / next-opening. Static only. */
public final class SiteShopHours {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private SiteShopHours() {}

    /** Opening time for the day, or null when closed (Monday). */
    public static LocalTime open(DayOfWeek day) {
        return day == DayOfWeek.MONDAY ? null : LocalTime.of(10, 0);
    }

    /** Closing time for the day, or null when closed. */
    public static LocalTime close(DayOfWeek day) {
        return switch (day) {
            case MONDAY -> null;
            case WEDNESDAY, SATURDAY -> LocalTime.of(20, 0);
            default -> LocalTime.of(21, 0);
        };
    }

    public static boolean closedOn(DayOfWeek day) {
        return open(day) == null;
    }

    public static ZonedDateTime now() {
        return ZonedDateTime.now(ZONE);
    }

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static boolean isOpen(ZonedDateTime at) {
        DayOfWeek d = at.getDayOfWeek();
        if (closedOn(d)) return false;
        LocalTime t = at.toLocalTime();
        return !t.isBefore(open(d)) && t.isBefore(close(d));
    }

    /** Next opening moment strictly after {@code at} when currently closed; null if open now. */
    public static Map<String, Object> nextOpening(ZonedDateTime at) {
        if (isOpen(at)) return null;
        for (int i = 0; i <= 7; i++) {
            LocalDate date = at.toLocalDate().plusDays(i);
            DayOfWeek d = date.getDayOfWeek();
            if (closedOn(d)) continue;
            ZonedDateTime opening = date.atTime(open(d)).atZone(ZONE);
            if (opening.isAfter(at)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("day", d.name());
                m.put("date", date.toString());
                m.put("time", open(d).toString());
                return m;
            }
        }
        return null;
    }

    /** Week table Monday→Sunday: [{day, open, close, closed}]. */
    public static List<Map<String, Object>> week() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DayOfWeek d : DayOfWeek.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("day", d.name());
            m.put("open", open(d) == null ? null : open(d).toString());
            m.put("close", close(d) == null ? null : close(d).toString());
            m.put("closed", closedOn(d));
            rows.add(m);
        }
        return rows;
    }
}

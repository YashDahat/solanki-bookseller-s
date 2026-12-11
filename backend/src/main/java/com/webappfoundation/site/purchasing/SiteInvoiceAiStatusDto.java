package com.webappfoundation.site.purchasing;

/** Whether Gemini bill reading is switched on (GEMINI_API_KEY set) and which model reads the bills. */
public record SiteInvoiceAiStatusDto(boolean configured, String model) {
}

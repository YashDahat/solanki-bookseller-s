package com.webappfoundation.site.requests;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** PUT /api/v1/admin/reader-requests/{id}/reply body. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteReplyRequest {
    private String replyText;
    private List<Pick> picks;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Pick {
        private Long bookId;
        private String note;
    }
}

package com.webappfoundation.site.requests;

import com.webappfoundation.site.books.SiteBookDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteReaderRequestDto {
    private Long id;
    private Long orderId;
    private String orderNumber;
    private String stageCode;
    private String stageLabel;
    private boolean cancellable;
    private String customerName;
    private SiteRequestType requestType;
    private String lastLoved;
    private String favouriteAuthors;
    private String genres;
    private SiteReadingFor readingFor;
    private Integer childAge;
    private SiteRequestBudget budget;
    private String budgetLabel;
    private SiteRequestLanguage language;
    private String title;
    private String author;
    private String isbn;
    private String edition;
    private Integer copies;
    private String contactPhone;
    private boolean preferWhatsapp;
    private String notes;
    private String replyText;
    private Instant repliedAt;
    private Instant createdAt;
    private List<PickDto> picks;
    /** The conversation after the original request, oldest first. */
    private List<SiteRequestMessageDto> messages;
    /** True when the reader spoke last (or nobody has replied yet) and the request is still open. */
    private boolean awaitingAnand;
    /** True when the conversation is still open for new messages. */
    private boolean open;
    private Instant lastActivityAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PickDto {
        private Integer position;
        private String note;
        private SiteBookDto book;
    }
}

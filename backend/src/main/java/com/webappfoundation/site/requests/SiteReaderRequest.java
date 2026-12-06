package com.webappfoundation.site.requests;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** The inputs of an "Ask Anand" request, one per (₹0) reader_request order, plus the staff reply. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_reader_request",
        uniqueConstraints = @UniqueConstraint(name = "uk_site_reader_request_order", columnNames = {"order_id"}))
public class SiteReaderRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "user_id", nullable = false)
    private Integer userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "request_type", nullable = false, length = 20)
    private SiteRequestType requestType;

    @Column(name = "last_loved", length = 200)
    private String lastLoved;

    @Column(name = "favourite_authors", length = 200)
    private String favouriteAuthors;

    @Column(name = "genres", length = 300)
    private String genres;

    @Enumerated(EnumType.STRING)
    @Column(name = "reading_for", length = 10)
    private SiteReadingFor readingFor;

    @Column(name = "child_age")
    private Integer childAge;

    @Enumerated(EnumType.STRING)
    @Column(name = "budget", length = 20)
    private SiteRequestBudget budget;

    @Enumerated(EnumType.STRING)
    @Column(name = "reading_language", length = 10)
    private SiteRequestLanguage language;

    @Column(name = "book_title", length = 200)
    private String title;

    @Column(name = "book_author", length = 120)
    private String author;

    @Column(name = "isbn", length = 13)
    private String isbn;

    @Column(name = "edition", length = 80)
    private String edition;

    @Column(name = "copies")
    private Integer copies;

    @Column(name = "contact_phone", nullable = false, length = 10)
    private String contactPhone;

    @Column(name = "prefer_whatsapp", nullable = false)
    @Builder.Default
    private boolean preferWhatsapp = true;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "reply_text", length = 2000)
    private String replyText;

    @Column(name = "replied_at")
    private Instant repliedAt;

    @Column(name = "created_at")
    private Instant createdAt;
}

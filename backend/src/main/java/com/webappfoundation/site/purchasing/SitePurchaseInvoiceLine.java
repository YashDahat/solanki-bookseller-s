package com.webappfoundation.site.purchasing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** One title on a distributor bill. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_purchase_invoice_line")
public class SitePurchaseInvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(name = "isbn13", length = 13)
    private String isbn13;

    @Column(name = "hsn_code", length = 12)
    private String hsnCode;

    @Column(name = "title", length = 200)
    private String title;

    @Column(name = "author", length = 120)
    private String author;

    @Column(name = "publisher_name", length = 120)
    private String publisher;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "mrp_rupees")
    private Integer mrpRupees;

    /** Distributor trade discount on this row, 0-100. */
    @Column(name = "discount_percent", precision = 5, scale = 2)
    private BigDecimal discountPercent;

    /** Net amount for the row as printed on the bill (INR). */
    @Column(name = "net_value_rupees", precision = 12, scale = 2)
    private BigDecimal netValue;

    /** Net purchase rate per copy as printed (INR), when the bill shows one. */
    @Column(name = "unit_net_rate", precision = 10, scale = 2)
    private BigDecimal unitNetRate;

    /** SiteBookGenre name for a brand-new book (defaults to BESTSELLERS). */
    @Column(name = "genre_code", length = 40)
    private String genreCode;

    @Column(name = "cover_image_url", length = 500)
    private String coverImageUrl;

    /** The book stock went into, set on commit. */
    @Column(name = "book_id")
    private Long bookId;

    /** ADDED (existing book) | CREATED (new book) — set on commit. */
    @Column(name = "commit_result", length = 12)
    private String commitResult;
}

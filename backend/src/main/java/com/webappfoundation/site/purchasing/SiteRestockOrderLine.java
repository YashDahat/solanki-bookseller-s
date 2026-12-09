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

/** One title on a restock purchase order, with the demand numbers behind the suggestion. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_restock_order_line")
public class SiteRestockOrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "restock_order_id", nullable = false)
    private Long restockOrderId;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "title_snapshot", nullable = false, length = 200)
    private String titleSnapshot;

    @Column(name = "author_snapshot", length = 120)
    private String authorSnapshot;

    @Column(name = "isbn13", length = 13)
    private String isbn13;

    @Column(name = "on_hand", nullable = false)
    private Integer onHand;

    @Column(name = "sold_last7", nullable = false)
    private Integer soldLast7;

    @Column(name = "suggested_qty", nullable = false)
    private Integer suggestedQty;

    @Column(name = "order_qty", nullable = false)
    private Integer orderQty;
}

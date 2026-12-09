package com.webappfoundation.site.counter;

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

/** One book line of a counter sale (title and price snapshotted at sale time). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_counter_sale_line")
public class SiteCounterSaleLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sale_id", nullable = false)
    private Long saleId;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "title_snapshot", nullable = false, length = 200)
    private String titleSnapshot;

    @Column(name = "unit_price_rupees", nullable = false)
    private Integer unitPriceRupees;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    /** True when the sale took copies off a tracked count (so a void gives them back). */
    @Column(name = "stock_deducted")
    private Boolean stockDeducted;
}

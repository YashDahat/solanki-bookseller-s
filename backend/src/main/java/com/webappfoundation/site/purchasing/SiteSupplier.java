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

import java.time.Instant;

/** A book distributor the stall restocks from (e.g. a Camp or Appa Balwant Chowk wholesaler). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_supplier")
public class SiteSupplier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "supplier_name", nullable = false, length = 120)
    private String supplierName;

    /** Market area, e.g. "Camp" or "Appa Balwant Chowk". */
    @Column(name = "market_area", length = 80)
    private String marketArea;

    @Column(name = "contact_name", length = 80)
    private String contactName;

    /** Digits only, with country code (e.g. 919822012345). */
    @Column(name = "whatsapp_number", length = 15)
    private String whatsappNumber;

    @Column(name = "contact_email", length = 120)
    private String contactEmail;

    @Column(name = "supplier_notes", length = 280)
    private String supplierNotes;

    @Column(name = "active", nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "demo", nullable = false)
    @Builder.Default
    private boolean demo = false;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}

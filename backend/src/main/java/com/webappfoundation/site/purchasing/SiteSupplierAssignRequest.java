package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** PUT /api/v1/admin/suppliers/assignments body: link books to a supplier (supplierId null = unlink). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteSupplierAssignRequest {
    private List<Long> bookIds;
    private Long supplierId;
}

package com.webappfoundation.site.common;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin shop settings (ADMIN via SecurityConfig /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/shop-settings")
public class SiteAdminShopSettingsController {

    private final SiteShopSettingService service;

    public SiteAdminShopSettingsController(SiteShopSettingService service) {
        this.service = service;
    }

    @GetMapping
    public SiteShopSetting get() {
        return service.get();
    }

    @PutMapping
    public SiteShopSetting update(@RequestBody SiteShopSettingsRequest request) {
        return service.update(request);
    }
}

package com.webappfoundation.site.common;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SiteShopSettingRepository extends JpaRepository<SiteShopSetting, Long> {
    Optional<SiteShopSetting> findFirstByOrderByIdAsc();
}

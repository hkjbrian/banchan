package com.banchan.server.menu;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DailyMenuItemRepository extends JpaRepository<DailyMenuItem, Long> {

    Optional<DailyMenuItem> findByIdAndDailyMenuStoreId(Long id, Long storeId);
}

package com.banchan.server.menu;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface DailyMenuRepository extends JpaRepository<DailyMenu, Long> {

    Optional<DailyMenu> findByStoreIdAndMenuDate(Long storeId, LocalDate menuDate);

    Optional<DailyMenu> findFirstByStoreIdAndMenuDateBeforeOrderByMenuDateDesc(Long storeId, LocalDate menuDate);
}

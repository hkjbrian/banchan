package com.banchan.server.menu;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyMenuItemRepository extends JpaRepository<DailyMenuItem, Long> {
}

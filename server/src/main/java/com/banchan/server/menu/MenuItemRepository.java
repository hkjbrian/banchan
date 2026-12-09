package com.banchan.server.menu;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    List<MenuItem> findAllByStoreId(Long storeId);

    Optional<MenuItem> findByIdAndStoreId(Long id, Long storeId);

    List<MenuItem> findAllByIdInAndStoreId(Collection<Long> ids, Long storeId);
}

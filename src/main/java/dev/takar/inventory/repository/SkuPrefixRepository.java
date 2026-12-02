package dev.takar.inventory.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkuPrefixRepository extends JpaRepository<SkuPrefixEntity, Long> {
    List<SkuPrefixEntity> findAllByOrderByCodeAsc();

    List<SkuPrefixEntity> findByActiveOrderByCodeAsc(boolean active);
}

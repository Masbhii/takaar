package dev.takar.inventory.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UnitRepository extends JpaRepository<UnitEntity, Long> {
    List<UnitEntity> findAllByOrderByCodeAsc();

    List<UnitEntity> findByActiveOrderByCodeAsc(boolean active);
}

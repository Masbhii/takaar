package dev.takar.inventory.service;

import dev.takar.inventory.domain.UnitAlreadyExistsException;
import dev.takar.inventory.domain.UnitNotFoundException;
import dev.takar.inventory.repository.UnitEntity;
import dev.takar.inventory.repository.UnitRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UnitService {

    private final UnitRepository unitRepository;
    private final Clock clock;

    public UnitService(UnitRepository unitRepository, Clock clock) {
        this.unitRepository = unitRepository;
        this.clock = clock;
    }

    public record UnitView(long id, String code, String name, boolean active, Instant createdAt, Instant updatedAt) {}

    @Transactional(readOnly = true)
    public List<UnitView> list(Boolean active) {
        List<UnitEntity> rows = active == null
                ? unitRepository.findAllByOrderByCodeAsc()
                : unitRepository.findByActiveOrderByCodeAsc(active);
        return rows.stream().map(UnitService::toView).toList();
    }

    @Transactional
    public UnitView create(String rawCode, String rawName) {
        String code = rawCode.strip().toLowerCase(Locale.ROOT);
        if (code.isEmpty() || code.length() > 16) {
            throw new IllegalArgumentException("Unit code must be between 1 and 16 characters");
        }
        String name = (rawName == null || rawName.isBlank()) ? code : rawName.strip();
        Instant now = Instant.now(clock);
        try {
            UnitEntity saved = unitRepository.saveAndFlush(new UnitEntity(code, name, now));
            return toView(saved);
        } catch (DataIntegrityViolationException e) {
            if (isUniqueViolation(e)) {
                throw new UnitAlreadyExistsException(code);
            }
            throw e;
        }
    }

    @Transactional
    public UnitView update(long id, String rawName) {
        UnitEntity entity = unitRepository.findById(id).orElseThrow(() -> new UnitNotFoundException(id));
        entity.setName(rawName.strip());
        entity.setUpdatedAt(Instant.now(clock));
        return toView(unitRepository.saveAndFlush(entity));
    }

    @Transactional
    public UnitView deactivate(long id) {
        return setActive(id, false);
    }

    @Transactional
    public UnitView reactivate(long id) {
        return setActive(id, true);
    }

    private UnitView setActive(long id, boolean active) {
        UnitEntity entity = unitRepository.findById(id).orElseThrow(() -> new UnitNotFoundException(id));
        if (entity.isActive() != active) {
            entity.setActive(active);
            entity.setUpdatedAt(Instant.now(clock));
            unitRepository.saveAndFlush(entity);
        }
        return toView(entity);
    }

    private static UnitView toView(UnitEntity e) {
        return new UnitView(e.getId(), e.getCode(), e.getName(), e.isActive(), e.getCreatedAt(), e.getUpdatedAt());
    }

    private static boolean isUniqueViolation(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SQLException sqlEx && "23505".equals(sqlEx.getSQLState())) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }
}

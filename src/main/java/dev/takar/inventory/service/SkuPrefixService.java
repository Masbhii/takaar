package dev.takar.inventory.service;

import dev.takar.inventory.domain.SkuPrefixAlreadyExistsException;
import dev.takar.inventory.domain.SkuPrefixCode;
import dev.takar.inventory.domain.SkuPrefixNotFoundException;
import dev.takar.inventory.repository.SkuPrefixEntity;
import dev.takar.inventory.repository.SkuPrefixRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SkuPrefixService {

    private final SkuPrefixRepository skuPrefixRepository;
    private final Clock clock;

    public SkuPrefixService(SkuPrefixRepository skuPrefixRepository, Clock clock) {
        this.skuPrefixRepository = skuPrefixRepository;
        this.clock = clock;
    }

    public record SkuPrefixView(
            long id,
            String code,
            String name,
            int nextNumber,
            String nextPreview,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {}

    @Transactional(readOnly = true)
    public List<SkuPrefixView> list(Boolean active) {
        List<SkuPrefixEntity> rows = active == null
                ? skuPrefixRepository.findAllByOrderByCodeAsc()
                : skuPrefixRepository.findByActiveOrderByCodeAsc(active);
        return rows.stream().map(SkuPrefixService::toView).toList();
    }

    @Transactional
    public SkuPrefixView create(String rawCode, String rawName) {
        String code = SkuPrefixCode.of(rawCode).value();
        String name = rawName.strip();
        Instant now = Instant.now(clock);
        try {
            SkuPrefixEntity saved = skuPrefixRepository.saveAndFlush(new SkuPrefixEntity(code, name, now));
            return toView(saved);
        } catch (DataIntegrityViolationException e) {
            if (isUniqueViolation(e)) {
                throw new SkuPrefixAlreadyExistsException(code);
            }
            throw e;
        }
    }

    @Transactional
    public SkuPrefixView update(long id, String rawName) {
        SkuPrefixEntity entity = skuPrefixRepository.findById(id).orElseThrow(() -> new SkuPrefixNotFoundException(id));
        entity.setName(rawName.strip());
        entity.setUpdatedAt(Instant.now(clock));
        return toView(skuPrefixRepository.saveAndFlush(entity));
    }

    @Transactional
    public SkuPrefixView deactivate(long id) {
        return setActive(id, false);
    }

    @Transactional
    public SkuPrefixView reactivate(long id) {
        return setActive(id, true);
    }

    private SkuPrefixView setActive(long id, boolean active) {
        SkuPrefixEntity entity = skuPrefixRepository.findById(id).orElseThrow(() -> new SkuPrefixNotFoundException(id));
        if (entity.isActive() != active) {
            entity.setActive(active);
            entity.setUpdatedAt(Instant.now(clock));
            skuPrefixRepository.saveAndFlush(entity);
        }
        return toView(entity);
    }

    private static SkuPrefixView toView(SkuPrefixEntity e) {
        int nextNum = Math.max(1, e.getNextNumber());
        String preview = SkuPrefixCode.of(e.getCode()).formatSku(nextNum).value();
        return new SkuPrefixView(
                e.getId(),
                e.getCode(),
                e.getName(),
                nextNum,
                preview,
                e.isActive(),
                e.getCreatedAt(),
                e.getUpdatedAt());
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

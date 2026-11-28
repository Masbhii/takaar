package dev.takar.inventory.service;

import dev.takar.inventory.domain.Idempotency;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.repository.ItemRepository;
import dev.takar.inventory.repository.StockQueryRepository;
import dev.takar.inventory.repository.StockQueryRepository.MovementLedgerRow;
import dev.takar.inventory.repository.StockWriteRepository;
import dev.takar.inventory.repository.StockWriteRepository.MovementResult;
import dev.takar.inventory.repository.StockWriteRepository.ReplayRequiredException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MovementService {

    private static final int MAX_REPLAY_ATTEMPTS = 3;

    private final StockWriteRepository stockWriteRepository;
    private final StockQueryRepository stockQueryRepository;
    private final ItemRepository itemRepository;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public MovementService(
            StockWriteRepository stockWriteRepository,
            StockQueryRepository stockQueryRepository,
            ItemRepository itemRepository,
            PlatformTransactionManager txManager) {
        this.stockWriteRepository = stockWriteRepository;
        this.stockQueryRepository = stockQueryRepository;
        this.itemRepository = itemRepository;

        this.writeTx = new TransactionTemplate(txManager);
        this.writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        this.readTx = new TransactionTemplate(txManager);
        this.readTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTx.setReadOnly(true);
    }

    public record MovementView(
            long movementId,
            long itemId,
            MovementType type,
            int delta,
            int balanceAfter,
            Instant createdAt,
            boolean replayed) {
        static MovementView from(MovementResult r) {
            return new MovementView(
                    r.movementId(), r.itemId(), r.type(), r.delta(), r.balanceAfter(), r.createdAt(), r.replayed());
        }
    }

    public record MovementLedgerView(
            long id,
            long itemId,
            String sku,
            MovementType type,
            int delta,
            int balanceAfter,
            String reason,
            String reference,
            String actor,
            Instant createdAt) {}

    public MovementView applyMovement(
            long itemId,
            MovementType type,
            int quantity,
            String reason,
            String reference,
            String actor,
            String idempotencyKey) {
        return MovementView.from(apply(itemId, type, quantity, reason, reference, actor, idempotencyKey));
    }

    /**
     * Applies a stock movement atomically with idempotency support.
     * On a concurrent duplicate idempotency key, the first transaction rolls back completely and the
     * persisted result is re-read in a fresh transaction (D5, D16).
     */
    public MovementResult apply(
            long itemId,
            MovementType type,
            int quantity,
            String reason,
            String reference,
            String actor,
            String idempotencyKey) {
        int delta = type.signedDelta(quantity);
        String requestHash =
                idempotencyKey == null ? null : Idempotency.requestHash(itemId, type, quantity, reason, reference);
        return applyWithSignedDelta(itemId, type, delta, reason, reference, actor, idempotencyKey, requestHash);
    }

    @Transactional(readOnly = true)
    public PageView<MovementLedgerView> listMovements(
            Long itemId, MovementType type, Instant from, Instant to, String cursor, Integer limit) {
        if (itemId != null && !itemRepository.existsById(itemId)) {
            throw new ItemNotFoundException(itemId);
        }
        int pageSize = PaginationHelper.normalizeLimit(limit);
        Long cursorId = PaginationHelper.decodeCursor(cursor);
        List<MovementLedgerView> rows =
                stockQueryRepository.findMovements(itemId, type, from, to, cursorId, pageSize + 1).stream()
                        .map(MovementService::toLedgerView)
                        .toList();
        return PaginationHelper.toPage(rows, pageSize, MovementLedgerView::id);
    }

    private MovementResult applyWithSignedDelta(
            long itemId,
            MovementType type,
            int delta,
            String reason,
            String reference,
            String actor,
            String idempotencyKey,
            String requestHash) {
        for (int attempt = 0; attempt < MAX_REPLAY_ATTEMPTS; attempt++) {
            try {
                MovementResult result = writeTx.execute(status -> stockWriteRepository.applyInCurrentTransaction(
                        itemId, type, delta, reason, reference, actor, idempotencyKey, requestHash));
                if (result != null) {
                    return result;
                }
            } catch (ReplayRequiredException e) {
                Optional<MovementResult> replayed = readTx.execute(
                        status -> stockWriteRepository.findByIdempotencyKey(idempotencyKey, requestHash));
                if (replayed != null && replayed.isPresent()) {
                    return replayed.get();
                }
            }
        }
        throw new IllegalStateException("Could not settle idempotent stock movement after retries");
    }

    private static MovementLedgerView toLedgerView(MovementLedgerRow row) {
        return new MovementLedgerView(
                row.id(),
                row.itemId(),
                row.sku(),
                row.type(),
                row.delta(),
                row.balanceAfter(),
                row.reason(),
                row.reference(),
                row.actor(),
                row.createdAt());
    }
}

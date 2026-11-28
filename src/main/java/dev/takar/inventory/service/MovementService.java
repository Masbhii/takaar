package dev.takar.inventory.service;

import dev.takar.inventory.domain.Idempotency;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.repository.StockWriteRepository;
import dev.takar.inventory.repository.StockWriteRepository.MovementResult;
import dev.takar.inventory.repository.StockWriteRepository.ReplayRequiredException;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MovementService {

    private static final int MAX_REPLAY_ATTEMPTS = 3;

    private final StockWriteRepository stockWriteRepository;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public MovementService(StockWriteRepository stockWriteRepository, PlatformTransactionManager txManager) {
        this.stockWriteRepository = stockWriteRepository;

        this.writeTx = new TransactionTemplate(txManager);
        this.writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        this.readTx = new TransactionTemplate(txManager);
        this.readTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTx.setReadOnly(true);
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
}

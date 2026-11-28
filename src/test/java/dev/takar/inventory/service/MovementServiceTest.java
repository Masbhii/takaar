package dev.takar.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.repository.ItemRepository;
import dev.takar.inventory.repository.StockQueryRepository;
import dev.takar.inventory.repository.StockWriteRepository;
import dev.takar.inventory.repository.StockWriteRepository.MovementResult;
import dev.takar.inventory.repository.StockWriteRepository.ReplayRequiredException;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

class MovementServiceTest {

    @Test
    void rollsBackAndReplaysInFreshTransactionWhenConcurrentDuplicateWins() {
        StockWriteRepository repo = mock(StockWriteRepository.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(inv -> new SimpleTransactionStatus());

        MovementResult replayed =
                new MovementResult(42L, 7L, MovementType.OUT, -5, 45, Instant.parse("2026-11-28T00:00:00Z"), true);

        when(repo.applyInCurrentTransaction(
                        eq(7L),
                        eq(MovementType.OUT),
                        eq(-5),
                        anyString(),
                        anyString(),
                        eq("staff"),
                        eq("same-key-1234"),
                        anyString()))
                .thenThrow(new ReplayRequiredException());
        when(repo.findByIdempotencyKey(eq("same-key-1234"), anyString())).thenReturn(Optional.of(replayed));

        MovementService service =
                new MovementService(repo, mock(StockQueryRepository.class), mock(ItemRepository.class), txManager);
        MovementResult actual = service.apply(7L, MovementType.OUT, 5, "sale", "INV-1", "staff", "same-key-1234");

        assertThat(actual).isEqualTo(replayed);
        assertThat(actual.replayed()).isTrue();
        verify(txManager, times(1)).rollback(any(TransactionStatus.class));
        verify(txManager, times(1)).commit(any(TransactionStatus.class));
        verify(repo, times(1))
                .applyInCurrentTransaction(
                        anyLong(), any(), anyInt(), anyString(), anyString(), anyString(), anyString(), anyString());
        verify(repo, times(1)).findByIdempotencyKey(eq("same-key-1234"), anyString());
    }
}

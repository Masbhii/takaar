package dev.takar.inventory.service;

import dev.takar.inventory.domain.OpnameException;
import dev.takar.inventory.domain.OpnameNotFoundException;
import dev.takar.inventory.domain.OpnamePlanner;
import dev.takar.inventory.repository.OpnameStatus;
import dev.takar.inventory.repository.StockQueryRepository;
import dev.takar.inventory.repository.StockQueryRepository.OpnameLineDetailRow;
import dev.takar.inventory.repository.StockQueryRepository.OpnameSessionRow;
import dev.takar.inventory.repository.StockWriteRepository;
import dev.takar.inventory.repository.StockWriteRepository.MovementResult;
import dev.takar.inventory.repository.StockWriteRepository.OpnameCountResult;
import dev.takar.inventory.service.MovementService.MovementView;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OpnameService {

    private final StockWriteRepository stockWriteRepository;
    private final StockQueryRepository stockQueryRepository;

    public OpnameService(StockWriteRepository stockWriteRepository, StockQueryRepository stockQueryRepository) {
        this.stockWriteRepository = stockWriteRepository;
        this.stockQueryRepository = stockQueryRepository;
    }

    public record OpnameSessionView(
            long id,
            String name,
            String status,
            String createdBy,
            Instant createdAt,
            String completedBy,
            Instant completedAt) {}

    public record OpnameLineView(
            long itemId,
            String sku,
            String itemName,
            int systemQty,
            int countedQty,
            int variance,
            String countedBy,
            Instant countedAt) {}

    public record OpnameSessionDetailView(OpnameSessionView session, List<OpnameLineView> lines) {}

    public record OpnameCountView(long itemId, int systemQty, int countedQty, int variance) {}

    public record OpnamePreviewView(
            long sessionId,
            boolean canComplete,
            List<OpnamePlanner.Adjustment> adjustments,
            List<OpnamePlanner.Conflict> conflicts) {}

    public record OpnameCompletionView(OpnameSessionView session, List<MovementView> adjustments) {}

    @Transactional
    public long openSession(String name, String actor) {
        return stockWriteRepository.openOpnameSession(name.strip(), actor);
    }

    @Transactional
    public OpnameSessionView openSessionView(String name, String actor) {
        long id = openSession(name, actor);
        return toSessionView(
                stockQueryRepository.findOpnameSession(id).orElseThrow(() -> new OpnameNotFoundException(id)));
    }

    @Transactional(readOnly = true)
    public PageView<OpnameSessionView> listSessions(String cursor, Integer limit) {
        int pageSize = PaginationHelper.normalizeLimit(limit);
        Long cursorId = PaginationHelper.decodeCursor(cursor);
        List<OpnameSessionView> rows = stockQueryRepository.findOpnameSessions(cursorId, pageSize + 1).stream()
                .map(OpnameService::toSessionView)
                .toList();
        return PaginationHelper.toPage(rows, pageSize, OpnameSessionView::id);
    }

    @Transactional(readOnly = true)
    public OpnameSessionDetailView getSessionDetail(long sessionId) {
        OpnameSessionRow session = stockQueryRepository
                .findOpnameSession(sessionId)
                .orElseThrow(() -> new OpnameNotFoundException(sessionId));
        List<OpnameLineView> lines = stockQueryRepository.findOpnameLines(sessionId).stream()
                .map(OpnameService::toLineView)
                .toList();
        return new OpnameSessionDetailView(toSessionView(session), lines);
    }

    @Transactional
    public OpnameCountResult recordCount(long sessionId, long itemId, int countedQty, String actor) {
        return stockWriteRepository.recordOpnameCount(sessionId, itemId, countedQty, actor);
    }

    @Transactional
    public OpnameCountView recordCountView(long sessionId, long itemId, int countedQty, String actor) {
        OpnameCountResult r = recordCount(sessionId, itemId, countedQty, actor);
        return new OpnameCountView(r.itemId(), r.systemQty(), r.countedQty(), r.variance());
    }

    /**
     * Dry-run preview of opname completion using {@link OpnamePlanner} without writing anything.
     * Inactive items are excluded from {@code currentBalances} so preview conflicts match completion conflicts 1:1.
     */
    @Transactional(readOnly = true)
    public OpnamePreviewView preview(long sessionId) {
        OpnameSessionRow session = stockQueryRepository
                .findOpnameSession(sessionId)
                .orElseThrow(() -> new OpnameNotFoundException(sessionId));
        if (session.status() != OpnameStatus.OPEN) {
            throw new OpnameException("OPNAME_NOT_OPEN", "Opname session is not open");
        }

        List<OpnameLineDetailRow> rows = stockQueryRepository.findOpnameLines(sessionId);
        List<OpnamePlanner.Line> lines = rows.stream()
                .map(r -> new OpnamePlanner.Line(r.itemId(), r.systemQty(), r.countedQty()))
                .toList();
        Map<Long, Integer> activeBalances = new HashMap<>();
        for (OpnameLineDetailRow row : rows) {
            if (row.itemActive()) {
                activeBalances.put(row.itemId(), row.currentQty());
            }
        }

        OpnamePlanner.Plan plan = OpnamePlanner.plan(lines, activeBalances);
        return new OpnamePreviewView(sessionId, plan.ok(), plan.adjustments(), plan.conflicts());
    }

    @Transactional
    public List<MovementResult> completeSession(long sessionId, String actor) {
        return stockWriteRepository.completeOpnameSession(sessionId, actor);
    }

    @Transactional
    public OpnameCompletionView completeSessionView(long sessionId, String actor) {
        List<MovementView> adjustments = completeSession(sessionId, actor).stream()
                .map(MovementView::from)
                .toList();
        OpnameSessionRow session = stockQueryRepository
                .findOpnameSession(sessionId)
                .orElseThrow(() -> new OpnameNotFoundException(sessionId));
        return new OpnameCompletionView(toSessionView(session), adjustments);
    }

    @Transactional
    public OpnameSessionView cancelSession(long sessionId, String actor) {
        return toSessionView(stockQueryRepository.cancelOpnameSession(sessionId, actor));
    }

    private static OpnameSessionView toSessionView(OpnameSessionRow row) {
        return new OpnameSessionView(
                row.id(),
                row.name(),
                row.status().name(),
                row.createdBy(),
                row.createdAt(),
                row.completedBy(),
                row.completedAt());
    }

    private static OpnameLineView toLineView(OpnameLineDetailRow row) {
        return new OpnameLineView(
                row.itemId(),
                row.sku(),
                row.itemName(),
                row.systemQty(),
                row.countedQty(),
                row.countedQty() - row.systemQty(),
                row.countedBy(),
                row.countedAt());
    }
}

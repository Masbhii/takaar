package dev.takar.inventory.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Plans the stock adjustments for a completed stock opname.
 * variance = counted - systemQtyAtCount, applied to the CURRENT balance so that real movements after the count survive.
 * If any adjustment would push a balance below zero, the whole plan is a conflict (nothing is applied; recount required).
 */
public final class OpnamePlanner {
    private OpnamePlanner() {}

    public record Line(long itemId, int systemQtyAtCount, int countedQty) {
        public Line {
            if (systemQtyAtCount < 0 || countedQty < 0)
                throw new IllegalArgumentException("quantities must not be negative");
        }

        public int variance() {
            return countedQty - systemQtyAtCount;
        }
    }

    public record Adjustment(long itemId, int delta) {}

    public record Conflict(long itemId, int variance, Integer available) {}

    public record Plan(List<Adjustment> adjustments, List<Conflict> conflicts) {
        public boolean ok() {
            return conflicts.isEmpty();
        }
    }

    public static Plan plan(List<Line> lines, Map<Long, Integer> currentBalances) {
        List<Adjustment> adjustments = new ArrayList<>();
        List<Conflict> conflicts = new ArrayList<>();
        for (Line line : lines) {
            int variance = line.variance();
            if (variance == 0) continue;
            Integer current = currentBalances.get(line.itemId());
            if (current == null) {
                conflicts.add(new Conflict(line.itemId(), variance, null));
                continue;
            }
            try {
                StockRules.apply(current, variance);
                adjustments.add(new Adjustment(line.itemId(), variance));
            } catch (InsufficientStockException e) {
                conflicts.add(new Conflict(line.itemId(), variance, current));
            }
        }
        return new Plan(List.copyOf(adjustments), List.copyOf(conflicts));
    }
}

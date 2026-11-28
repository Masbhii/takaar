package dev.takar.inventory.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class LedgerAssertions {

    private LedgerAssertions() {}

    /**
     * Verifies the two global ledger invariants (D3):
     * 1. items.quantity == COALESCE(SUM(stock_movements.delta), 0) for every item.
     * 2. stock_movements.balance_after forms an unbroken chain per item ordered by id.
     */
    public static void assertLedgerConsistent(JdbcClient jdbcClient) {
        List<String> mismatches = jdbcClient.sql("""
                        SELECT i.id || ':qty=' || i.quantity || ',sum=' || COALESCE(SUM(m.delta), 0)
                        FROM items i
                        LEFT JOIN stock_movements m ON m.item_id = i.id
                        GROUP BY i.id
                        HAVING i.quantity <> COALESCE(SUM(m.delta), 0)
                        """).query(String.class).list();
        assertThat(mismatches).as("items.quantity must equal SUM(delta)").isEmpty();

        long brokenChainCount = jdbcClient.sql("""
                        SELECT count(*) FROM (
                            SELECT balance_after - delta AS prev,
                                   lag(balance_after, 1, 0) OVER (PARTITION BY item_id ORDER BY id) AS lastbal
                            FROM stock_movements
                        ) t
                        WHERE prev <> lastbal
                        """).query(Long.class).single();
        assertThat(brokenChainCount).as("balance_after chain must be unbroken").isZero();
    }
}

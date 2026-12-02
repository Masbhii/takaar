package dev.takar.inventory.service;

import dev.takar.inventory.domain.CsvFormatter;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.domain.StockRules;
import dev.takar.inventory.repository.StockQueryRepository;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CsvExportService {

    public static final int MAX_EXPORT_ROWS = 50_000;

    private final StockQueryRepository stockQueryRepository;

    public CsvExportService(StockQueryRepository stockQueryRepository) {
        this.stockQueryRepository = stockQueryRepository;
    }

    @Transactional(readOnly = true)
    public void exportItemsCsv(String q, Boolean lowStock, Boolean active, OutputStream out) {
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        try {
            writer.write(CsvFormatter.row(
                    "id", "sku", "name", "unit", "quantity", "reorderLevel", "lowStock", "active", "updatedAt"));
            stockQueryRepository.streamItemsForExport(q, lowStock, active, MAX_EXPORT_ROWS, row -> {
                try {
                    writer.write(CsvFormatter.row(
                            CsvFormatter.raw(row.id()),
                            CsvFormatter.raw(row.sku()),
                            CsvFormatter.text(row.name()),
                            CsvFormatter.text(row.unit()),
                            CsvFormatter.raw(row.quantity()),
                            CsvFormatter.raw(row.reorderLevel()),
                            CsvFormatter.raw(StockRules.isLow(row.quantity(), row.reorderLevel())),
                            CsvFormatter.raw(row.active()),
                            CsvFormatter.raw(row.updatedAt())));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to stream items CSV", e);
        }
    }

    @Transactional(readOnly = true)
    public void exportMovementsCsv(Long itemId, MovementType type, Instant from, Instant to, OutputStream out) {
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        try {
            writer.write(CsvFormatter.row(
                    "id",
                    "createdAt",
                    "sku",
                    "itemName",
                    "type",
                    "delta",
                    "balanceAfter",
                    "actor",
                    "reason",
                    "reference"));
            stockQueryRepository.streamMovementsForExport(itemId, type, from, to, MAX_EXPORT_ROWS, row -> {
                try {
                    writer.write(CsvFormatter.row(
                            CsvFormatter.raw(row.id()),
                            CsvFormatter.raw(row.createdAt()),
                            CsvFormatter.raw(row.sku()),
                            CsvFormatter.text(row.itemName()),
                            CsvFormatter.raw(row.type().name()),
                            CsvFormatter.raw(row.delta()),
                            CsvFormatter.raw(row.balanceAfter()),
                            CsvFormatter.text(row.actor()),
                            CsvFormatter.text(row.reason()),
                            CsvFormatter.text(row.reference())));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to stream movements CSV", e);
        }
    }
}

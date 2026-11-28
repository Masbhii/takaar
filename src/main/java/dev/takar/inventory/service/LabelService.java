package dev.takar.inventory.service;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.domain.Code128;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.LabelLayout;
import dev.takar.inventory.domain.LabelLimitExceededException;
import dev.takar.inventory.pdf.LabelData;
import dev.takar.inventory.pdf.LabelPdfRenderer;
import dev.takar.inventory.pdf.LabelType;
import dev.takar.inventory.repository.ItemEntity;
import dev.takar.inventory.repository.ItemRepository;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LabelService {

    public static final int MAX_LABELS_PER_REQUEST = 500;
    public static final int MAX_COPIES = 100;

    private final ItemRepository itemRepository;
    private final LabelPdfRenderer pdfRenderer;
    private final AppProperties properties;

    public LabelService(ItemRepository itemRepository, LabelPdfRenderer pdfRenderer, AppProperties properties) {
        this.itemRepository = itemRepository;
        this.pdfRenderer = pdfRenderer;
        this.properties = properties;
    }

    public record PreparedLabelBatch(List<LabelData> labels, LabelType type, int startPosition, LabelLayout layout) {}

    @Transactional(readOnly = true)
    public PreparedLabelBatch prepareBatch(List<Long> itemIds, int copies, LabelType type, int startPosition) {
        if (itemIds == null || itemIds.isEmpty()) {
            throw new IllegalArgumentException("itemIds must contain at least one item id");
        }
        if (copies < 1 || copies > MAX_COPIES) {
            throw new IllegalArgumentException("copies must be between 1 and " + MAX_COPIES);
        }
        if (startPosition < 0) {
            throw new IllegalArgumentException("startPosition must not be negative");
        }
        if (type == null) {
            throw new IllegalArgumentException("type is required");
        }

        long totalLong = (long) itemIds.size() * copies;
        if (totalLong > MAX_LABELS_PER_REQUEST) {
            throw new LabelLimitExceededException((int) Math.min(totalLong, Integer.MAX_VALUE), MAX_LABELS_PER_REQUEST);
        }

        Set<Long> distinctIds = new LinkedHashSet<>(itemIds);
        Map<Long, ItemEntity> foundById = itemRepository.findAllById(distinctIds).stream()
                .collect(Collectors.toMap(ItemEntity::getId, Function.identity()));

        List<Long> missing =
                distinctIds.stream().filter(id -> !foundById.containsKey(id)).toList();
        if (!missing.isEmpty()) {
            throw new ItemNotFoundException(missing.get(0));
        }

        List<LabelData> labels = new ArrayList<>((int) totalLong);
        for (Long id : itemIds) {
            ItemEntity item = foundById.get(id);
            if (type == LabelType.CODE128 && !Code128.encodable(item.getSku())) {
                throw new IllegalArgumentException("SKU '" + item.getSku() + "' cannot be encoded as Code 128");
            }
            LabelData data = new LabelData(item.getSku(), item.getName(), item.isActive());
            for (int c = 0; c < copies; c++) {
                labels.add(data);
            }
        }

        return new PreparedLabelBatch(List.copyOf(labels), type, startPosition, properties.labelLayout());
    }

    public void renderToStream(PreparedLabelBatch batch, OutputStream out) {
        try {
            pdfRenderer.render(batch.labels(), batch.type(), batch.startPosition(), batch.layout(), out);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to render label PDF", e);
        }
    }
}

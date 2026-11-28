package dev.takar.inventory.service;

import dev.takar.inventory.repository.StockWriteRepository;
import dev.takar.inventory.repository.StockWriteRepository.MovementResult;
import dev.takar.inventory.repository.StockWriteRepository.OpnameCountResult;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OpnameService {

    private final StockWriteRepository stockWriteRepository;

    public OpnameService(StockWriteRepository stockWriteRepository) {
        this.stockWriteRepository = stockWriteRepository;
    }

    @Transactional
    public long openSession(String name, String actor) {
        return stockWriteRepository.openOpnameSession(name, actor);
    }

    @Transactional
    public OpnameCountResult recordCount(long sessionId, long itemId, int countedQty, String actor) {
        return stockWriteRepository.recordOpnameCount(sessionId, itemId, countedQty, actor);
    }

    @Transactional
    public List<MovementResult> completeSession(long sessionId, String actor) {
        return stockWriteRepository.completeOpnameSession(sessionId, actor);
    }
}

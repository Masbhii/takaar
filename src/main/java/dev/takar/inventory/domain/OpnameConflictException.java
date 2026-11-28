package dev.takar.inventory.domain;

import java.util.List;

public class OpnameConflictException extends OpnameException {
    private static final long serialVersionUID = 1L;
    private final transient List<OpnamePlanner.Conflict> conflicts;

    public OpnameConflictException(List<OpnamePlanner.Conflict> conflicts) {
        super("OPNAME_CONFLICT", "Opname completion failed due to stock conflicts: " + conflicts);
        this.conflicts = List.copyOf(conflicts);
    }

    public List<OpnamePlanner.Conflict> conflicts() {
        return conflicts;
    }
}

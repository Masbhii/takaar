package dev.takar.inventory.service;

import java.util.List;

public record PageView<T>(List<T> items, String nextCursor) {}

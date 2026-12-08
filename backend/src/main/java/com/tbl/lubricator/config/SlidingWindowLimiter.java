package com.tbl.lubricator.config;

import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Allows at most {@code max} calls per key in any {@code windowMs}. In memory, per server instance. */
public class SlidingWindowLimiter {
    private final int max;
    private final long windowMs;
    private final ConcurrentHashMap<String, ArrayDeque<Long>> hits = new ConcurrentHashMap<>();
    private final AtomicLong calls = new AtomicLong();

    public SlidingWindowLimiter(int max, long windowMs) {
        this.max = max;
        this.windowMs = windowMs;
    }

    public boolean allow(String key) {
        long now = System.currentTimeMillis();
        if (calls.incrementAndGet() % 1000 == 0) sweep(now);
        ArrayDeque<Long> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
            if (q.size() >= max) return false;
            q.addLast(now);
            return true;
        }
    }

    private void sweep(long now) {
        hits.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                while (!e.getValue().isEmpty() && now - e.getValue().peekFirst() > windowMs) e.getValue().pollFirst();
                return e.getValue().isEmpty();
            }
        });
    }
}

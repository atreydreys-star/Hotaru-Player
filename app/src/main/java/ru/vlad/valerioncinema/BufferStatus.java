package ru.vlad.valerioncinema;

final class BufferStatus {
    static final int TARGET_MS = 45_000;

    static boolean canPrefetch(boolean ready, boolean playing, boolean loading, long bufferedMs, boolean active) {
        // Leave bandwidth to the foreground request after a cold start or a seek.
        return ready && (!playing || !loading || bufferedMs >= (active ? 3500 : 7000));
    }

    static String describe(long cacheCapacity, long storedBytes, long bufferedMs, long remainingMs) {
        String disk = cacheCapacity > 0 ? "Кэш впереди " + percent(storedBytes, cacheCapacity) : "";
        long targetMs = remainingMs < 0 ? TARGET_MS : Math.min(remainingMs, TARGET_MS);
        if (targetMs == 0) return disk;
        String memory = "Буфер " + percent(bufferedMs, targetMs);
        return disk.isEmpty() ? memory : disk + " · " + memory;
    }

    private static String percent(long available, long target) {
        if (available <= 0) return "0%";
        if (available >= target) return "100%";
        long value = 100 * available / target;
        if (value > 0) return value + "%";
        long tenth = Math.max(1, 1000 * available / target);
        return "0," + tenth + "%";
    }
}

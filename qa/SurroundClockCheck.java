package ru.vlad.valerioncinema;

/** Runs on a desktop JDK against the same clock class used in the projector APK. */
public final class SurroundClockCheck {
    private static void equal(long actual, long expected) {
        if (actual != expected) throw new AssertionError(actual + " != " + expected);
    }

    public static void main(String[] args) {
        SurroundClock clock = new SurroundClock();
        long base = 1_231_296_000L;
        clock.playing(true, 0);
        equal(clock.position(base, 0), SurroundClock.UNSET);
        clock.wrote(base, base + 32_000, 0);
        for (int packet = 1; packet <= 100; packet++) {
            long t = packet * 32_000L;
            long hardware = base + t + (packet > 10 ? 6_300_000 : 0);
            equal(clock.position(hardware, t), base + t);
            clock.wrote(base + t, base + t + 32_000, t);
        }
        clock.playing(false, 3_200_000);
        equal(clock.position(base, 9_000_000), base + 3_200_000);
        clock.playing(true, 9_000_000);
        equal(clock.position(base + 30_000_000, 10_000_000), base + 3_232_000);
        clock.wrote(base + 3_232_000, base + 3_264_000, 20_000_000);
        equal(clock.position(SurroundClock.UNSET, 20_001_000), base + 3_233_000);
        clock.reset();
        equal(clock.position(base, 20_002_000), SurroundClock.UNSET);
        clock.wrote(80_000, 112_000, 20_002_000);
        equal(clock.position(base, 20_003_000), 81_000);
        System.out.println("Verified clock jumps, paused time, underrun, and backwards seek.");
    }
}

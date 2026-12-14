package ru.vlad.valerioncinema;

/** Presentation clock for the VisionMaster's encoded output. Times are in microseconds. */
final class SurroundClock {
    static final long UNSET = Long.MIN_VALUE;
    private long position = UNSET, writtenEnd = UNSET, lastSample;
    private boolean running;
    private float speed = 1f;

    void wrote(long start, long end, long now) {
        if (position == UNSET) {
            position = start;
            lastSample = now;
        } else {
            // Account for elapsed time against the old tail before extending it after an underrun.
            position(UNSET, now);
        }
        writtenEnd = Math.max(writtenEnd, end);
    }

    void playing(boolean value, long now) {
        if (value == running) return;
        position(UNSET, now);
        running = value;
        lastSample = now;
    }

    void speed(float value, long now) {
        position(UNSET, now);
        speed = value;
    }

    long position(long hardware, long now) {
        if (position == UNSET || !running) return position;
        long elapsed = Math.max(0, now - lastSample);
        lastSample = now;
        long next = position + (long) (elapsed * (double) speed);
        if (hardware != UNSET) {
            long error = hardware - next;
            // Follow small, persistent differences between the physical and system clocks.
            // A seek or an invalid HDMI timestamp must never move video several frames at once.
            if (Math.abs(error) <= 250_000) {
                long correction = elapsed / 40;
                next += Math.max(-correction, Math.min(correction, error));
            }
        }
        position = Math.max(position, Math.min(next, writtenEnd));
        return position;
    }

    boolean hasWrittenAudio() { return writtenEnd != UNSET; }

    void reset() {
        position = writtenEnd = UNSET;
    }
}

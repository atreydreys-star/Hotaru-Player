package ru.vlad.valerioncinema;

/** One immutable snapshot shared by the disk reader, eviction policy and size preview. */
final class CacheBudget {
    static final long MIB = 1024L * 1024L;
    static final long CHUNK = 4 * MIB;
    static final int[] SIZES = {100,200,300,400,500,600,700,800,900,1024,2048,3072};
    static final int[] BACK = {0,5,10,15,30,45,60,90,120,180,300};
    static final int DEFAULT_SIZE=index(SIZES,1024,0);
    static final int DEFAULT_BACK=index(BACK,30,0);
    static final CacheBudget DEFAULT = new CacheBudget(1024, 30);
    static final CacheBudget MEMORY_ONLY=new CacheBudget();
    final int sizeMiB, seconds;
    final long bytes, capacity, backLimit;

    CacheBudget(int sizeMiB, int seconds) {
        this.sizeMiB = SIZES[index(SIZES, sizeMiB, DEFAULT_SIZE)];
        this.seconds = BACK[index(BACK, seconds, DEFAULT_BACK)];
        bytes = this.sizeMiB * MIB;
        // Space for one unfinished fragment and the fragment crossing the cursor.
        capacity = bytes - 2 * CHUNK;
        // Leave room for Media3's 48 MiB queue and at least two more fragments.
        backLimit = this.seconds == 0 ? 0 : Math.min(capacity * 2 / 3, capacity - 56 * MIB);
    }

    private CacheBudget(){sizeMiB=seconds=0;bytes=capacity=backLimit=0;}

    static int index(int[] choices, int value, int fallback) {
        for (int i = 0; i < choices.length; i++) if (choices[i] == value) return i;
        return fallback;
    }
    static String sizeLabel(int mb) { return mb>=1024 && mb%1024==0 ? mb/1024+" ГБ" : mb + " МБ"; }
    static String timeLabel(int seconds) {
        if (seconds == 0) return "0 с";
        if (seconds < 60) return seconds + " с";
        return seconds / 60 + " мин" + (seconds % 60 == 0 ? "" : " " + seconds % 60 + " с");
    }
    String summary() { return sizeLabel(sizeMiB) + "  ·  " + (seconds == 0 ? "Без запаса назад" : timeLabel(seconds) + " назад"); }
    long backMs() { return seconds * 1000L; }
    long estimateBack(long fileBytes, long durationMs) {
        if (seconds == 0) return 0;
        if (fileBytes <= 0 || durationMs <= 0) return -1;
        return Math.round(fileBytes * (Math.min(backMs(), durationMs) / (double) durationMs));
    }
}

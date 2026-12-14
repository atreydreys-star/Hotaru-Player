package ru.vlad.valerioncinema;

import androidx.media3.common.C;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SeekPoint;
import androidx.media3.extractor.TrackAwareSeekMap;
import java.util.Arrays;
import java.util.NavigableSet;
import java.util.function.LongFunction;

/** Byte boundaries of keyframes, sampled once from the container's seek index. */
final class MovieTimeIndex {
    static final long[] EMPTY = new long[0];
    private static final int MAX_INTERVALS = 2048;
    private final long[] bytes, timesMs;
    private final long durationMs;

    private MovieTimeIndex(long[] bytes, long[] timesMs, long durationMs) {
        this.bytes = bytes;
        this.timesMs = timesMs;
        this.durationMs = durationMs;
    }

    static MovieTimeIndex from(SeekMap map, int videoTrack) {
        long durationUs = map.getDurationUs();
        if (!map.isSeekable() || map.isEstimated() || durationUs <= 0) return null;
        MovieTimeIndex common = sample(durationUs, map::getSeekPoints);
        if (common != null || videoTrack == C.INDEX_UNSET || !(map instanceof TrackAwareSeekMap)) return common;
        TrackAwareSeekMap perTrack = (TrackAwareSeekMap) map;
        return perTrack.isSeekable(videoTrack)
                ? sample(durationUs, time -> perTrack.getSeekPoints(time, videoTrack))
                : null;
    }

    private static MovieTimeIndex sample(long durationUs, LongFunction<SeekMap.SeekPoints> seekPoints) {
        int steps = (int) Math.min(MAX_INTERVALS, Math.max(1, durationUs / 1_000_000));
        long[] bytes = new long[steps + 1], times = new long[steps + 1];
        int count = 0;
        for (int i = 0; i <= steps; i++) {
            long sampleUs = (durationUs / steps) * i + (durationUs % steps) * i / steps;
            SeekPoint point = seekPoints.apply(sampleUs).first;
            if (point.timeUs < 0 && count == 0) continue;
            long ms = point.timeUs / 1000;
            if (point.position < 0 || point.timeUs < 0 || point.timeUs > durationUs) return null;
            if (count > 0) {
                if (point.position == bytes[count - 1] && ms == times[count - 1]) continue;
                if (point.position <= bytes[count - 1] || ms <= times[count - 1]) return null;
            }
            bytes[count] = point.position;
            times[count++] = ms;
        }
        return count < 2 ? null : new MovieTimeIndex(Arrays.copyOf(bytes, count),
                Arrays.copyOf(times, count), durationUs / 1000);
    }

    long byteAtOrBefore(long timeMs) {
        int point = Arrays.binarySearch(timesMs, timeMs);
        if (point < 0) point = -point - 2;
        return point < 0 ? 0 : bytes[point];
    }

    long byteAtOrAfter(long timeMs, long fileSize) {
        int point = Arrays.binarySearch(timesMs, timeMs);
        if (point < 0) point = -point - 1;
        return point == bytes.length ? fileSize : bytes[point];
    }

    /** The input and output consist of half-open ranges. Never join across a missing fragment. */
    long[] downloaded(NavigableSet<CacheSpan> spans, long fileSize) {
        if (spans.isEmpty() || fileSize <= 0) return EMPTY;
        long[] result = new long[spans.size() * 2];
        long start = -1, end = -1;
        int used = 0;
        for (CacheSpan span : spans) {
            if (span.position > end) {
                if (start >= 0) used = append(start, end, fileSize, result, used);
                start = span.position;
            }
            end = Math.max(end, span.position + span.length);
        }
        used = append(start, end, fileSize, result, used);
        return used == 0 ? EMPTY : Arrays.copyOf(result, used);
    }

    private int append(long start, long end, long size, long[] result, int index) {
        int first = Arrays.binarySearch(bytes, start);
        if (first < 0) first = -first - 1;
        if (first == bytes.length) return index;
        int last = Arrays.binarySearch(bytes, end);
        if (last < 0) last = -last - 2;
        if (last < first) return index;
        long from = start == 0 ? 0 : timesMs[first];
        long to = end >= size ? durationMs : timesMs[last];
        if (to > from) {
            result[index++] = from;
            result[index++] = to;
        }
        return index;
    }
}

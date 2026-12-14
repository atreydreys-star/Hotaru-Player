package ru.vlad.valerioncinema;

import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheSpan;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/** Saves foreground cache misses without holding disk range locks during network reads. */
final class PlaybackCacheSink implements DataSink {
    private final Cache cache;
    private final DataSink.Factory fragments;
    private final BooleanSupplier canWrite;
    private final int chunkSize;
    private byte[] bytes;
    private DataSpec request;
    private long position;
    private int count;

    PlaybackCacheSink(Cache cache, DataSink.Factory fragments, int chunkSize, BooleanSupplier canWrite) {
        this.cache = cache;
        this.fragments = fragments;
        this.chunkSize = chunkSize;
        this.canWrite = canWrite;
    }

    @Override public void open(DataSpec spec) {
        request = canWrite.getAsBoolean() && spec.key != null ? spec : null;
        position = spec.position;
        count = 0;
    }

    @Override public void write(byte[] data, int offset, int length) {
        if (request == null) return;
        if (bytes == null) bytes = new byte[chunkSize];
        while (length > 0 && request != null) {
            int size = Math.min(length, chunkSize - count);
            System.arraycopy(data, offset, bytes, count, size);
            count += size;
            offset += size;
            length -= size;
            if (count == chunkSize) commit();
        }
    }

    @Override public void close() {
        if (request != null && count > 0) commit();
        request = null;
    }

    private void commit() {
        try {
            if (canWrite.getAsBoolean()) {
                int offset = 0;
                while (offset < count) {
                    long at = position + offset;
                    int remaining = count - offset;
                    long cached = cache.getCachedLength(request.key, at, remaining);
                    if (cached > 0) {
                        offset += (int) cached;
                    } else {
                        int size = (int) Math.min(remaining, -cached);
                        CacheSpan lock = cache.startReadWriteNonBlocking(request.key, at, size);
                        if (lock == null) break; // A background writer already owns this gap.
                        if (lock.isHoleSpan()) {
                            try {
                                int writable = lock.isOpenEnded() ? size : (int) Math.min(size, lock.length);
                                if (writable <= 0) break;
                                DataSink fragment = fragments.createDataSink();
                                try {
                                    fragment.open(request.buildUpon().setPosition(at).setLength(writable).build());
                                    fragment.write(bytes, offset, writable);
                                } finally { fragment.close(); }
                                offset += writable;
                            } finally { cache.releaseHoleSpan(lock); }
                        } else {
                            offset += (int) Math.min(remaining, lock.length - (at - lock.position));
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException diskUnavailable) {
            // The extractor already received the bytes. A disk error must not interrupt playback.
            request = null;
        }
        position += count;
        count = 0;
    }
}

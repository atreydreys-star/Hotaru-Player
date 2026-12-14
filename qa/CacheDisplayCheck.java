package ru.vlad.valerioncinema;

import androidx.media3.common.C;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SeekPoint;
import androidx.media3.extractor.TrackAwareSeekMap;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.TreeSet;

public final class CacheDisplayCheck {
    private static void equal(Object actual, Object expected) {
        if (!expected.equals(actual)) throw new AssertionError(actual + " != " + expected);
    }

    private static class FileIndex implements SeekMap {
        final long[] offsets;
        FileIndex(long... offsets) { this.offsets = offsets; }
        public long getDurationUs() { return offsets.length * 1_000_000L; }
        public boolean isSeekable() { return true; }
        public SeekPoints getSeekPoints(long timeUs) {
            int i = (int) Math.min(timeUs / 1_000_000, offsets.length - 1);
            return new SeekPoints(new SeekPoint(i * 1_000_000L, offsets[i]));
        }
    }

    private static final class MultipleTracks extends FileIndex implements TrackAwareSeekMap {
        private final FileIndex video = new FileIndex(10, 80, 300, 820);

        MultipleTracks() { super(8, 8, 8, 810); }
        @Override public boolean isSeekable(int id) { return id == 2; }
        @Override public SeekPoints getSeekPoints(long timeUs, int id) {
            if (id != 2) throw new AssertionError("Expected video track");
            return timeUs < 1_000_000 ? new SeekPoints(new SeekPoint(-40000, 10)) : video.getSeekPoints(timeUs);
        }
    }

    private static CacheSpan fragment(long offset, long length) {
        return new CacheSpan("movie", offset, length, 0L, new File("fixture"));
    }
    private static void ranges(MovieTimeIndex index, long[] expected, CacheSpan... spans) {
        long[] actual = index.downloaded(new TreeSet<>(Arrays.asList(spans)), 1500);
        equal(Arrays.toString(actual), Arrays.toString(expected));
    }

    private static void rewind() {
        MovieEvictor evictor = new MovieEvictor(1000);
        MovieEvictor.Window window = new MovieEvictor.Window("movie", 500, 980, 250);
        evictor.protect(window);
        var disk = new TreeSet<CacheSpan>();
        Cache cache = (Cache) Proxy.newProxyInstance(Cache.class.getClassLoader(), new Class<?>[]{Cache.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("removeSpan")) {
                        CacheSpan span = (CacheSpan) arguments[0];
                        disk.remove(span);
                        evictor.onSpanRemoved((Cache) proxy, span);
                        return null;
                    }
                    if (method.getName().equals("getCachedBytes")) {
                        long from = (Long) arguments[1], until = from + (Long) arguments[2];
                        return disk.stream().filter(span -> span.key.equals(arguments[0])).mapToLong(span ->
                                Math.max(0, Math.min(until, span.position + span.length) - Math.max(from, span.position))).sum();
                    }
                    throw new AssertionError(method);
                });
        equal(window.forwardLength(cache, 500, 5000), 980L);
        CacheSpan old = fragment(100, 100), recent = fragment(300, 200), ahead = fragment(500, 700);
        for (CacheSpan span : Arrays.asList(old, recent, ahead)) {
            disk.add(span);
            evictor.onSpanAdded(cache, span);
        }
        evictor.onStartFile(cache, "movie", 1200, 40);
        equal(disk.contains(old), false);
        equal(disk.contains(recent), true);
        equal(window.forwardLength(cache, 500, 5000), 780L);
        equal(window.forwardLength(cache, 500, 650), 150L);

        long stored = cache.getCachedBytes("movie", 0, 5000);
        window.readerPosition = 350;
        equal(cache.getCachedBytes("movie", 0, 5000), stored);
        equal(BufferStatus.describe(1000, stored, 0, 10000), "Кэш впереди 90% · Буфер 0%");
        equal(BufferStatus.describe(1000, stored, 7000, 10000), "Кэш впереди 90% · Буфер 70%");
        equal(BufferStatus.describe(1000, cache.getCachedBytes("movie", 500, 1000), 7000, 10000),
                "Кэш впереди 70% · Буфер 70%");

        window.readerPosition = 500;
        window.rewindFloor = 460;
        equal(window.forwardLength(cache, 500, 5000), 940L);
        equal(window.forwardLength(cache, 400, 5000), 980L);
    }

    private static void resizing() {
        long m=CacheBudget.MIB;
        CacheBudget initial=CacheBudget.DEFAULT;
        MovieEvictor evictor=new MovieEvictor(initial.bytes);
        MovieEvictor.Window window=new MovieEvictor.Window("movie",400*m,initial.capacity,initial.backLimit);
        window.rewindFloor=290*m;
        window.playByte=380*m;
        evictor.protect(window);
        var disk=new TreeSet<CacheSpan>();
        Cache cache=(Cache) Proxy.newProxyInstance(Cache.class.getClassLoader(),new Class<?>[]{Cache.class},
                (proxy, method, args)->{
                    if(method.getName().equals("removeSpan")){
                        CacheSpan span=(CacheSpan)args[0];
                        if(!disk.remove(span))throw new AssertionError("Missing fragment");
                        evictor.onSpanRemoved((Cache)proxy,span);return null;
                    }
                    if(method.getName().equals("getCachedBytes")){
                        long start=(long)args[1],end=start+(long)args[2];
                        return disk.stream().filter(s->s.key.equals(args[0])).mapToLong(s->
                                Math.max(0,Math.min(end,s.position+s.length)-Math.max(start,s.position))).sum();
                    }
                    throw new AssertionError(method);
                });
        for(int i=0;i<256;i++){
            CacheSpan f=fragment(i*4*m,4*m);disk.add(f);evictor.onSpanAdded(cache,f);
        }
        equal(window.rewindStart(400*m),290*m);
        evictor.resize(new CacheBudget(100,300));evictor.trim(cache);
        equal(window.rewindStart(400*m),344*m);
        equal(disk.size(),25);
        equal(cache.getCachedBytes("movie",344*m,100*m),100*m);
        equal(window.forwardLength(cache,400*m,5000*m),36*m);
        evictor.resize(new CacheBudget(100,0));
        equal(window.rewindStart(400*m),380*m);
        equal(window.forwardLength(cache,400*m,5000*m),72*m);
        for(int i=0;i<9;i++){
            CacheSpan f=fragment((444+4*i)*m,4*m);disk.add(f);evictor.onSpanAdded(cache,f);
        }
        equal(cache.getCachedBytes("movie",380*m,100*m),100*m);
        evictor.resize(initial);evictor.trim(cache);
        equal(window.forwardLength(cache,400*m,5000*m),996*m);
        equal(window.forwardLength(cache,5000*m,5000*m),0L);
        evictor.release(window);
    }

    private static void separateTracks(){
        long m=CacheBudget.MIB;
        for(int size:CacheBudget.SIZES)for(int time:CacheBudget.BACK){
            CacheBudget b=new CacheBudget(size,time);
            var range=new MovieEvictor.Window("movie",8010*m,b.capacity,b.backLimit);
            equal(range.observe(982*m),false);
            range.video(8000*m,8010*m,8015*m,8012*m,7980*m);
            equal(range.observe(982*m),false);
            equal(range.observe(982*m),false);
            equal(range.auxiliary,-1L);
            equal(range.observe(8014*m),false);
            equal(range.observe(986*m),true);
            equal(range.observe(993*m),false);
            equal(range.auxiliary,993*m);
            equal(range.readerPosition,8012*m);
            equal(range.videoBudget()+range.auxiliaryAhead()+range.auxiliaryBack(),b.capacity);
            if(range.videoBudget()<56*m || range.auxiliaryAhead()>32*m)throw new AssertionError("Overflow");
            if(time==0)equal(range.auxiliaryBack(),0L);
            equal(range.isAuxiliary(fragment(994*m,m)),true);
            equal(range.isAuxiliary(fragment(7000*m,m)),false);
            range.resetAuxiliary();
            equal(range.videoBudget(),b.capacity);
            equal(range.auxiliary,-1L);
        }
    }

    public static void main(String[] args) {
        equal(BufferStatus.canPrefetch(false, true, true, 20_000, true), false);
        equal(BufferStatus.canPrefetch(true, true, true, 900, true), false);
        equal(BufferStatus.canPrefetch(true, true, true, 1500, false), false);
        equal(BufferStatus.canPrefetch(true, true, true, 1500, true), false);
        equal(BufferStatus.canPrefetch(true, true, true, 3000, false), false);
        equal(BufferStatus.canPrefetch(true, true, true, 3500, true), true);
        equal(BufferStatus.canPrefetch(true, true, true, 6999, false), false);
        equal(BufferStatus.canPrefetch(true, true, true, 7000, false), true);
        var cursor=new MovieEvictor.Window("video",0,1000,300);
        cursor.video(7700,7750,7790,7760,7650);
        equal(cursor.readerPosition,7760L);
        cursor.video(7705,7755,7800,924,7650);
        equal(cursor.readerPosition,7755L);
        cursor.video(7710,7760,7805,9700,7650);
        equal(cursor.readerPosition,7760L);
        cursor.video(2500,2500,2600,7700,2400);
        equal(cursor.readerPosition,2500L);
        equal(BufferStatus.canPrefetch(true, true, false, 900, false), true);
        equal(BufferStatus.canPrefetch(true, false, true, 900, false), true);
        long window = 1016L * 1024 * 1024;
        equal(BufferStatus.describe(0, 0, 22500, -1), "Буфер 50%");
        equal(BufferStatus.describe(window, 0, 45000, -1), "Кэш впереди 0% · Буфер 100%");
        equal(BufferStatus.describe(window, 4194304, 1, -1), "Кэш впереди 0,3% · Буфер 0,1%");
        equal(BufferStatus.describe(window, 0, -1, -1), "Кэш впереди 0% · Буфер 0%");
        equal(BufferStatus.describe(window, window - 1, 44999, -1), "Кэш впереди 99% · Буфер 99%");
        equal(BufferStatus.describe(100, 100, 4000, 4000), "Кэш впереди 100% · Буфер 100%");
        equal(BufferStatus.describe(0, 0, 0, 0), "");

        MovieTimeIndex index = MovieTimeIndex.from(new FileIndex(10, 80, 300, 310, 820, 1000), C.INDEX_UNSET);
        equal(index.byteAtOrBefore(-1), 0L);
        equal(index.byteAtOrBefore(2500), 300L);
        equal(index.byteAtOrAfter(2500, 1500), 310L);
        equal(index.byteAtOrAfter(6000, 1500), 1500L);
        ranges(index, new long[0]);
        ranges(index, new long[]{0, 6000}, fragment(0, 1500));
        ranges(index, new long[]{1000, 4000}, fragment(63, 220), fragment(283, 537));
        ranges(index, new long[]{0, 1000, 3000, 6000}, fragment(0, 130), fragment(310, 1190));
        ranges(index, new long[0], fragment(83, 15), fragment(310, 1));
        if (MovieTimeIndex.from(new FileIndex(0, 700, 400), C.INDEX_UNSET) != null)
            throw new AssertionError("Non-monotonic movie index");
        if (MovieTimeIndex.from(new FileIndex(0, 100, 200) {
            @Override public boolean isEstimated() { return true; }
        }, C.INDEX_UNSET) != null) throw new AssertionError("Estimated movie index");
        if (MovieTimeIndex.from(new MultipleTracks(), 1) != null)
            throw new AssertionError("Unseekable track");
        MovieTimeIndex video = MovieTimeIndex.from(new MultipleTracks(), 2);
        equal(video.byteAtOrAfter(1001, 1500), 300L);
        ranges(video, new long[]{1000, 3000}, fragment(78, 742));
        rewind();resizing();separateTracks();
        System.out.println("Cache percentages, rewind retention and seek-bar ranges passed");
    }
}

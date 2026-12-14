package ru.vlad.valerioncinema;

import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheEvictor;
import androidx.media3.datasource.cache.CacheSpan;
import java.util.Comparator;
import java.util.TreeSet;

/** Make room outside the recent playback and read-ahead range first. */
final class MovieEvictor implements CacheEvictor {
    static final class Window {
        final String key;
        volatile long capacity, rewindLimit;
        volatile long readerPosition;
        volatile long rewindFloor, playByte = -1;
        volatile boolean indexed;
        private static final long DISTANT=64*CacheBudget.MIB;
        volatile long auxiliary=-1;
        private long candidate=-1;

        Window(String key,long readerPosition,long capacity,long rewindLimit){
            this.key=key;
            this.readerPosition=readerPosition;
            this.capacity=capacity;
            this.rewindLimit=rewindLimit;
        }

        void resize(CacheBudget budget) {
            capacity = budget.capacity;
            rewindLimit = budget.backLimit;
        }
        /** Demuxers interleave video reads with jumps to other tracks. Follow the video queue. */
        void video(long played,long buffered,long upper,long actual,long rewind){
            indexed=true;
            playByte=played;
            rewindFloor=rewind;
            readerPosition=actual>=buffered && actual<=upper?actual:buffered;
        }
        // Some MP4s place a second track in a distant, separately advancing part of the same file.
        // A lone seek to metadata is not enough to allocate a second read-ahead window.
        synchronized boolean observe(long at){
            if(!indexed || at<0 || (at>=playByte-DISTANT && at<=readerPosition+DISTANT))return false;
            if(auxiliary>=0 && Math.abs(at-auxiliary)<DISTANT){
                auxiliary=at;
                return false;
            }
            boolean recurring=candidate>=0 && at!=candidate && Math.abs(at-candidate)<DISTANT;
            candidate=at;
            if(recurring){auxiliary=at;return true;}
            return false;
        }
        synchronized void resetAuxiliary(){candidate=auxiliary=-1;}
        long auxiliaryAhead(){return auxiliary<0?0:Math.min(32*CacheBudget.MIB,capacity/10);}
        long auxiliaryBack(){return auxiliary<0 || rewindLimit==0?0:Math.min(8*CacheBudget.MIB,capacity/40);}
        long videoBudget(){return capacity-auxiliaryAhead()-auxiliaryBack();}
        boolean isAuxiliary(CacheSpan span){
            long at=auxiliary;
            return at>=0 && span.key.equals(key) && span.position<at+auxiliaryAhead()
                    && span.position+span.length>at-auxiliaryBack();
        }
        long rewindStart(long at){
            // The extractor may already be 48 MiB ahead of the image on screen.
            // The presented part of this range is the only part charged to rewind.
            long displayed = playByte < 0 ? at : Math.min(at, playByte);
            long video=videoBudget();
            long back=auxiliary<0?rewindLimit:Math.min(rewindLimit,Math.max(0,video-56*CacheBudget.MIB));
            long start = Math.max(rewindFloor, displayed - back);
            return Math.min(at, Math.max(start, at - video));
        }

        long forwardLength(Cache cache,long at,long end){
            long from=rewindStart(at);
            long behind=at>from?cache.getCachedBytes(key,from,at-from):0;
            return Math.max(0,Math.min(end-at,videoBudget()-behind));
        }
    }
    private final TreeSet<CacheSpan> oldest=new TreeSet<>(
            Comparator.comparingLong((CacheSpan s)->s.lastTouchTimestamp).thenComparing(Comparator.naturalOrder()));
    private volatile long limit;
    private long used;
    private volatile Window active;
    MovieEvictor(long limit){this.limit=limit;}
    synchronized void protect(Window window){active=window;}
    synchronized void release(Window window){if(active==window)active=null;}
    synchronized void resize(CacheBudget budget) {
        limit = budget.bytes;
        if (active != null) active.resize(budget);
    }
    // SimpleCache invokes its callbacks under the cache monitor. Release it between
    // files when shrinking a full cache so a playing video can still read the disk.
    void trim(Cache cache) {
        for (;;) {
            synchronized (cache) {
                if (used <= limit || oldest.isEmpty()) return;
                cache.removeSpan(victim());
            }
        }
    }
    @Override public boolean requiresCacheSpanTouches(){return true;}
    @Override public void onCacheInitialized(){}
    @Override public void onStartFile(Cache cache,String key,long position,long maxLength){
        if(maxLength>0)makeRoom(cache,maxLength);
    }
    @Override public void onSpanAdded(Cache cache,CacheSpan span){if(oldest.add(span))used+=span.length;makeRoom(cache,0);}
    @Override public void onSpanRemoved(Cache cache,CacheSpan span){if(oldest.remove(span))used-=span.length;}
    @Override public void onSpanTouched(Cache cache,CacheSpan old,CacheSpan updated){
        onSpanRemoved(cache,old);onSpanAdded(cache,updated);
    }
    private void makeRoom(Cache cache,long incoming){
        while(used+incoming>limit && !oldest.isEmpty())cache.removeSpan(victim());
    }
    private CacheSpan victim(){
        Window w=active;
        if(w==null)return oldest.first();
        long at=w.readerPosition;
        long start=w.rewindStart(at), end=at+w.videoBudget();
        CacheSpan farthest=null;
        for(CacheSpan span:oldest){
            if(w.isAuxiliary(span))continue;
            if(!span.key.equals(w.key) || span.position+span.length<=start || span.position>=end)
                return span;
            if(farthest==null || span.position>farthest.position)farthest=span;
        }
        return farthest==null?oldest.first():farthest;
    }
}

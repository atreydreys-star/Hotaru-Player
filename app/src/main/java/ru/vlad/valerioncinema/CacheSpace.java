package ru.vlad.valerioncinema;

/** Disk headroom. Only this player's own committed cache bytes can be reclaimed. */
final class CacheSpace {
    static final long RESERVE=1024*CacheBudget.MIB;
    final long free,occupied,allowance;
    final int maxMiB;

    CacheSpace(long free,long occupied){
        this.free=Math.max(0,free);
        this.occupied=Math.max(0,occupied);
        long total=this.free+Math.min(this.occupied,Long.MAX_VALUE-this.free);
        allowance=Math.max(0,total-RESERVE);
        int best=0;
        for(int size:CacheBudget.SIZES)if(size*CacheBudget.MIB<=allowance)best=size;
        maxMiB=best;
    }
    long missing(CacheBudget b){return Math.max(0,Math.max(0,b.bytes+RESERVE-occupied)-free);}
    boolean fits(CacheBudget b){return b.bytes<=allowance;}
    CacheBudget limit(CacheBudget wanted){
        if(fits(wanted))return wanted;
        return maxMiB==0?CacheBudget.MEMORY_ONLY:new CacheBudget(maxMiB,wanted.seconds);
    }
}

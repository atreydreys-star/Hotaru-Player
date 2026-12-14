package ru.vlad.valerioncinema;

import java.time.Instant;
import java.time.ZoneId;

public final class PlaybackOptionsCheck {
    private static void equal(Object a,Object b){
        if(!a.equals(b))throw new AssertionError(a+" != "+b);
    }
    public static void main(String[] args) {
        int combinations=0;
        for(int size:CacheBudget.SIZES)for(int seconds:CacheBudget.BACK){
            CacheBudget b=new CacheBudget(size,seconds);
            equal(b.sizeMiB,size);equal(b.seconds,seconds);
            equal(b.bytes,size*CacheBudget.MIB);equal(b.backMs(),seconds*1000L);
            equal(b.capacity-b.backLimit>=56*CacheBudget.MIB,true);
            equal(b.backLimit<=b.capacity*2/3,true);
            equal(b.estimateBack(-1,10000),seconds==0?0L:-1L);
            equal(b.estimateBack(500*CacheBudget.MIB,500000),seconds*CacheBudget.MIB);
            equal(b.estimateBack(10,1000),seconds==0?0L:10L);
            combinations++;
        }
        equal(new CacheBudget(-1,4000).summary(),"1 ГБ  ·  30 с назад");
        equal(CacheBudget.SIZES[CacheBudget.DEFAULT_SIZE],1024);
        equal(CacheBudget.BACK[CacheBudget.DEFAULT_BACK],30);
        long gb=1024L*CacheBudget.MIB;
        CacheBudget large=new CacheBudget(3072,120),mid=new CacheBudget(2048,15);
        equal(large.bytes,3221225472L);equal(mid.bytes,2147483648L);
        equal(CacheBudget.sizeLabel(3072),"3 ГБ");equal(CacheBudget.sizeLabel(2048),"2 ГБ");
        CacheSpace exact=new CacheSpace(4*gb,0),low=new CacheSpace(4*gb-1,0);
        equal(exact.limit(large),large);equal(exact.missing(large),0L);
        equal(low.fits(large),false);equal(low.missing(large),1L);
        equal(low.limit(large).sizeMiB,2048);equal(low.limit(large).seconds,120);
        equal(new CacheSpace(3*gb,0).limit(mid),mid);
        equal(new CacheSpace(3*gb-1,0).limit(mid).sizeMiB,1024);
        equal(new CacheSpace(gb,3*gb).fits(large),true);
        equal(new CacheSpace(gb-1,3*gb).fits(large),false);
        equal(new CacheSpace(gb+100*CacheBudget.MIB,0).maxMiB,100);
        equal(new CacheSpace(gb+100*CacheBudget.MIB-1,0).limit(large),CacheBudget.MEMORY_ONLY);
        equal(new CacheSpace(-100,-1).limit(large).bytes,0L);
        equal(new CacheSpace(Long.MAX_VALUE,Long.MAX_VALUE).maxMiB,3072);
        equal(new CacheSpace(Long.MAX_VALUE,Long.MAX_VALUE).missing(large),0L);
        equal(CacheBudget.timeLabel(90),"1 мин 30 с");
        equal(CacheBudget.timeLabel(300),"5 мин");
        SleepTimer timer=new SleepTimer();
        equal(timer.active(),false);
        for(int choice:SleepTimer.OPTIONS){
            timer.set(choice,500);
            equal(SleepTimer.OPTIONS[timer.selected()],choice);
            equal(timer.atEnd(),choice==SleepTimer.END);
            equal(timer.active(),choice!=SleepTimer.OFF);
            if(choice>0){
                equal(timer.remaining(500),choice*60000L);
                equal(timer.expired(499+choice*60000L),false);
                equal(timer.expired(500+choice*60000L),true);
                equal(timer.remaining(Long.MAX_VALUE),0L);
            }else equal(timer.expired(Long.MAX_VALUE),false);
        }
        timer.set(30,0);timer.clear();equal(timer.expired(99_000_000),false);
        ZoneId tz=ZoneId.of("Europe/Moscow");
        long now=Instant.parse("2026-01-01T20:55:00Z").toEpochMilli();
        equal(PlayClock.finish(now,900000,300000,1,tz),"00:05");
        equal(PlayClock.finish(now,900000,300000,2,tz),"00:00");
        equal(PlayClock.finish(now,-1,0,1,tz),"");
        equal(PlayClock.finish(now,200,200,1,tz),"");
        equal(PlayClock.finish(now,300,200,0,tz),"");
        equal(PlayClock.span(60_001),"1 мин 1 с");equal(PlayClock.span(3_600_000),"1 ч");
        equal(PlayClock.span(67_000),"1 мин 7 с");equal(PlayClock.span(5_000),"5 с");
        System.out.println(combinations+" cache choices, timer, cancellation and end times passed");
    }
}

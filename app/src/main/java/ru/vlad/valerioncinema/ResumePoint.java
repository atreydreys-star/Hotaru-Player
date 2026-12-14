package ru.vlad.valerioncinema;

/** Compare a catalogue's second-resolution checkpoint with the exact on-device stop time. */
final class ResumePoint {
    private ResumePoint(){}
    static long choose(long local,long incoming,long previousIncoming,long lastReturned){
        if(incoming<=0)return Math.max(0,local);
        if(local<0)return incoming;
        // A relaunch may repeat an old position after the player was closed with Home,
        // or after further viewing directly from Hotaru. Keep local rewinds as well.
        if(sameSecond(incoming,previousIncoming) || sameSecond(incoming,lastReturned))return local;
        if(sameSecond(incoming,local) && local>incoming)return local;
        return incoming;
    }
    private static boolean sameSecond(long a,long b){return a>0 && b>0 && a/1000==b/1000;}
    static int millis(long value){return (int)Math.min(Integer.MAX_VALUE,Math.max(0,value));}
    static boolean nearEnd(long at,long length){return at>0 && length>0 && at>=length-length/10;}
}

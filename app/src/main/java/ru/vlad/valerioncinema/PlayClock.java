package ru.vlad.valerioncinema;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class PlayClock {
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT);
    static String finish(long wallMs,long lengthMs,long positionMs,float speed,ZoneId zone) {
        if (lengthMs <= 0 || positionMs >= lengthMs || !(speed > 0)) return "";
        long left = Math.round((lengthMs - Math.max(0, positionMs)) / (double) speed);
        if (left < 0 || left > Long.MAX_VALUE - wallMs) return "";
        return CLOCK.format(Instant.ofEpochMilli(wallMs + left).atZone(zone));
    }
    static String span(long ms) {
        if(ms<5*60000){
            long s=Math.max(0,(ms+999)/1000);
            if(s<60)return s+" с";
            return s/60+" мин"+(s%60==0?"":" "+s%60+" с");
        }
        long minutes=Math.max(0,(ms+59999)/60000);
        return minutes<60 ? minutes+" мин" : minutes/60+" ч"+(minutes%60==0?"":" "+minutes%60+" мин");
    }
}

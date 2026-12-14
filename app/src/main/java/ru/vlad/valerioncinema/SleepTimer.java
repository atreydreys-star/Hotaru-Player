package ru.vlad.valerioncinema;

/** Session-local. Uses elapsed time so a change to the wall clock never extends playback. */
final class SleepTimer {
    static final int OFF=0, END=-1;
    static final int[] OPTIONS={OFF,15,30,45,60,90,END};
    private int minutes;
    private long deadline;

    void set(int choice,long elapsedMs){
        minutes=choice;
        deadline=choice>0 ? elapsedMs+choice*60000L : 0;
    }
    boolean atEnd(){return minutes==END;}
    boolean active(){return minutes!=OFF;}
    boolean expired(long now){return deadline>0 && now>=deadline;}
    long remaining(long now){return deadline==0 ? 0 : Math.max(0,deadline-now);}
    int selected(){return CacheBudget.index(OPTIONS,minutes,0);}
    static String label(int value,boolean episode){
        if(value==END)return episode?"До конца серии":"До конца видео";
        if(value==OFF)return "Выключен";
        return value+" мин";
    }
    String summary(long now,boolean episode) {
        if(minutes<=0)return label(minutes,episode);
        return (remaining(now)+59999)/60000+" мин до паузы";
    }
    void clear(){set(OFF,0);}
}

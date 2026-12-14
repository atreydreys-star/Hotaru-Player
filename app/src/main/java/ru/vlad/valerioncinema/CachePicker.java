package ru.vlad.valerioncinema;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.function.Consumer;

/** A preview of the budget, never a progress meter. Unused rewind space stays available. */
final class CachePicker {
    static final String TITLE="Кэш видео";
    private final Adjustments ui;
    private final Adjustments.Choice limit,rewind;
    private final TextView back,ahead,caption,spaceLine,used;
    private final Split split;
    private final long total,duration;
    private final boolean watching;
    private final PlayerTheme theme;
    private final int warm;
    private int dp(int n){return ui.dp(n);}

    static Dialog show(Context c,MovieCache cache,long duration,Consumer<CacheBudget> save,Runnable cancel) {
        CachePicker picker=new CachePicker(c,cache,duration);
        picker.ui.validate(picker::checkSpace);
        return picker.ui.show(picker::preview,()->save.accept(picker.choice()),cancel);
    }
    private CachePicker(Context c,MovieCache cache,long duration){
        ui=new Adjustments(c,TITLE,R.drawable.ic_cache);theme=ui.theme;
        warm=Color.red(theme.accentText)>235 && Color.blue(theme.accentText)<175?0xff8de8d9:0xffffc373;
        this.duration=duration;watching=cache!=null;total=watching?cache.fileBytes():-1;
        CacheBudget saved=PlayerSettings.budget(c);
        LinearLayout visual=new LinearLayout(c);visual.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{PlayerTheme.mix(0xff0b101b,warm,.055f),0xff10141d,PlayerTheme.mix(0xff0b101b,theme.primary,.13f)});
        bg.setCornerRadius(dp(15));visual.setBackground(bg);visual.setPadding(dp(15),dp(12),dp(15),dp(10));
        ui.body.addView(visual,ui.size(-1,-2,0));
        LinearLayout labels=new LinearLayout(c);labels.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=CinemaPanel.label(c,12,theme.muted,true);title.setText("РАСПРЕДЕЛЕНИЕ МЕСТА");title.setLetterSpacing(.08f);
        labels.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        used=CinemaPanel.label(c,12,theme.muted,false);
        labels.addView(used);
        visual.addView(labels,ui.size(-1,-2,0));
        LinearLayout legends=new LinearLayout(c);back=CinemaPanel.label(c,17,warm,true);ahead=CinemaPanel.label(c,17,theme.accentText,true);
        ahead.setGravity(Gravity.END);legends.addView(back,new LinearLayout.LayoutParams(0,-2,1));
        legends.addView(ahead,new LinearLayout.LayoutParams(0,-2,1));visual.addView(legends,ui.size(-1,-2,8));
        split=new Split(c);visual.addView(split,ui.size(-1,12,7));
        caption=CinemaPanel.label(c,13,theme.muted,false);caption.setSingleLine(false);caption.setLines(2);
        caption.setGravity(Gravity.CENTER_VERTICAL);visual.addView(caption,ui.size(-1,-2,6));
        spaceLine=CinemaPanel.label(c,13,theme.muted,true);
        visual.addView(spaceLine,ui.size(-1,-2,4));
        limit=ui.row("Лимит на диске",R.drawable.ic_cache,CacheBudget.SIZES.length,
                CacheBudget.index(CacheBudget.SIZES,saved.sizeMiB,CacheBudget.DEFAULT_SIZE),CacheBudget.DEFAULT_SIZE,
                i->CacheBudget.sizeLabel(CacheBudget.SIZES[i]));
        rewind=ui.row("Запас назад",R.drawable.ic_step,CacheBudget.BACK.length,
                CacheBudget.index(CacheBudget.BACK,saved.seconds,CacheBudget.DEFAULT_BACK),CacheBudget.DEFAULT_BACK,
                i->CacheBudget.timeLabel(CacheBudget.BACK[i]));
        used.postDelayed(new Runnable(){
            public void run(){
                if(!used.isAttachedToWindow())return;
                checkSpace();used.postDelayed(this,1500);
            }
        },1500);
    }
    private CacheBudget choice(){return new CacheBudget(CacheBudget.SIZES[limit.selected],CacheBudget.BACK[rewind.selected]);}
    private static String mb(long count){
        if(count>=1024*CacheBudget.MIB)return String.format(java.util.Locale.ROOT,"%.1f ГБ",count/(1024d*CacheBudget.MIB)).replace('.',',');
        if(count>0 && count<CacheBudget.MIB)return "<1 МБ";
        return Math.round(count/(double)CacheBudget.MIB)+" МБ";
    }
    private boolean checkSpace(){
        CacheBudget b=choice();
        CacheSpace room=MovieCache.space(ui.context);
        used.setText(ui.context.getString(R.string.cache_used,mb(room.occupied)));
        boolean ok=room.fits(b);
        String info;
        if(ok)info="Свободно "+mb(room.free)+"   ·   Оставим Android 1 ГБ";
        else{
            String max=room.maxMiB>0?"Доступно до "+CacheBudget.sizeLabel(room.maxMiB):"Только буфер";
            long missing=(room.missing(b)+CacheBudget.MIB-1)/CacheBudget.MIB;
            info=max+"   ·   Не хватает "+missing+" МБ";
        }
        spaceLine.setText(info);spaceLine.setTextColor(ok?theme.muted:warm);
        ui.canApply(ok);
        return ok;
    }
    private void preview(){
        CacheBudget b=choice();
        checkSpace();
        long estimate=b.estimateBack(total,duration);
        long bytes=estimate<0?b.backLimit:Math.min(b.backLimit,estimate);
        boolean capped=estimate>b.backLimit;
        String prefix=capped?"до ":estimate==0?"":"≈ ";
        String backText=estimate<0?"до "+CacheBudget.timeLabel(b.seconds):prefix+mb(bytes);
        String aheadText=estimate<0?"остаток":(estimate==0?"":"≈ ")+mb(b.capacity-bytes);
        back.setText(ui.context.getString(R.string.cache_back,backText));
        ahead.setText(ui.context.getString(R.string.cache_ahead,aheadText));
        split.setVisibility(estimate<0?View.GONE:View.VISIBLE);
        if(estimate>=0)split.set(bytes/(float)b.capacity);
        caption.setTextColor(capped?warm:theme.muted);
        if(capped){
            long fits=(long)(duration*(b.backLimit/(double)total)/1000);
            caption.setText(ui.context.getString(R.string.cache_capped,fits>0?CacheBudget.timeLabel((int)fits):"1 с"));
        }else if(b.seconds==0){
            caption.setText("Весь доступный объём идёт на загрузку вперёд. При возврате видео может загрузиться заново.");
        }else if(estimate<0){
            caption.setText(watching?"Для этого потока точный запас по времени недоступен. Лимит диска действует для всех сетевых видео.":
                    "Запас зависит от битрейта фильма. Свободное место всегда используется для загрузки вперёд.");
        }else{
            caption.setText("Оценка по среднему битрейту фильма. Ещё 8 МБ оставлены для записи фрагментов.");
        }
    }
    private final class Split extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator animator;
        private float progress;
        Split(Context context){super(context);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void set(float value){
            if(animator!=null)animator.cancel();
            if(!isLaidOut() || !Motion.enabled(getContext())){progress=value;invalidate();return;}
            animator=ValueAnimator.ofFloat(progress,value);animator.setDuration(200);animator.setInterpolator(Motion.EASE);
            animator.addUpdateListener(a->{progress=(float)a.getAnimatedValue();invalidate();});animator.start();
        }
        @Override protected void onDetachedFromWindow(){if(animator!=null)animator.cancel();super.onDetachedFromWindow();}
        @Override protected void onDraw(Canvas canvas){
            float h=getHeight(),w=getWidth(),x=w*progress;
            float gap=Math.min(dp(2),x/4);
            paint.setColor(warm);
            if(x>0)canvas.drawRoundRect(0,0,x-gap,h,h/2,h/2,paint);
            paint.setColor(theme.accentText);canvas.drawRoundRect(x+gap,0,w,h,h/2,h/2,paint);
        }
    }
}

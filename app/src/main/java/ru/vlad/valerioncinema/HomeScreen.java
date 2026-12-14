package ru.vlad.valerioncinema;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;

/** The landing page is detached completely as soon as Media3 takes over. */
final class HomeScreen extends FrameLayout {
    final Button settings;
    private final TextView eyebrow;
    private final View shade;
    private final ArrayList<Button> actions=new ArrayList<>();
    private final Fireflies lights;
    private View fill,track;
    private int dp(int n){return CinemaPanel.dp(getContext(),n);}

    HomeScreen(Context c,WatchHistory history,Runnable resume,Runnable open,Runnable url,Runnable recent,Runnable options){
        super(c);
        setBackgroundColor(0xff02101d);
        ImageView image=new ImageView(c);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImageResource(R.drawable.night_lake);addView(image,new LayoutParams(-1,-1));
        shade=new View(c);addView(shade,new LayoutParams(-1,-1));
        lights=new Fireflies(c);addView(lights,new LayoutParams(-1,-1));

        LinearLayout header=new LinearLayout(c);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(48),dp(26),dp(50),0);addView(header,new LayoutParams(-1,-2,Gravity.TOP));
        ImageView mark=new ImageView(c);mark.setImageResource(R.drawable.hotaru_icon);
        header.addView(mark,new LinearLayout.LayoutParams(dp(49),dp(49)));
        TextView brand=text(getResources().getString(R.string.app_name),26,true);
        brand.setLetterSpacing(-.03f);brand.setPadding(dp(8),0,0,0);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextClock clock=new TextClock(c);clock.setFormat12Hour("HH:mm");clock.setFormat24Hour("HH:mm");
        clock.setTextSize(20);clock.setTextColor(CinemaPanel.WHITE);clock.setShadowLayer(dp(4),0,dp(1),0xdf020910);
        header.addView(clock);

        LinearLayout hero=new LinearLayout(c);hero.setOrientation(LinearLayout.VERTICAL);
        hero.setClipChildren(false);hero.setClipToPadding(false);
        int width=Math.min(dp(520),Math.round(getResources().getDisplayMetrics().widthPixels*.60f));
        LayoutParams center=new LayoutParams(width,-2,Gravity.CENTER_VERTICAL|Gravity.START);
        center.leftMargin=dp(44);center.bottomMargin=dp(6);hero.setPadding(dp(10),dp(10),dp(10),dp(10));
        addView(hero,center);
        RecentPlays.Entry last=history.recent.latest();
        long at=history.progress(last),duration=history.length(last);
        boolean canResume=resume!=null;
        String top=at>0?"ПРОДОЛЖИТЬ ПРОСМОТР":history.watched(last)?"ПРОСМОТРЕНО":"НЕДАВНО СМОТРЕЛИ";
        if(last!=null && !"Hotaru".equals(last.label))top+="   ·   "+last.label.toUpperCase(java.util.Locale.ROOT);
        eyebrow=text(last==null?"ДОМАШНИЙ КИНОТЕАТР":top,12,true);
        eyebrow.setLetterSpacing(.15f);hero.addView(eyebrow);
        String title=last==null?"":last.name;
        if(!WatchHistory.humanTitle(title))title="Последнее видео";
        TextView headline=text(last!=null?title:"Что посмотрим?",last!=null && title.length()>34?29:35,true);
        headline.setLetterSpacing(-.026f);headline.setSingleLine(false);headline.setMaxLines(2);
        headline.setPadding(0,dp(6),0,dp(6));hero.addView(headline);
        if(last!=null && at>0){
            if(duration>0) {
                FrameLayout bar=new FrameLayout(c);
                track=new View(c);bar.addView(track,new LayoutParams(-1,-1));
                fill=new View(c);bar.addView(fill,new LayoutParams(-1,-1));
                fill.setTag((int)Math.min(10000,10000d*at/duration));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(Math.min(width-dp(30),dp(338)),dp(4));
                p.topMargin=dp(6);p.bottomMargin=dp(9);hero.addView(bar,p);
            }
            String remaining=duration>at?"  /  "+CinemaPanel.clock(duration)+"     ·     Осталось "+PlayClock.span(duration-at):"";
            TextView progress=text(CinemaPanel.clock(at)+remaining,15,false);
            progress.setTextColor(0xffcad6e1);hero.addView(progress);
        }else if(last==null){
            TextView hint=text("Открой видео из каталога, по ссылке или из файла.",16,false);
            hint.setTextColor(0xffcad6e1);hint.setSingleLine(false);hint.setMaxLines(2);hero.addView(hint);
        }
        if(last!=null && !canResume){
            TextView hint=text("Открой видео снова в приложении «"+last.label+"».",15,false);
            hint.setTextColor(0xffcad6e1);hint.setPadding(0,dp(10),0,0);hero.addView(hint);
        }
        Button main=null;
        if(canResume){
            main=button(at>0?"Продолжить":"Смотреть снова",R.drawable.ic_play,resume);
            main.setTextSize(17);main.setPadding(dp(24),0,dp(24),0);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(48));p.topMargin=dp(20);hero.addView(main,p);
        }
        LinearLayout dock=new LinearLayout(c);dock.setClipChildren(false);dock.setClipToPadding(false);
        dock.setPadding(dp(54),dp(8),dp(24),dp(39));
        Button file=button("Открыть файл",R.drawable.ic_folder,open);
        Button link=button("По ссылке",R.drawable.ic_link,url);
        settings=button("Настройки",R.drawable.ic_options,options);
        Button recents=last==null?null:button("История",R.drawable.ic_history,recent);
        Button[] bottom=last==null?new Button[]{file,link,settings}:new Button[]{recents,file,link,settings};
        for(int i=0;i<bottom.length;i++){
            Button b=bottom[i];
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(44));if(i>0)p.leftMargin=dp(11);
            dock.addView(b,p);
            if(main!=null)b.setNextFocusUpId(main.getId());
            b.setNextFocusLeftId(bottom[Math.max(0,i-1)].getId());
            b.setNextFocusRightId(bottom[Math.min(bottom.length-1,i+1)].getId());
        }
        if(main!=null)main.setNextFocusDownId(bottom[0].getId());
        addView(dock,new LayoutParams(-1,-2,Gravity.BOTTOM));
        applyTheme(PlayerTheme.current(c));
        (main==null?bottom[0]:main).requestFocus();
        Motion.enter(hero,0,12,340);Motion.enter(dock,0,9,285);
    }
    private TextView text(String value,int size,boolean bold){
        TextView t=CinemaPanel.label(getContext(),size,CinemaPanel.WHITE,bold);t.setText(value);return t;
    }
    private Button button(String label,int res,Runnable action){
        Button b=CinemaPanel.button(getContext(),label,action);CinemaPanel.icon(b,res,20);actions.add(b);return b;
    }
    void applyTheme(PlayerTheme theme){
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{
                PlayerTheme.withAlpha(PlayerTheme.mix(0xff010812,theme.primary,.04f),170),0x30051421,0x00000000}));
        eyebrow.setTextColor(theme.accentText);
        if(fill!=null){
            track.setBackground(CinemaPanel.surface(getContext(),0x50d4e1ed,4));
            ClipDrawable clip=new ClipDrawable(theme.accent(getContext(),4),Gravity.START,ClipDrawable.HORIZONTAL);
            fill.setBackground(clip);clip.setLevel((Integer)fill.getTag());
        }
        for(Button b:actions)CinemaPanel.styleButton(b,theme);
        lights.refresh();
    }

    private static final class Fireflies extends View {
        private static final float[] X={.48f,.53f,.54f,.59f,.61f,.64f,.68f,.69f,.75f,.78f,.88f,.93f,.96f};
        private static final float[] Y={.85f,.57f,.69f,.81f,.66f,.74f,.43f,.58f,.77f,.87f,.74f,.68f,.28f};
        private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final RadialGradient halo;
        private boolean moving;
        Fireflies(Context c){
            super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            density=getResources().getDisplayMetrics().density;
            halo=new RadialGradient(0,0,10*density,new int[]{0xfffcea8f,0x9dffbc31,0x36ffb121,0x00ffa900},
                    new float[]{0,.14f,.4f,1f},Shader.TileMode.CLAMP);
        }
        void refresh(){moving=Motion.enabled(getContext()) && hasWindowFocus() && isShown();invalidate();}
        @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);refresh();}
        @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);refresh();}
        @Override protected void onDraw(Canvas canvas){
            double t=moving ? android.os.SystemClock.uptimeMillis()/1000d : 0;
            for(int i=0;i<X.length;i++){
                float a=(float)(.5+.5*Math.sin(t*(.85+.1*(i%5))+i*4.3));
                float x=getWidth()*X[i]+(float)Math.cos(t*.33+i*1.77)*density*9;
                float y=getHeight()*Y[i]+(float)Math.sin(t*.27+i*1.25)*density*6;
                float k=(.44f+.53f*a)*(i%3==0?1:.68f);
                canvas.save();canvas.translate(x,y);canvas.scale(k,k);
                brush.setShader(halo);brush.setAlpha((int)(36+180*a));canvas.drawCircle(0,0,10*density,brush);
                brush.setShader(null);brush.setColor(0xfffff9ba);brush.setAlpha((int)(92+163*a));
                canvas.drawCircle(0,0,1.45f*density,brush);canvas.restore();
            }
            if(moving)postInvalidateDelayed(50);
        }
    }
}

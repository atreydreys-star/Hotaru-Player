package ru.vlad.valerioncinema;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.*;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.ui.TimeBar;
import java.util.ArrayList;
import java.util.Locale;

/** D-pad and touch controls share a single focus order and playback clock. */
final class CinemaPanel extends FrameLayout {
    static final int INK = 0xff10151b, WHITE = 0xfff4f6f4;
    private final Player player;
    private final LinearLayout sheet;
    private final TextView heading, audio, time, detail, feedback, reserve, ending, alarm;
    private final MovieTimeBar timeline;
    private final Button play, sound;
    private final Runnable hideSheet = this::hidePanel;
    private final Runnable hideFeedback;
    private boolean scrubbing, menu, opened;
    private long seekTarget=C.TIME_UNSET,seekOrigin;
    private boolean playIconIsPause;
    private int seekStepMs, hideAfterMs;
    private final Runnable commitSeek=()->finishSeeking();
    private final ArrayList<Button> buttons = new ArrayList<>();

    static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static TextView label(Context c, int sp, int color, boolean bold) {
        TextView t = new TextView(c); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
    static GradientDrawable surface(Context c, int fill, int radius) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(fill); shape.setCornerRadius(dp(c, radius));
        return shape;
    }
    static Button button(Context c, String name, Runnable action) {
        Button b = new Button(c); b.setText(name); b.setAllCaps(false); b.setSingleLine(true);
        b.setStateListAnimator(null); styleButton(b,PlayerTheme.current(c)); b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setPadding(dp(c,15),0,dp(c,15),0); b.setFocusable(true); b.setId(View.generateViewId());
        b.setOnFocusChangeListener(Motion::focus);
        b.setOnClickListener(v -> action.run()); return b;
    }
    static void styleButton(Button button, PlayerTheme theme) {
        Context c=button.getContext();
        int[][] states={{android.R.attr.state_pressed},{android.R.attr.state_focused},{}};
        StateListDrawable shapes=new StateListDrawable();
        shapes.addState(states[0],surface(c,theme.pressed,24));
        shapes.addState(states[1],theme.accent(c,24));
        GradientDrawable idle=surface(c,PlayerTheme.withAlpha(theme.row,213),24);
        idle.setStroke(dp(c,1),PlayerTheme.withAlpha(theme.muted,62)); shapes.addState(states[2],idle);
        button.setBackground(shapes);
        button.setTextColor(new ColorStateList(states,new int[]{theme.onPressed,theme.onAccent,WHITE}));
        for(Drawable icon:button.getCompoundDrawablesRelative())if(icon!=null)icon.setTintList(button.getTextColors());
    }
    static void icon(Button b,int resource,int size){
        Drawable d=b.getContext().getDrawable(resource).mutate();
        int pixels=dp(b.getContext(),size);d.setBounds(0,0,pixels,pixels);
        d.setTintList(b.getTextColors());b.setCompoundDrawablesRelative(d,null,null,null);
        b.setCompoundDrawablePadding(dp(b.getContext(),7));
    }
    CinemaPanel(Context c, Player player, String title, Runnable audioMenu, Runnable subMenu, Runnable moreMenu, Runnable next) {
        super(c); this.player = player; setFocusable(true); setFocusableInTouchMode(true);
        sheet = new LinearLayout(c); sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClipToPadding(false);sheet.setClipChildren(false);
        sheet.setPadding(dp(c,42),dp(c,70),dp(c,42),dp(c,24));
        addView(sheet, new LayoutParams(-1,-2,Gravity.BOTTOM));
        LinearLayout hero=new LinearLayout(c);hero.setGravity(Gravity.CENTER_VERTICAL);sheet.addView(hero);
        heading = label(c,26,WHITE,true); heading.setText(title);heading.setLetterSpacing(-.022f);
        heading.setShadowLayer(dp(c,5),0,dp(c,1),0xdc000000);heading.setPadding(0,0,dp(c,12),0);
        hero.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        ending=label(c,14,WHITE,true);ending.setPadding(dp(c,12),dp(c,5),dp(c,12),dp(c,5));
        hero.addView(ending);ending.setVisibility(GONE);
        LinearLayout track=new LinearLayout(c);track.setGravity(Gravity.CENTER_VERTICAL);
        track.setPadding(0,dp(c,3),0,0);sheet.addView(track);
        audio = label(c,15,WHITE,true);audio.setPadding(0,0,dp(c,8),0);
        track.addView(audio,new LinearLayout.LayoutParams(0,-2,1));
        reserve=label(c,13,WHITE,false);track.addView(reserve);
        LinearLayout readout = new LinearLayout(c); readout.setGravity(Gravity.CENTER_VERTICAL);
        detail = label(c,13,WHITE,false); readout.addView(detail,new LinearLayout.LayoutParams(0,-2,1));
        time = label(c,14,WHITE,true); readout.addView(time);
        LinearLayout.LayoutParams readoutSize = new LinearLayout.LayoutParams(-1,-2);
        readoutSize.topMargin=dp(c,3); sheet.addView(readout,readoutSize);
        timeline = (MovieTimeBar) LayoutInflater.from(c).inflate(R.layout.movie_seek_bar,sheet,false);
        timeline.setId(View.generateViewId()); timeline.setFocusable(true);
        timeline.setContentDescription("Позиция в фильме");
        timeline.addListener(new TimeBar.OnScrubListener() {
            public void onScrubStart(TimeBar b, long pos) { scrubbing=true; removeCallbacks(hideSheet); showTime(pos); }
            public void onScrubMove(TimeBar b, long pos) { showTime(pos); }
            public void onScrubStop(TimeBar b, long pos, boolean cancel) {
                scrubbing=false; if (!cancel) player.seekTo(pos); schedule();
            }
        });
        sheet.addView(timeline);
        LinearLayout actions = new LinearLayout(c);actions.setClipChildren(false);actions.setClipToPadding(false);
        actions.setGravity(Gravity.CENTER_VERTICAL);sheet.addView(actions);
        play = action(actions,"Пауза",R.drawable.ic_pause,this::toggle);playIconIsPause=true;
        sound = action(actions,"Звук",R.drawable.ic_sound,audioMenu);
        action(actions,"Субтитры",R.drawable.ic_captions,subMenu);
        if(next!=null)action(actions,"Следующая серия",R.drawable.ic_next,next);
        action(actions,"Ещё",R.drawable.ic_options,moreMenu);
        actions.addView(new Space(c),new LinearLayout.LayoutParams(0,1,1));
        alarm=label(c,14,WHITE,true);alarm.setGravity(Gravity.CENTER_VERTICAL);alarm.setPadding(dp(c,10),0,0,0);
        alarm.setVisibility(GONE);actions.addView(alarm,new LinearLayout.LayoutParams(-2,-2));
        timeline.setNextFocusDownId(play.getId());
        for (int i=0;i<buttons.size();i++) {
            Button b=buttons.get(i); b.setNextFocusUpId(timeline.getId());
            b.setNextFocusLeftId(buttons.get(Math.max(i-1,0)).getId());
            b.setNextFocusRightId(buttons.get(Math.min(i+1,buttons.size()-1)).getId());
            b.setOnFocusChangeListener((v,focused)->{Motion.focus(v,focused);if(focused)schedule();});
        }
        feedback = label(c,21,WHITE,true); feedback.setPadding(dp(c,16),dp(c,7),dp(c,16),dp(c,7));
        LayoutParams tip = new LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        tip.bottomMargin=dp(c,32); addView(feedback,tip); feedback.setVisibility(GONE);
        hideFeedback=()->Motion.exit(feedback);
        setOnClickListener(v -> {if(visible())hidePanel();else show(false);});
        sheet.setVisibility(GONE);
        applyTheme(PlayerTheme.current(c));
        refreshControls();
    }
    void applyTheme(PlayerTheme theme) {
        Context c=getContext();
        int shade=PlayerTheme.mix(0xff04060b,theme.panel,.23f);
        sheet.setBackground(new PanelShade(shade));
        audio.setTextColor(PlayerTheme.mix(theme.accentText,WHITE,.21f));
        reserve.setTextColor(theme.muted);
        textIcon(ending,R.drawable.ic_clock,15,theme.accentText);
        ending.setBackground(surface(c,PlayerTheme.withAlpha(theme.row,207),20));
        alarm.setTextColor(theme.accentText);
        textIcon(alarm,R.drawable.ic_sleep,17,theme.accentText);
        detail.setTextColor(theme.muted);
        timeline.colors(theme);
        feedback.setBackground(surface(c,PlayerTheme.withAlpha(theme.panel,239),28));
        for(Button button:buttons)styleButton(button,theme);
    }
    private void textIcon(TextView label,int resource,int size,int tint){
        int px=dp(getContext(),size);Drawable icon=getContext().getDrawable(resource).mutate();
        icon.setBounds(0,0,px,px);icon.setTint(tint);
        label.setCompoundDrawablesRelative(icon,null,null,null);label.setCompoundDrawablePadding(dp(getContext(),6));
    }
    void refreshControls() {
        seekStepMs=PlayerSettings.SEEK.value(getContext());
        hideAfterMs=PlayerSettings.HIDE.value(getContext());
        timeline.setKeyTimeIncrement(seekStepMs);
        schedule();
    }
    private Button action(LinearLayout row, String name,int glyph, Runnable click) {
        Button b = button(getContext(),name,click); buttons.add(b);
        icon(b,glyph,19);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2,dp(getContext(),42));
        if(buttons.size()>1)p.leftMargin=dp(getContext(),11);
        row.addView(b,p);return b;
    }
    static String clock(long ms) {
        long sec = Math.max(0,ms/1000), h=sec/3600;
        return h>0 ? String.format(Locale.ROOT,"%d:%02d:%02d",h,sec/60%60,sec%60)
                : String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);
    }
    private void showTime(long pos) {
        long duration=player.getDuration();
        time.setText(duration>0 ? clock(pos)+"  /  "+clock(duration) : clock(pos));
        String finish=player.isCurrentMediaItemLive()?"":PlayClock.finish(System.currentTimeMillis(),
                duration,pos,player.getPlaybackParameters().speed,java.time.ZoneId.systemDefault());
        ending.setVisibility(finish.isEmpty()?GONE:VISIBLE);
        if(!finish.isEmpty())ending.setText(getContext().getString(R.string.finishes_at,finish));
    }
    void showAudioSummary(boolean show){audio.setVisibility(show?VISIBLE:INVISIBLE);}
    void update(String format, String info, String status, String sleep, long[] downloadedTimes) {
        if (!visible()) return;
        audio.setText(format); detail.setText(info);
        reserve.setText(status);alarm.setText(sleep);
        alarm.setVisibility(sleep.isEmpty()?GONE:VISIBLE);
        long position=player.getCurrentPosition();
        timeline.showDownloaded(Math.max(0,player.getDuration()),position,player.getBufferedPosition(),downloadedTimes);
        timeline.setEnabled(player.isCurrentMediaItemSeekable());
        if(!scrubbing){
            long shown=seekTarget!=C.TIME_UNSET?seekTarget:position;
            timeline.setPosition(shown);showTime(shown);
        }
        boolean pause=player.getPlayWhenReady();
        if(pause!=playIconIsPause){playIconIsPause=pause;
            play.setText(pause?"Пауза":"Смотреть");icon(play,pause?R.drawable.ic_pause:R.drawable.ic_play,19);}
    }
    boolean visible() {return opened;}
    void title(String value){heading.setText(value);}
    void show(boolean focusAudio) {
        removeCallbacks(hideFeedback);feedback.animate().cancel();feedback.setVisibility(GONE);
        if(!opened){opened=true;Motion.enter(sheet,0,15,205);}
        Button target=focusAudio ? sound : play;
        if(!target.requestFocus())target.requestFocusFromTouch();
        schedule();
    }
    void hidePanel() {
        removeCallbacks(hideSheet);if(!opened)return;
        opened=false;requestFocus();Motion.exit(sheet);
    }
    void menu(boolean open) {
        menu=open;
        if(opened) {
            sheet.animate().cancel();
            sheet.animate().translationY(0).alpha(open?.0f:1f)
                    .setDuration(Motion.enabled(getContext())?125:0).withEndAction(null).start();
        }
        schedule();
    }
    private void schedule() {
        removeCallbacks(hideSheet);
        if(visible() && hasWindowFocus() && player.getPlayWhenReady() && !menu && !scrubbing && hideAfterMs>0)
            postDelayed(hideSheet,hideAfterMs);
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(sheet!=null)schedule();
    }
    void playStateChanged() { schedule(); }
    private void toggle(){if(player.getPlayWhenReady())player.pause();else player.play();show(false);}
    private void previewSeek(long delta){
        if(!player.isCurrentMediaItemSeekable())return;
        if(seekTarget==C.TIME_UNSET){seekOrigin=player.getCurrentPosition();seekTarget=seekOrigin;}
        seekTarget=Math.max(0,seekTarget+delta);
        long max=player.getDuration();if(max>0)seekTarget=Math.min(seekTarget,max);
        long moved=seekTarget-seekOrigin;
        if(!visible()){
            feedback.setText(getContext().getString(R.string.seek_delta,(moved>=0?"+":"−")+clock(Math.abs(moved)),clock(seekTarget)));
            removeCallbacks(hideFeedback);
            if(feedback.getVisibility()!=VISIBLE || feedback.getAlpha()<1f)Motion.enter(feedback,0,5,110);
        }else{showTime(seekTarget);schedule();}
    }
    private void finishSeeking(){
        if(seekTarget==C.TIME_UNSET)return;
        long target=seekTarget;seekTarget=C.TIME_UNSET;
        player.seekTo(target);postDelayed(hideFeedback,1100);
    }
    boolean remote(KeyEvent e) {
        int code=e.getKeyCode(); boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
        if(visible() && down) schedule();
        if(code==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code==KeyEvent.KEYCODE_SPACE){
            if(down && e.getRepeatCount()==0)toggle();return true;
        }
        if(code==KeyEvent.KEYCODE_MEDIA_PLAY || code==KeyEvent.KEYCODE_MEDIA_PAUSE){
            if(down){if(code==KeyEvent.KEYCODE_MEDIA_PLAY)player.play();else player.pause();}
            return true;
        }
        boolean arrow=code==KeyEvent.KEYCODE_DPAD_LEFT || code==KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean skip=code==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code==KeyEvent.KEYCODE_MEDIA_REWIND;
        if(skip || (!visible() && arrow)){
            int rep=e.getRepeatCount();
            if(down){
                removeCallbacks(commitSeek);
                if(rep==0 || e.isLongPress() || (rep>=5 && rep%5==0)){
                    long step=rep==0?seekStepMs:60_000;
                    previewSeek(code==KeyEvent.KEYCODE_DPAD_LEFT || code==KeyEvent.KEYCODE_MEDIA_REWIND?-step:step);
                }
                if(seekTarget!=C.TIME_UNSET)postDelayed(commitSeek,1000);
            }else if(seekTarget!=C.TIME_UNSET){
                removeCallbacks(commitSeek);postDelayed(commitSeek,170);
            }
            return true;
        }
        if(!visible() && (code==KeyEvent.KEYCODE_DPAD_CENTER || code==KeyEvent.KEYCODE_ENTER ||
                code==KeyEvent.KEYCODE_DPAD_UP || code==KeyEvent.KEYCODE_DPAD_DOWN)) {
            if(!down)show(code==KeyEvent.KEYCODE_DPAD_UP); return true;
        }
        return false;
    }
    void detach() {
        removeCallbacks(hideSheet);removeCallbacks(hideFeedback);removeCallbacks(commitSeek);
        sheet.animate().cancel();feedback.animate().cancel();
        for(Button button:buttons)button.animate().cancel();
    }
}

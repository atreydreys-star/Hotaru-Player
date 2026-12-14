package ru.vlad.valerioncinema;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;

final class TvMenu {
    static class Item {
        final String title, detail;
        final int icon;
        final boolean wrapTitle;
        Item(String title,String detail,int icon){this(title,detail,icon,false);}
        Item(String title,String detail,int icon,boolean wrapTitle){this.title=title;this.detail=detail;this.icon=icon;this.wrapTitle=wrapTitle;}
    }
    static final class Action extends Item {
        final Runnable onSelect;
        Action(String title,String detail,int icon,Runnable onSelect){
            super(title,detail,icon);
            this.onSelect=onSelect;
        }
    }
    final Context context;
    final Dialog dialog;
    final LinearLayout card;
    final Button close;
    final int width;
    final PlayerTheme theme;
    int dp(int n){return CinemaPanel.dp(context,n);}
    ImageView image(int id,int color){
        ImageView icon=new ImageView(context);
        icon.setImageResource(id);icon.setColorFilter(color);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }
    private TvMenu(Context c,String heading,int symbol,Runnable onDismiss){
        this(c,heading,symbol,450,onDismiss);
    }
    TvMenu(Context c,String heading,int symbol,int widthDp,Runnable onDismiss){
        context=c; dialog=new Dialog(c);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        theme=PlayerTheme.current(c);
        width=Math.min(dp(widthDp),(int)(c.getResources().getDisplayMetrics().widthPixels*.91));
        card=new LinearLayout(c);card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable face=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{
                PlayerTheme.mix(theme.panel,theme.primary,.095f),theme.panel,
                PlayerTheme.mix(theme.panel,0xff070b12,.44f)});
        face.setCornerRadius(dp(20));face.setStroke(dp(1),PlayerTheme.withAlpha(theme.accentText,67));card.setBackground(face);
        card.setPadding(dp(17),dp(15),dp(17),dp(16));
        LinearLayout header=new LinearLayout(c);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(5),0,0,dp(12));card.addView(header);
        ImageView logo=image(symbol,theme.onAccent);
        logo.setBackground(theme.accent(c,13));logo.setPadding(dp(8),dp(8),dp(8),dp(8));
        header.addView(logo,new LinearLayout.LayoutParams(dp(38),dp(38)));
        TextView title=CinemaPanel.label(c,22,CinemaPanel.WHITE,true);title.setText(heading);
        title.setPadding(dp(10),0,dp(6),0);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        close=CinemaPanel.button(c,"",dialog::cancel);
        close.setContentDescription("Закрыть");close.setPadding(dp(9),0,0,0);
        CinemaPanel.icon(close,R.drawable.ic_close,18);
        header.addView(close,new LinearLayout.LayoutParams(dp(36),dp(36)));
        dialog.setContentView(card);
        dialog.setOnDismissListener(d->{if(onDismiss!=null)onDismiss.run();});
    }
    void open(View focus){
        Window w=dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams attrs=w.getAttributes();
        attrs.width=width;attrs.height=WindowManager.LayoutParams.WRAP_CONTENT;attrs.gravity=Gravity.END|Gravity.CENTER_VERTICAL;
        attrs.x=dp(30);attrs.dimAmount=.42f;attrs.windowAnimations=0;w.setAttributes(attrs);
        dialog.show();
        if(focus!=null){
            focus.setFocusableInTouchMode(true);
            focus.requestFocus();
        }
        Motion.enter(card,14,0,185);
    }
    private LinearLayout option(Item item,boolean selected,boolean choices,Runnable click){
        LinearLayout row=new LinearLayout(context);row.setOrientation(LinearLayout.HORIZONTAL);
        row.setId(View.generateViewId());row.setGravity(Gravity.CENTER_VERTICAL);row.setFocusable(true);row.setClickable(true);
        row.setPadding(dp(12),dp(5),dp(11),dp(5));row.setMinimumHeight(dp(item instanceof Action ? 54 : item.detail.isEmpty()?44:57));
        ImageView icon=image(item.icon,theme.muted);
        row.addView(icon,new LinearLayout.LayoutParams(dp(21),dp(21)));
        LinearLayout labels=new LinearLayout(context);labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(13),0,dp(6),0);row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        TextView main=CinemaPanel.label(context,16,CinemaPanel.WHITE,true);
        if(item.wrapTitle){main.setSingleLine(false);main.setMaxLines(3);}
        main.setText(item.title);labels.addView(main);
        TextView sub=CinemaPanel.label(context,13,theme.muted,false);
        sub.setSingleLine(false);sub.setMaxLines(2);sub.setText(item.detail);
        if(!item.detail.isEmpty())labels.addView(sub);
        ImageView tick=image(selected?R.drawable.ic_check:R.drawable.ic_chevron,theme.accentText);
        if(selected || item instanceof Action)row.addView(tick,new LinearLayout.LayoutParams(dp(selected?20:16),dp(selected?20:16)));
        row.setContentDescription(item.title+(item.detail.isEmpty()?"":", "+item.detail));
        if(choices)row.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo node){
                super.onInitializeAccessibilityNodeInfo(host,node);node.setCheckable(true);node.setChecked(selected);
            }
        });
        View.OnFocusChangeListener highlight=(v,focus)->{
            int color=focus?theme.onAccent:CinemaPanel.WHITE;
            row.setBackground(focus?theme.accent(context,12):CinemaPanel.surface(context,
                    selected?theme.selectedRow:PlayerTheme.withAlpha(theme.row,171),12));
            main.setTextColor(color);sub.setTextColor(focus?theme.onAccent:theme.muted);
            icon.setColorFilter(focus?theme.onAccent:selected?theme.accentText:theme.muted);
            tick.setColorFilter(focus?theme.onAccent:selected?theme.accentText:theme.muted);
            tick.setAlpha(focus || selected?1f:.55f);
            Motion.nudge(icon,focus);
        };
        highlight.onFocusChange(row,false);row.setOnFocusChangeListener(highlight);
        row.setOnClickListener(v->{dialog.dismiss();click.run();});
        return row;
    }
    static Dialog show(Context c,String title,int icon,List<? extends Item> items,int active,IntConsumer select,Runnable onClose){
        return show(c,title,icon,items,active,Math.max(0,active),select,onClose);
    }
    static Dialog show(Context c,String title,int icon,List<? extends Item> items,int active,int focus,IntConsumer select,Runnable onClose){
        TvMenu m=new TvMenu(c,title,icon,onClose);
        LinearLayout rows=new LinearLayout(c);rows.setOrientation(LinearLayout.VERTICAL);
        List<View> views=m.addRows(rows,items,active,select);
        m.addScroll(rows);
        m.verticalFocus(views);
        View choice=views.isEmpty()?m.close:views.get(focus);
        m.close.setNextFocusDownId(choice.getId());m.open(choice);
        return m.dialog;
    }
    private List<View> addRows(LinearLayout rows,List<? extends Item> items,int active,IntConsumer select){
        List<View> views=new ArrayList<>();
        for(int i=0;i<items.size();i++){
            final int index=i;
            LinearLayout row=option(items.get(i),active==i,active>=0,()->select.accept(index));
            row.setTag(items.get(i).title);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            if(i>0)lp.topMargin=dp(5);
            rows.addView(row,lp);views.add(row);
        }
        return views;
    }
    void addScroll(LinearLayout rows){
        ScrollView scroll=new ScrollView(context);scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);scroll.addView(rows);
        int height=context.getResources().getDisplayMetrics().heightPixels;
        int inner=width-2*dp(17);
        rows.measure(View.MeasureSpec.makeMeasureSpec(inner,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        card.addView(scroll,new LinearLayout.LayoutParams(-1,Math.min(rows.getMeasuredHeight(),Math.max(dp(110),height-dp(132)))));
    }
    private void verticalFocus(List<View> views){
        for(int i=0;i<views.size();i++){
            View row=views.get(i);
            row.setNextFocusUpId(i==0?close.getId():views.get(i-1).getId());
            row.setNextFocusDownId(views.get(Math.min(i+1,views.size()-1)).getId());
        }
    }
    static Dialog controls(Context c,List<Action> preferences,List<Action> playback,String focus){
        String controls="Настройки Hotaru";
        boolean watching=!playback.isEmpty();
        TvMenu m=new TvMenu(c,watching?"Меню плеера":controls,R.drawable.ic_options,watching?682:450,null);
        boolean wide=watching && m.width>=m.dp(550);
        LinearLayout groups=new LinearLayout(c);
        groups.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        List<View> left=m.actionGroup(groups,watching?"Плеер":null,preferences,wide);
        if(watching){
            List<View> right=m.actionGroup(groups,"Просмотр",playback,wide);
            if(wide){
                for(int i=0;i<left.size();i++)
                    left.get(i).setNextFocusRightId(right.get(Math.min(i,right.size()-1)).getId());
                for(int i=0;i<right.size();i++)
                    right.get(i).setNextFocusLeftId(left.get(Math.min(i,left.size()-1)).getId());
            }else{
                View end=left.get(left.size()-1),start=right.get(0);
                end.setNextFocusDownId(start.getId());start.setNextFocusUpId(end.getId());
            }
        }
        m.addScroll(groups);
        View choice=focus==null?null:groups.findViewWithTag(focus);
        if(choice==null)choice=left.get(0);
        m.close.setNextFocusDownId(choice.getId());m.open(choice);
        return m.dialog;
    }
    private List<View> actionGroup(LinearLayout parent,String title,List<Action> actions,boolean wide){
        LinearLayout column=new LinearLayout(context);column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams layout=wide?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2);
        if(parent.getChildCount()>0){
            if(wide)layout.leftMargin=dp(12);else layout.topMargin=dp(12);
        }
        parent.addView(column,layout);
        if(title!=null){
            TextView header=CinemaPanel.label(context,12,theme.accentText,true);
            header.setText(title.toUpperCase(java.util.Locale.ROOT));header.setLetterSpacing(.11f);
            header.setAccessibilityHeading(true);header.setPadding(dp(5),0,0,dp(7));
            column.addView(header);
        }
        List<View> rows=addRows(column,actions,-1,index->actions.get(index).onSelect.run());
        verticalFocus(rows);
        return rows;
    }
    static Dialog upNext(Context c,String name,boolean autoplay,Runnable next,Runnable leave) {
        TvMenu m=new TvMenu(c,"Следующая серия",R.drawable.ic_next,null);
        TextView info=CinemaPanel.label(c,15,m.theme.muted,false);
        info.setPadding(m.dp(6),0,0,m.dp(10));m.card.addView(info);
        View play=m.option(new Item("Смотреть",name,R.drawable.ic_play),false,false,next);
        View stop=m.option(new Item("Вернуться в каталог","",R.drawable.ic_back),false,false,leave);
        play.setFocusableInTouchMode(true);
        m.card.addView(play);m.card.addView(stop);
        play.setNextFocusDownId(stop.getId());stop.setNextFocusUpId(play.getId());
        m.close.setNextFocusDownId(play.getId());m.close.setOnClickListener(v->{m.dialog.dismiss();leave.run();});
        m.dialog.setOnCancelListener(d->leave.run());
        android.os.Handler h=new android.os.Handler(android.os.Looper.getMainLooper());
        long deadline=android.os.SystemClock.elapsedRealtime()+10_000;
        Runnable timer=new Runnable(){public void run(){
            if(!m.dialog.isShowing())return;
            long left=deadline-android.os.SystemClock.elapsedRealtime();
            if(left<=0){m.dialog.dismiss();next.run();}
            else{info.setText(c.getString(R.string.starts_in,(left+999)/1000));h.postDelayed(this,250);}
        }};
        m.dialog.setOnKeyListener((dialog,key,event)->{
            if(autoplay && event.getAction()==android.view.KeyEvent.ACTION_DOWN &&
                    (key==android.view.KeyEvent.KEYCODE_DPAD_UP || key==android.view.KeyEvent.KEYCODE_DPAD_DOWN)){
                h.removeCallbacks(timer);
                info.setText("Автопереход остановлен");
            }
            return false;
        });
        m.dialog.setOnDismissListener(d->h.removeCallbacks(timer));
        info.setText(autoplay?"Начнётся через 10 с":"Автопереход выключен");
        m.open(play);if(autoplay)h.postDelayed(timer,300);
        return m.dialog;
    }
    static Dialog edit(Context c,String title,int icon,String value,int inputType,String action,Function<String,String> save,Runnable onClose){
        TvMenu m=new TvMenu(c,title,icon,onClose);
        EditText field=new EditText(c);field.setSingleLine(true);field.setInputType(inputType);
        field.setTextColor(CinemaPanel.WHITE);field.setTextSize(20);field.setPadding(m.dp(12),0,m.dp(12),0);
        field.setBackground(CinemaPanel.surface(c,m.theme.row,8));
        field.setHighlightColor(PlayerTheme.withAlpha(m.theme.primary,110));
        if(android.os.Build.VERSION.SDK_INT>=29 && field.getTextCursorDrawable()!=null){
            android.graphics.drawable.Drawable cursor=field.getTextCursorDrawable().mutate();
            cursor.setTint(m.theme.primary);field.setTextCursorDrawable(cursor);
        }
        field.setText(value);field.setSelectAllOnFocus(true);
        m.card.addView(field,new LinearLayout.LayoutParams(-1,m.dp(50)));
        LinearLayout actions=new LinearLayout(c);actions.setPadding(0,m.dp(14),0,0);m.card.addView(actions);
        Button accept=CinemaPanel.button(c,action,()->{
            String error=save.apply(field.getText().toString().trim());
            if(error==null)m.dialog.dismiss();else field.setError(error);
        });
        CinemaPanel.icon(accept,R.drawable.ic_check,17);
        actions.addView(accept,new LinearLayout.LayoutParams(-2,m.dp(40)));
        field.setNextFocusDownId(accept.getId());
        m.open(field);field.post(field::selectAll);
        return m.dialog;
    }
}

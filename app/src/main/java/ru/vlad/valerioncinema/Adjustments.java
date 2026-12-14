package ru.vlad.valerioncinema;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.ArrayList;
import java.util.function.IntFunction;

/** Arrow keys preview values. The selection is committed only by the Apply button. */
final class Adjustments {
    final TvMenu menu;
    final Context context;
    final PlayerTheme theme;
    final LinearLayout body;
    private final ArrayList<Choice> choices=new ArrayList<>();
    private Runnable refresh;
    private Button apply;
    private java.util.function.BooleanSupplier allowed=()->true;
    int dp(int dp){return menu.dp(dp);}
    LinearLayout.LayoutParams size(int width,int height,int margin) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width<0?width:dp(width),height<0?height:dp(height));
        p.topMargin=dp(margin);return p;
    }
    Adjustments(Context c,String title,int icon) {
        menu=new TvMenu(c,title,icon,500,null);context=c;theme=menu.theme;
        body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
    }
    Choice row(String name,int icon,int count,int saved,int initial,IntFunction<String> label){
        Choice step=new Choice(name,icon,count,saved,initial,label);
        choices.add(step);
        body.addView(step,size(-1,64,7));
        return step;
    }
    void validate(java.util.function.BooleanSupplier check){allowed=check;}
    void canApply(boolean ok){
        if(apply==null)return;
        apply.setText(ok?"Применить":"Мало места");
        apply.setAlpha(ok?1f:.63f);
    }
    Dialog show(Runnable changed,Runnable save,Runnable cancel){
        refresh=changed;
        LinearLayout buttons=new LinearLayout(context);
        buttons.setClipChildren(false);buttons.setClipToPadding(false);
        buttons.setPadding(dp(4),dp(3),dp(4),dp(3));
        body.addView(buttons,size(-1,-2,9));
        apply=CinemaPanel.button(context,"Применить",()->{
            if(!allowed.getAsBoolean()){choices.get(0).requestFocus();return;}
            menu.dialog.dismiss();save.run();
        });
        CinemaPanel.icon(apply,R.drawable.ic_check,18);
        Button reset=CinemaPanel.button(context,"По умолчанию",()->{
            for (Choice row:choices)row.select(row.initial);
            choices.get(0).requestFocus();
        });
        CinemaPanel.icon(reset,R.drawable.ic_restart,17);
        buttons.addView(apply,new LinearLayout.LayoutParams(0,dp(42),1));
        LinearLayout.LayoutParams second=new LinearLayout.LayoutParams(0,dp(42),1);
        second.leftMargin=dp(12);buttons.addView(reset,second);
        for(int i=0;i<choices.size();i++){
            Choice row=choices.get(i);
            View next=i+1<choices.size()?choices.get(i+1):apply;
            row.setNextFocusUpId(i==0?menu.close.getId():choices.get(i-1).getId());
            row.setNextFocusDownId(next.getId());
            row.setOnClickListener(v->next.requestFocus());
        }
        View first=choices.get(0);
        menu.close.setNextFocusDownId(first.getId());
        reset.setNextFocusUpId(choices.get(choices.size()-1).getId());
        apply.setNextFocusUpId(reset.getNextFocusUpId());
        apply.setNextFocusRightId(reset.getId());reset.setNextFocusLeftId(apply.getId());
        menu.dialog.setOnCancelListener(d->cancel.run());
        changed.run();menu.addScroll(body);menu.open(first);
        return menu.dialog;
    }
    final class Choice extends LinearLayout {
        private final String name;
        private final int count,initial;
        private final IntFunction<String> label;
        private final TextView value;
        private final ImageView left,right,icon;
        private final Rail rail;
        int selected;
        Choice(String name,int res,int count,int saved,int initial,IntFunction<String> label){
            super(Adjustments.this.context);this.name=name;this.label=label;this.count=count;this.initial=initial;
            setOrientation(VERTICAL);setFocusable(true);setClickable(true);setId(View.generateViewId());
            setPadding(dp(13),dp(5),dp(13),dp(5));setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout line=new LinearLayout(context);line.setGravity(Gravity.CENTER_VERTICAL);
            addView(line,size(-1,34,0));
            icon=menu.image(res,theme.accentText);line.addView(icon,size(20,20,0));
            TextView title=CinemaPanel.label(context,16,CinemaPanel.WHITE,true);
            title.setText(name);title.setPadding(dp(10),0,0,0);line.addView(title,new LayoutParams(0,-2,1));
            left=arrow(line,-1);
            value=CinemaPanel.label(context,16,theme.accentText,true);value.setGravity(Gravity.CENTER);
            value.setMinWidth(dp(94));value.setMaxWidth(dp(192));
            line.addView(value,size(-2,-2,0));
            right=arrow(line,1);
            rail=new Rail(context,count);addView(rail,size(-1,15,0));
            select(saved);
            setOnFocusChangeListener((v,has)->highlight(has));highlight(false);
            setAccessibilityDelegate(new AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo node){
                    super.onInitializeAccessibilityNodeInfo(host,node);
                    node.setClassName(SeekBar.class.getName());
                    node.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,0,count-1,selected));
                    if(selected>0)node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
                    if(selected<count-1)node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                }
                @Override public boolean performAccessibilityAction(View host,int action,android.os.Bundle args){
                    if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){
                        select(selected+(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD?1:-1));return true;
                    }
                    return super.performAccessibilityAction(host,action,args);
                }
            });
        }
        private ImageView arrow(LinearLayout line,int by){
            ImageView arrow=menu.image(R.drawable.ic_chevron,theme.accentText);
            arrow.setPadding(dp(8),dp(7),dp(8),dp(7));
            if(by<0)arrow.setScaleX(-1);
            arrow.setOnClickListener(v->{requestFocus();select(selected+by);});
            arrow.setFocusable(false);line.addView(arrow,size(36,34,0));return arrow;
        }
        private void highlight(boolean on) {
            GradientDrawable bg=CinemaPanel.surface(context,on?theme.selectedRow:theme.row,13);
            bg.setStroke(dp(on?2:1),on?theme.accentText:theme.edge);setBackground(bg);
            icon.setColorFilter(on?theme.accentText:theme.muted);rail.active=on;rail.invalidate();
        }
        private void select(int index){
            if(index<0 || index>=count)return;
            selected=index;String text=label.apply(index);
            value.setText(text);setContentDescription(name+", "+text);
            left.setAlpha(index>0?1f:.23f);right.setAlpha(index<count-1?1f:.23f);
            rail.move(index/(float)(count-1));
            if(refresh!=null)refresh.run();
        }
        @Override public boolean onKeyDown(int key,KeyEvent event){
            if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT){
                select(selected+(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1));return true;
            }
            return super.onKeyDown(key,event);
        }
    }
    final class Rail extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int stops;
        private float fraction;
        boolean active;
        private ValueAnimator animation;
        Rail(Context c,int stops){super(c);this.stops=stops;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void move(float target){
            if(animation!=null)animation.cancel();
            if(!isLaidOut() || !Motion.enabled(context)){
                fraction=target;invalidate();return;
            }
            animation=ValueAnimator.ofFloat(fraction,target);animation.setDuration(155);
            animation.setInterpolator(Motion.EASE);
            animation.addUpdateListener(a->{fraction=(float)a.getAnimatedValue();invalidate();});
            animation.start();
        }
        @Override protected void onDetachedFromWindow(){if(animation!=null)animation.cancel();super.onDetachedFromWindow();}
        @Override protected void onDraw(Canvas canvas){
            int margin=dp(6), w=getWidth()-margin*2, y=getHeight()/2;
            float x=margin+w*fraction;
            paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(dp(3));
            paint.setColor(theme.edge);canvas.drawLine(margin,y,margin+w,y,paint);
            paint.setColor(theme.accentText);canvas.drawLine(margin,y,x,y,paint);
            for(int i=0;i<stops;i++){
                float t=i/(float)(stops-1);paint.setColor(t<=fraction?theme.accentText:theme.muted);
                canvas.drawCircle(margin+w*t,y,dp(2),paint);
            }
            paint.setColor(theme.panel);canvas.drawCircle(x,y,dp(active?7:6),paint);
            paint.setColor(active?CinemaPanel.WHITE:theme.accentText);canvas.drawCircle(x,y,dp(active?5:4),paint);
        }
    }
}

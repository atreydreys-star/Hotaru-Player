package ru.vlad.valerioncinema;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.function.Consumer;

/** D-pad focus previews a palette; only OK or a tap commits it. */
final class ThemePicker {
    private final Context context;
    private final TvMenu menu;
    private final PlayerTheme saved;
    private final Consumer<PlayerTheme> preview, choose;
    private final LinearLayout body, sample;
    private final ImageView play;
    private final TextView name, description;
    private final View played, unplayed;

    static Dialog show(Context c, Consumer<PlayerTheme> preview, Consumer<PlayerTheme> choose, Runnable cancel) {
        return new ThemePicker(c,preview,choose).open(cancel);
    }

    private int dp(int value) { return CinemaPanel.dp(context,value); }
    private LinearLayout.LayoutParams size(int width,int height) {
        return new LinearLayout.LayoutParams(width<0?width:dp(width), height<0?height:dp(height));
    }

    private ThemePicker(Context c,Consumer<PlayerTheme> preview,Consumer<PlayerTheme> choose) {
        context=c;
        this.preview=preview;
        this.choose=choose;
        saved=PlayerTheme.current(c);
        menu=new TvMenu(c,"Тема оформления",R.drawable.ic_palette,536,null);
        body=new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);

        sample=new LinearLayout(c);
        sample.setOrientation(LinearLayout.VERTICAL);
        sample.setPadding(dp(15),dp(11),dp(15),dp(10));
        body.addView(sample,size(-1,-2));
        LinearLayout line=new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        sample.addView(line,size(-1,-2));
        play=new ImageView(c);
        play.setImageResource(R.drawable.ic_play);
        play.setPadding(dp(10),dp(10),dp(10),dp(10));
        play.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(play,size(40,40));
        LinearLayout words=new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(12),0,0,0);
        line.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        name=CinemaPanel.label(c,21,CinemaPanel.WHITE,true);
        description=CinemaPanel.label(c,14,saved.muted,false);
        words.addView(name);words.addView(description);
        LinearLayout bar=new LinearLayout(c);
        LinearLayout.LayoutParams track=size(-1,4);track.topMargin=dp(10);
        sample.addView(bar,track);
        played=new View(c);unplayed=new View(c);
        bar.addView(played,new LinearLayout.LayoutParams(0,-1,2));
        bar.addView(unplayed,new LinearLayout.LayoutParams(0,-1,1));
    }

    private void display(PlayerTheme theme) {
        GradientDrawable background=CinemaPanel.surface(context,theme.row,11);
        background.setStroke(dp(1),theme.edge);
        sample.setBackground(background);
        play.setBackground(theme.accent(context,10));
        play.setColorFilter(theme.onAccent);
        name.setText(theme.title);
        description.setText(theme.colors);
        description.setTextColor(theme.muted);
        played.setBackground(theme.accent(context,3));
        unplayed.setBackground(CinemaPanel.surface(context,theme.edge,3));
        preview.accept(theme);
    }

    private View tile(PlayerTheme theme) {
        boolean selected=theme==saved || theme.isAutomatic() && saved.isAutomatic();
        LinearLayout tile=new LinearLayout(context);
        tile.setId(View.generateViewId());
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(11),0,dp(10),0);
        View swatch=new View(context);
        swatch.setBackground(theme.accent(context,6));
        tile.addView(swatch,size(27,20));
        TextView title=CinemaPanel.label(context,16,CinemaPanel.WHITE,true);
        title.setText(theme.title);title.setPadding(dp(9),0,dp(3),0);
        tile.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(theme.isAutomatic()){
            TextView source=CinemaPanel.label(context,14,theme.muted,false);
            source.setText(theme.colors);
            source.setMaxWidth(dp(164));
            source.setPadding(0,0,dp(8),0);
            tile.addView(source,size(-2,-2));
        }
        if(selected){
            ImageView tick=new ImageView(context);
            tick.setImageResource(R.drawable.ic_check);tick.setColorFilter(theme.secondary);
            tile.addView(tick,size(17,17));
        }
        tile.setContentDescription(theme.title+", "+theme.colors);
        tile.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo node) {
                super.onInitializeAccessibilityNodeInfo(v,node);node.setCheckable(true);node.setChecked(selected);
            }
        });
        View.OnFocusChangeListener focus=(row,focused)->{
            GradientDrawable bg=CinemaPanel.surface(context,focused?theme.selectedRow:saved.row,9);
            bg.setStroke(dp(focused?2:1),focused?theme.primary:saved.edge);
            row.setBackground(bg);
            Motion.nudge(swatch,focused);
            if(focused)display(theme);
        };
        focus.onFocusChange(tile,false);
        tile.setOnFocusChangeListener(focus);
        tile.setOnClickListener(v->{menu.dialog.dismiss();choose.accept(theme);});
        return tile;
    }

    private ArrayList<View> column(LinearLayout grid,boolean paired) {
        LinearLayout column=new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams col=new LinearLayout.LayoutParams(0,-2,1);
        if(paired)col.leftMargin=dp(10);
        grid.addView(column,col);
        TextView header=CinemaPanel.label(context,14,saved.muted,true);
        header.setText(paired?"Два цвета":"Один цвет");
        header.setPadding(dp(2),0,0,dp(6));column.addView(header);
        ArrayList<View> rows=new ArrayList<>();
        for(PlayerTheme theme:PlayerTheme.presets()) {
            if(theme.paired()!=paired)continue;
            View row=tile(theme);
            row.setTag(theme);
            LinearLayout.LayoutParams p=size(-1,43);
            if(!rows.isEmpty())p.topMargin=dp(5);
            column.addView(row,p);rows.add(row);
        }
        return rows;
    }

    private Dialog open(Runnable cancel) {
        View auto=tile(PlayerTheme.source(context));
        LinearLayout.LayoutParams autoSize=size(-1,43);autoSize.topMargin=dp(8);
        body.addView(auto,autoSize);
        LinearLayout grid=new LinearLayout(context);
        LinearLayout.LayoutParams gridSize=size(-1,-2);gridSize.topMargin=dp(8);
        body.addView(grid,gridSize);
        ArrayList<View> singles=column(grid,false),doubles=column(grid,true);
        for(int col=0;col<2;col++){
            ArrayList<View> here=col==0?singles:doubles, across=col==0?doubles:singles;
            for(int i=0;i<here.size();i++){
                View v=here.get(i);
                int other=across.get(Math.min(i,across.size()-1)).getId();
                v.setNextFocusLeftId(col==0?v.getId():other);
                v.setNextFocusRightId(col==0?other:v.getId());
                v.setNextFocusUpId(i==0?auto.getId():here.get(i-1).getId());
                v.setNextFocusDownId(here.get(Math.min(here.size()-1,i+1)).getId());
            }
        }
        TextView help=CinemaPanel.label(context,13,saved.muted,false);
        help.setText(R.string.theme_help);help.setPadding(dp(2),dp(10),0,0);
        body.addView(help);
        ScrollView scroll=new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);scroll.setFocusable(false);scroll.addView(body);
        int inner=menu.width-2*dp(17);
        int exact=View.MeasureSpec.makeMeasureSpec(inner,View.MeasureSpec.EXACTLY);
        int free=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED);
        body.measure(exact,free);menu.card.measure(View.MeasureSpec.makeMeasureSpec(menu.width,View.MeasureSpec.EXACTLY),free);
        int available=context.getResources().getDisplayMetrics().heightPixels-menu.card.getMeasuredHeight()-dp(30);
        menu.card.addView(scroll,new LinearLayout.LayoutParams(-1,Math.min(body.getMeasuredHeight(),Math.max(dp(90),available))));
        View first=saved.isAutomatic()?auto:grid.findViewWithTag(saved);
        auto.setNextFocusUpId(menu.close.getId());
        auto.setNextFocusDownId((!saved.isAutomatic() && saved.paired()?doubles:singles).get(0).getId());
        auto.setNextFocusLeftId(auto.getId());auto.setNextFocusRightId(auto.getId());
        menu.close.setNextFocusDownId(auto.getId());
        menu.dialog.setOnCancelListener(dialog->{preview.accept(saved);cancel.run();});
        display(saved);menu.open(first);
        return menu.dialog;
    }
}

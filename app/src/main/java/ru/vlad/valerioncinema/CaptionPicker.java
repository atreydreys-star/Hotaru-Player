package ru.vlad.valerioncinema;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.*;
import androidx.media3.common.text.Cue;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.SubtitleView;
import java.util.Collections;

final class CaptionPicker {
    static final String TITLE="Текст субтитров";
    private static final String[] FACES={"Как в видео","Контур","Тень","С подложкой","Янтарь"};
    private static final int[] SIZES={75,90,100,110,125,140};
    private static final String[] PLACES={"Внизу","Обычно","Повыше","Выше"};
    private static final float[] OFFSETS={.035f,.08f,.135f,.2f};
    private final Context context;
    private int face,size,place;

    CaptionPicker(Context c){
        context=c;
        SharedPreferences prefs=PlayerSettings.store(c);
        face=read(prefs,"captions_face",FACES.length,0);
        size=read(prefs,"captions_size",SIZES.length,2);
        place=read(prefs,"captions_place",OFFSETS.length,1);
    }
    private static int read(SharedPreferences prefs,String key,int length,int initial){
        int value=prefs.getInt(key,initial);
        return value>=0 && value<length?value:initial;
    }
    String summary(){return FACES[face]+"  ·  "+SIZES[size]+"%";}
    void apply(SubtitleView view){
        if(view==null)return;
        view.setApplyEmbeddedStyles(face==0);
        view.setApplyEmbeddedFontSizes(face==0 && SIZES[size]==100);
        if(face==0){
            view.setUserDefaultStyle();
            if(SIZES[size]==100)view.setUserDefaultTextSize();
        }else{
            int ink=face==4 ? 0xffffd784 : Color.WHITE;
            int shadow=face==2?CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW:face==3?
                    CaptionStyleCompat.EDGE_TYPE_NONE:CaptionStyleCompat.EDGE_TYPE_OUTLINE;
            view.setStyle(new CaptionStyleCompat(ink,face==3?0xb0000000:Color.TRANSPARENT,
                    Color.TRANSPARENT,shadow,Color.BLACK,Typeface.create("sans-serif-medium",Typeface.NORMAL)));
        }
        if(face!=0 || SIZES[size]!=100)view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION*SIZES[size]/100f);
        view.setBottomPaddingFraction(OFFSETS[place]);
    }
    Dialog show(Runnable done){
        Adjustments ui=new Adjustments(context,TITLE,R.drawable.ic_captions);
        FrameLayout stage=new FrameLayout(context);
        stage.setBackground(CinemaPanel.surface(context,Color.BLACK,12));stage.setClipToOutline(true);
        ImageView still=new ImageView(context);still.setImageResource(R.drawable.night_lake);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stage.addView(still,new FrameLayout.LayoutParams(-1,-1));
        SubtitleView sample=new SubtitleView(context);
        stage.addView(sample,new FrameLayout.LayoutParams(-1,-1,Gravity.BOTTOM));
        sample.setCues(Collections.singletonList(new Cue.Builder().setText("Смотри, светлячки!").build()));
        ui.body.addView(stage,ui.size(-1,106,0));
        Adjustments.Choice style=ui.row("Стиль",R.drawable.ic_palette,FACES.length,face,0,i->FACES[i]);
        Adjustments.Choice scale=ui.row("Размер",R.drawable.ic_text,SIZES.length,size,2,i->SIZES[i]+"%");
        Adjustments.Choice position=ui.row("Положение",R.drawable.ic_frame,PLACES.length,place,1,i->PLACES[i]);
        return ui.show(()->{
            face=style.selected;size=scale.selected;place=position.selected;
            apply(sample);
            float screen=context.getResources().getDisplayMetrics().heightPixels;
            sample.setFixedTextSize(TypedValue.COMPLEX_UNIT_PX,screen*SubtitleView.DEFAULT_TEXT_SIZE_FRACTION*SIZES[size]/100f);
            sample.setBottomPaddingFraction(OFFSETS[place]*2);
        },()->{
            PlayerSettings.store(context).edit().putInt("captions_face",face)
                    .putInt("captions_size",size).putInt("captions_place",place).apply();
            done.run();
        },done);
    }
}

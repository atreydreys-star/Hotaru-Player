package ru.vlad.valerioncinema;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Tiny static tile shared across the width of the controls. Never reads or filters video. */
final class PanelShade extends Drawable {
    private final Paint paint=new Paint();
    private final int shade;
    private int height;
    PanelShade(int shade){this.shade=shade;}

    @Override protected void onBoundsChange(Rect bounds){
        int h=bounds.height();
        if(h<=0 || h==height)return;
        Bitmap bitmap=Bitmap.createBitmap(ShadeRamp.pixels(shade,h),ShadeRamp.WIDTH,h,Bitmap.Config.ARGB_8888);
        paint.setShader(new BitmapShader(bitmap,Shader.TileMode.REPEAT,Shader.TileMode.CLAMP));
        height=h;
    }
    @Override public void draw(Canvas canvas){
        Rect b=getBounds();
        if(b.isEmpty())return;
        int saved=canvas.save();
        canvas.translate(b.left,b.top);
        canvas.drawRect(0,0,b.width(),b.height(),paint);
        canvas.restoreToCount(saved);
    }
    @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
    @Override public int getAlpha(){return paint.getAlpha();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}

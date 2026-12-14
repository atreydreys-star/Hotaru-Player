package ru.vlad.valerioncinema;

/** A fixed, stratified rounding pattern. Android stores the result as premultiplied ARGB. */
final class ShadeRamp {
    static final int WIDTH=128;

    static double opacity(double t){
        double rest=1-t;
        return (248.0/255.0)*(1-rest*(.18+.82*rest*rest*rest));
    }

    // Round AFTER multiplication. Dithering alpha alone still leaves long dark colour bands.
    private static int channel(int color,double opacity,double threshold,int alpha){
        int premul=(int)((color&255)*opacity+threshold);
        return Math.min(255,(premul*255+alpha/2)/alpha);
    }
    static int[] pixels(int shade,int height){
        int[] pixels=new int[WIDTH*height],levels=new int[WIDTH];
        for(int i=0;i<WIDTH;i++)levels[i]=i;
        int seed=0x6dcbe217;
        for(int y=0;y<height;y++){
            double f=opacity(height==1?1:y/(height-1d));
            // Every row has the same distribution, in a different order. No temporal noise.
            for(int i=WIDTH-1;i>0;i--){
                seed^=seed<<13; seed^=seed>>>17; seed^=seed<<5;
                int j=(seed&0x7fffffff)%(i+1);
                int v=levels[j];levels[j]=levels[i];levels[i]=v;
            }
            for(int x=0;x<WIDTH;x++){
                double d=(levels[x]+.5)/WIDTH;
                int a=(int)(f*255+d);
                if(a==0)continue;
                int r=channel(shade>>>16,f,d,a),g=channel(shade>>>8,f,d,a),b=channel(shade,f,d,a);
                pixels[y*WIDTH+x]=a<<24|r<<16|g<<8|b;
            }
        }
        return pixels;
    }
}

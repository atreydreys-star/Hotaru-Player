package ru.vlad.valerioncinema;

import java.util.Arrays;

public final class PanelShadeCheck {
    static void verify(int color,int height){
        int[] pixels=ShadeRamp.pixels(color,height);
        assert Arrays.equals(pixels,ShadeRamp.pixels(color,height));
        int lastAlpha=0,changes=0,prior=-1,w=ShadeRamp.WIDTH;
        for(int y=0;y<height;y++){
            int alpha=0,sum=0;
            double target=ShadeRamp.opacity(y/(height-1d));
            for(int x=0;x<w;x++){
                int pixel=pixels[y*w+x],a=pixel>>>24;
                assert Math.abs(a-255*target)<1.001;
                alpha+=a;
                for(int shift=0;shift<24;shift+=8){
                    int premul=(((pixel>>>shift)&255)*a+127)/255;
                    assert Math.abs(premul-((color>>>shift)&255)*target)<1.001;
                    sum+=premul;
                }
            }
            assert alpha>=lastAlpha && Math.abs(alpha/(double)w-255*target)<.005;
            if(y==0)assert alpha==0;
            if(y==height-1)assert alpha==w*248;
            if(y>=height-120 && sum!=prior)changes++;
            lastAlpha=alpha;prior=sum;
        }
        assert changes>40:changes;
    }
    public static void main(String[] args){
        for(int h:new int[]{240,420,540,1080}){
            verify(0xff060810,h);verify(0xff0e0711,h);
        }
        System.out.println("Quick panel: stable dither, smooth opacity and one-step RGB bounds passed");
    }
}

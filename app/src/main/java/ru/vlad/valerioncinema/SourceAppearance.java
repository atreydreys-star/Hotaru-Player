package ru.vlad.valerioncinema;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;

/** Visual identity of the catalogue that opened this playback session. */
final class SourceAppearance {
    private static final int VOKINO_PURPLE = 0xff6757ce;

    static String caller(Activity activity) {
        Uri referrer = activity.getReferrer();
        // A direct Android result recipient is more reliable than a referrer supplied in an intent.
        String source = activity.getCallingPackage();
        if(source==null || source.equals(activity.getPackageName()))
            source=referrer!=null && "android-app".equals(referrer.getScheme()) ? referrer.getHost() : null;
        if (source == null || source.equals(activity.getPackageName())
                || source.equals("android") || source.equals("com.android.shell")) return null;
        return source;
    }

    static boolean voKino(String source){
        return "ru.vokino.web".equals(source) || "ru.vokino.web.beta".equals(source);
    }
    static String label(Activity activity,String source,PlayerTheme theme,Uri uri){
        if(voKino(source))return source.endsWith(".beta")?"VoKino Beta":"VoKino";
        if(theme!=null)return theme.colors;
        if(source!=null){
            PackageManager pm=activity.getPackageManager();
            try{return pm.getApplicationInfo(source,0).loadLabel(pm).toString();}
            catch(PackageManager.NameNotFoundException | RuntimeException ignored){return "Внешнее приложение";}
        }
        return uri!=null && ("content".equals(uri.getScheme()) || "file".equals(uri.getScheme()))?"Файл":"Hotaru";
    }
    static PlayerTheme resolve(Activity activity, String source) {
        if (source == null) return null;
        PackageManager packages = activity.getPackageManager();
        try {
            ApplicationInfo info = packages.getApplicationInfo(source, 0);
            String label = info.loadLabel(packages).toString();
            int color;
            if (voKino(source)) {
                // Shared by the catalogue's genre chips, selection outline and public brand artwork.
                color = VOKINO_PURPLE;
            } else {
                if (info.icon == 0) return null;
                color = iconAccent(info.loadIcon(packages));
            }
            return PlayerTheme.automatic(label, color, color);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // Missing resources or a caller that Android hides must not interrupt a film.
            return null;
        }
    }

    private static int iconAccent(Drawable icon) {
        final int size = 48, bins = 24;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[size * size];
        try {
            icon.setBounds(0, 0, size, size);
            icon.draw(new Canvas(bitmap));
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size);
        } finally {
            bitmap.recycle();
        }
        float[] weights = new float[bins], red = new float[bins], green = new float[bins], blue = new float[bins];
        float[] hsv = new float[3];
        int dominant = 0;
        for (int pixel : pixels) {
            if (Color.alpha(pixel) < 192) continue;
            Color.colorToHSV(pixel, hsv);
            if (hsv[1] < .22f || hsv[2] < .22f) continue;
            int bin = Math.round(hsv[0] * bins / 360f) % bins;
            float weight = hsv[1] * hsv[2];
            weights[bin] += weight;
            red[bin] += Color.red(pixel) * weight;
            green[bin] += Color.green(pixel) * weight;
            blue[bin] += Color.blue(pixel) * weight;
            if (weights[bin] > weights[dominant]) dominant = bin;
        }
        float weight = weights[dominant];
        if (weight < 1f) return 0xffcbd1db;
        int color = Color.rgb(Math.round(red[dominant] / weight),
                Math.round(green[dominant] / weight), Math.round(blue[dominant] / weight));
        // A very dark icon still needs a visible outline on the TV's dark playback panel.
        while (Color.luminance(color) < .14f) color = PlayerTheme.mix(color, Color.WHITE, .08f);
        return color;
    }
}

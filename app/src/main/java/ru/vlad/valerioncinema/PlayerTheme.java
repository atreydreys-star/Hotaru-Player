package ru.vlad.valerioncinema;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Color;

/** Paired accents keep the same roles across the player, menus and preview. */
final class PlayerTheme {
    private static final String AUTO = "AUTO";
    private static final PlayerTheme MINT = new PlayerTheme("MINT", "Мята", "Прохладный мятный", 0xff85e3c9, 0xff85e3c9);
    private static final PlayerTheme FIREFLY = new PlayerTheme("FIREFLY", "Светлячок", "Мята и янтарь", 0xff8ae3c7, 0xffffc569);
    private static final PlayerTheme[] PRESETS = {
        MINT,
        new PlayerTheme("AMBER", "Янтарь", "Тёплый золотистый", 0xffffc46d, 0xffffc46d),
        new PlayerTheme("LILAC", "Сирень", "Светлый лиловый", 0xffc8b1ff, 0xffc8b1ff),
        new PlayerTheme("GRAPHITE", "Графит", "Серебристый на графитовом", 0xffcbd1db, 0xffcbd1db),
        FIREFLY,
        new PlayerTheme("AURORA", "Северное сияние", "Бирюза и лаванда", 0xff77dce3, 0xffb7a9ff),
        new PlayerTheme("SUNSET", "Закат", "Абрикос и коралл", 0xffffc184, 0xffff99a5),
        new PlayerTheme("SAKURA", "Сакура", "Роза и шалфей", 0xffffb3ce, 0xffb1daaf)
    };

    private final String id;
    final String title, colors;
    final int primary, secondary, panel, row, selectedRow, edge, muted;
    final int accentText, onAccent, pressed, onPressed;

    private PlayerTheme(String id, String title, String colors, int primary, int secondary) {
        this.id = id;
        this.title = title;
        this.colors = colors;
        this.primary = primary;
        this.secondary = secondary;
        panel = mix(0xff101319, primary, .075f);
        row = mix(panel, secondary, .085f);
        selectedRow = mix(panel, primary, .19f);
        edge = mix(panel, primary, .29f);
        muted = mix(0xffbbc2c9, secondary, .12f);
        onAccent = foreground(primary, secondary);
        pressed = mix(secondary, CinemaPanel.WHITE, .22f);
        onPressed = foreground(pressed, pressed);
        int text = primary;
        while (contrast(text, row) < 4.5) text = mix(text, Color.WHITE, .08f);
        accentText = text;
    }

    private static double contrast(int a, int b) {
        double x = Color.luminance(a) + .05, y = Color.luminance(b) + .05;
        return Math.max(x, y) / Math.min(x, y);
    }
    private static int foreground(int first, int last) {
        double dark = Math.min(contrast(CinemaPanel.INK, first), contrast(CinemaPanel.INK, last));
        if (dark >= 4.5) return CinemaPanel.INK;
        if (Math.min(contrast(Color.WHITE, first), contrast(Color.WHITE, last)) >= 4.5) return Color.WHITE;
        return Color.BLACK;
    }

    boolean paired() { return primary != secondary; }
    static int mix(int from, int to, float amount) {
        float keep = 1f - amount;
        return Color.rgb(Math.round(Color.red(from)*keep + Color.red(to)*amount),
                Math.round(Color.green(from)*keep + Color.green(to)*amount),
                Math.round(Color.blue(from)*keep + Color.blue(to)*amount));
    }
    static int withAlpha(int color, int alpha) { return (color & 0x00ffffff) | (alpha << 24); }

    static PlayerTheme[] presets() { return PRESETS.clone(); }
    static PlayerTheme automatic(String source, int primary, int secondary) {
        return new PlayerTheme(AUTO, "Как в приложении", source, primary, secondary);
    }
    boolean isAutomatic() { return AUTO.equals(id); }
    String summary() { return isAutomatic() ? title + " · " + colors : title; }
    static PlayerTheme source(Context context) {
        if (context instanceof CinemaActivity) {
            PlayerTheme source = ((CinemaActivity)context).sourceTheme();
            if (source != null) return source;
        }
        SharedPreferences settings = PlayerSettings.store(context);
        String stored = settings.getString("theme", MINT.id);
        PlayerTheme fallback = preset(AUTO.equals(stored) ? settings.getString("manual_theme", MINT.id) : stored);
        return automatic("Без источника · " + fallback.title, fallback.primary, fallback.secondary);
    }
    static PlayerTheme current(Context context) {
        String stored = PlayerSettings.store(context).getString("theme", MINT.id);
        return AUTO.equals(stored) ? source(context) : preset(stored);
    }
    private static PlayerTheme preset(String stored) {
        for (PlayerTheme theme : PRESETS) if (theme.id.equals(stored)) return theme;
        return MINT;
    }

    void save(Context context) {
        SharedPreferences settings = PlayerSettings.store(context);
        String previous = settings.getString("theme", MINT.id);
        SharedPreferences.Editor edit = settings.edit().putString("theme", id);
        if (!isAutomatic()) edit.putString("manual_theme", id);
        else if (!AUTO.equals(previous)) edit.putString("manual_theme", preset(previous).id);
        edit.apply();
    }

    GradientDrawable accent(Context context, int radius) {
        if (!paired()) return CinemaPanel.surface(context, primary, radius);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{primary, secondary});
        gradient.setCornerRadius(CinemaPanel.dp(context, radius));
        return gradient;
    }

    GradientDrawable homeBackground() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                mix(panel, primary, .13f), panel, mix(0xff090b10, secondary, .04f)});
    }
}

package ru.vlad.valerioncinema;

import android.content.Context;
import android.content.SharedPreferences;

enum PlayerSettings {
    AUDIO("Вывод звука", "audio_mode", R.drawable.ic_audio_track, 0,
            new int[]{0,1,2}, new String[]{"Авто", "Прямая передача", "Совместимый"}),
    SEEK("Шаг перемотки", "seek_ms", R.drawable.ic_step, 10000,
            new int[]{5000, 10000, 15000, 30000}, new String[]{"5 с", "10 с", "15 с", "30 с"}),
    HIDE("Скрывать панель", "panel_timeout_ms", R.drawable.ic_clock, 5500,
            new int[]{3000, 5500, 8000, 0}, new String[]{"Через 3 с", "Через 5,5 с", "Через 8 с", "Только вручную"}),
    MOTION("Анимации", "motion", R.drawable.ic_motion, 1,
            new int[]{1,0}, new String[]{"Плавные", "Выключены"});

    final String title, key;
    final int icon, initial;
    final int[] values;
    final String[] labels;

    PlayerSettings(String title, String key, int icon, int initial, int[] values, String[] labels) {
        this.title = title;
        this.key = key;
        this.icon = icon;
        this.initial = initial;
        this.values = values;
        this.labels = labels;
    }

    static SharedPreferences store(Context context) {
        return context.getSharedPreferences("player_settings", Context.MODE_PRIVATE);
    }

    static CacheBudget budget(Context context) {
        SharedPreferences prefs = store(context);
        return new CacheBudget(prefs.getInt("cache_mib", CacheBudget.DEFAULT.sizeMiB),
                prefs.getInt("cache_back_s", CacheBudget.DEFAULT.seconds));
    }
    static void saveBudget(Context context, CacheBudget b) {
        store(context).edit().putInt("cache_mib", b.sizeMiB).putInt("cache_back_s", b.seconds).apply();
    }

    int selected(Context context) {
        int value = store(context).getInt(key, initial), fallback = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) return i;
            if (values[i] == initial) fallback = i;
        }
        return fallback;
    }

    int value(Context context) { return values[selected(context)]; }
    String label(Context context) { return labels[selected(context)]; }
    void save(Context context, int index) { store(context).edit().putInt(key, values[index]).apply(); }
}

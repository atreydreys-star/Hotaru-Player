package ru.vlad.valerioncinema;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Short transitions never delay a click, hide request or D-pad event. */
final class Motion {
    static final DecelerateInterpolator EASE = new DecelerateInterpolator(1.6f);

    static boolean enabled(Context c) {
        return ValueAnimator.areAnimatorsEnabled() && PlayerSettings.MOTION.value(c) == 1;
    }
    static void enter(View v, int dx, int dy, int ms) {
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        if (!enabled(v.getContext())) { reset(v); return; }
        v.setTranslationX(CinemaPanel.dp(v.getContext(),dx));
        v.setTranslationY(CinemaPanel.dp(v.getContext(),dy));
        v.setAlpha(0f);
        v.animate().translationX(0).translationY(0).alpha(1f).setInterpolator(EASE)
                .setDuration(ms).withEndAction(null).start();
    }
    static void exit(View v) {
        v.animate().cancel();
        if (!enabled(v.getContext())) { v.setVisibility(View.GONE); reset(v); return; }
        v.animate().alpha(0f).translationY(CinemaPanel.dp(v.getContext(),9)).setInterpolator(EASE)
                .setDuration(125).withEndAction(()->{v.setVisibility(View.GONE);reset(v);}).start();
    }
    private static void reset(View v) {
        v.setAlpha(1f);v.setTranslationX(0f);v.setTranslationY(0f);
    }
    static void focus(View v,boolean focused) {
        float scale=focused && enabled(v.getContext()) ? 1.045f : 1;
        v.animate().cancel();
        if(!v.isLaidOut() || !enabled(v.getContext())) {v.setScaleX(scale);v.setScaleY(scale);return;}
        v.animate().scaleX(scale).scaleY(scale).setInterpolator(EASE).setDuration(145).start();
    }
    static void nudge(View v,boolean active) {
        float target=active && enabled(v.getContext()) ? CinemaPanel.dp(v.getContext(),3) : 0;
        if(!v.isLaidOut()) { v.setTranslationX(target); return; }
        v.animate().cancel();
        if(!enabled(v.getContext())) v.setTranslationX(0);
        else v.animate().translationX(target).setDuration(135).setInterpolator(EASE).start();
    }
}

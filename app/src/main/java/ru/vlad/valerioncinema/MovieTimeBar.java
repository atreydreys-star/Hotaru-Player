package ru.vlad.valerioncinema;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import androidx.media3.ui.DefaultTimeBar;

/** Draw downloaded data inside the seek track, under the playhead. */
public final class MovieTimeBar extends DefaultTimeBar {
    private final Paint paint = new Paint();
    private final int thumbInset, trackHeight;
    private long[] downloaded = MovieTimeIndex.EMPTY;
    private long movieDuration, playPosition, readyUntil;
    private int trackColor, cacheColor, readyColor;

    public MovieTimeBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        thumbInset = (getResources().getDimensionPixelSize(R.dimen.movie_seek_thumb_size) + 1) / 2;
        trackHeight = getResources().getDimensionPixelSize(R.dimen.movie_seek_track_height);
        setUnplayedColor(Color.TRANSPARENT);
        setBufferedColor(Color.TRANSPARENT);
    }

    void colors(PlayerTheme theme) {
        trackColor = theme.row;
        cacheColor = theme.muted;
        readyColor = CinemaPanel.WHITE;
        setPlayedColor(theme.primary);
        invalidate();
    }

    void showDownloaded(long durationMs, long positionMs, long bufferedMs, long[] times) {
        movieDuration = durationMs;
        playPosition = positionMs;
        readyUntil = bufferedMs;
        downloaded = times;
        setDuration(durationMs);
        setBufferedPosition(bufferedMs);
        invalidate();
    }

    @Override public void onDraw(Canvas canvas) {
        int left = getPaddingLeft() + thumbInset, right = getWidth() - getPaddingRight() - thumbInset;
        int top = (getHeight() - trackHeight) / 2;
        paint.setColor(trackColor);
        canvas.drawRect(left, top, right, top + trackHeight, paint);
        if (movieDuration > 0 && right > left) {
            double scale = (right - left) / (double) movieDuration;
            paint.setColor(cacheColor);
            for (int i = 0; i < downloaded.length; i += 2) {
                drawAhead(canvas, left, right, top, scale, Math.max(playPosition, downloaded[i]), downloaded[i + 1]);
            }
            paint.setColor(readyColor);
            drawAhead(canvas, left, right, top, scale, playPosition, readyUntil);
        }
        super.onDraw(canvas);
    }

    private void drawAhead(Canvas canvas, int left, int right, int top, double scale, long start, long finish) {
        long end = Math.min(movieDuration, finish);
        if (end <= start) return;
        float from = left + (float) (start * scale);
        float to = left + (float) (end * scale);
        canvas.drawRect(from, top, Math.min(right, Math.max(from + 1f, to)), top + trackHeight, paint);
    }
}

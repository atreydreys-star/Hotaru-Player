package ru.vlad.valerioncinema;

import android.os.Handler;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.decoder.CryptoConfig;
import androidx.media3.decoder.DecoderException;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DecoderAudioRenderer;

/** Handles only selected clear audio. DD, DD+ and JOC stay on Media3's native path. */
final class MovieAudioRenderer extends DecoderAudioRenderer<MovieAudioDecoder> {
    static final String NAME = "HotaruMovieAudio";
    private final boolean allowAc4;
    MovieAudioRenderer(Handler events, AudioRendererEventListener listener, AudioSink sink, boolean allowAc4) {
        super(events, listener, sink);
        this.allowAc4 = allowAc4;
    }
    @Override public String getName() { return NAME; }
    @Override protected int supportsFormatInternal(Format f) {
        if (!MimeTypes.isAudio(f.sampleMimeType)) return C.FORMAT_UNSUPPORTED_TYPE;
        if (!allowAc4 && MimeTypes.AUDIO_AC4.equals(f.sampleMimeType)) return C.FORMAT_UNSUPPORTED_SUBTYPE;
        if (!AudioModes.useDecoder(f, true)) return C.FORMAT_UNSUPPORTED_SUBTYPE;
        return C.FORMAT_HANDLED;
    }
    @Override protected MovieAudioDecoder createDecoder(Format f, CryptoConfig crypto) throws DecoderException {
        return new MovieAudioDecoder(f);
    }
    @Override protected Format getOutputFormat(MovieAudioDecoder decoder) { return decoder.outputFormat(); }
}

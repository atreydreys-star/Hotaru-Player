package ru.vlad.valerioncinema;

import android.util.Log;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.decoder.DecoderException;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoder;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import java.nio.ByteBuffer;

/** Software decode for TV outputs that accept an encoded track but lose it on HDMI. */
final class MovieAudioDecoder extends SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, DecoderException> {
    static { System.loadLibrary("valerionsurround"); }
    private static native long create(int codec, byte[] init);
    private static native int read(long handle, ByteBuffer input, int offset, int size, ByteBuffer output, boolean reset);
    private static native int channels(long handle);
    private static native void destroy(long handle);
    private long handle;
    private final int bufferSize;
    private final String name;
    private volatile Format decodedFormat;

    MovieAudioDecoder(Format source) throws DecoderException {
        super(new DecoderInputBuffer[12], new SimpleDecoderOutputBuffer[8]);
        name = "Hotaru " + AudioModes.codec(source.sampleMimeType);
        boolean flac = MimeTypes.AUDIO_FLAC.equals(source.sampleMimeType);
        int codec = MimeTypes.AUDIO_TRUEHD.equals(source.sampleMimeType) ? 1 : flac ? 3 :
                MimeTypes.AUDIO_AC4.equals(source.sampleMimeType) ? 4 : 2;
        byte[] extra = flac && !source.initializationData.isEmpty() ? source.initializationData.get(0) : null;
        bufferSize = flac ? 1052672 : 131072;
        handle = create(codec, extra);
        if (handle == 0) {
            release();
            throw new DecoderException(name + " initialization failed");
        }
        setInitialInputBufferSize(16384);
    }

    @Override public String getName() { return name; }
    @Override protected DecoderInputBuffer createInputBuffer() {
        return new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT, 64);
    }
    @Override protected SimpleDecoderOutputBuffer createOutputBuffer() {
        return new SimpleDecoderOutputBuffer(this::releaseOutputBuffer);
    }
    @Override protected DecoderException createUnexpectedDecodeException(Throwable failure) {
        return new DecoderException(name, failure);
    }

    @Override protected DecoderException decode(DecoderInputBuffer input, SimpleDecoderOutputBuffer output, boolean reset) {
        ByteBuffer data = input.data;
        if (data == null || !data.hasRemaining()) {
            output.shouldBeSkipped = true;
            return null;
        }
        ByteBuffer pcm = output.init(input.timeUs, bufferSize);
        int count = read(handle, data, data.position(), data.remaining(), pcm, reset);
        if (count < 0 || count > pcm.capacity()) {
            Log.e("ValerionAudio", name + " decoder error " + count);
            return new DecoderException(name + " error " + count);
        }
        pcm.position(0);
        pcm.limit(count);
        if (count == 0) {
            output.shouldBeSkipped = true;
        } else if (decodedFormat == null) {
            int n = channels(handle);
            if (n != 8 && n != 6 && n != 2 && n != 1) return new DecoderException(name + " layout " + n);
            decodedFormat = new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
                    .setChannelCount(n).setSampleRate(48000).setPcmEncoding(C.ENCODING_PCM_16BIT).build();
            Log.i("ValerionAudio", name + " decoded " + n + "ch at 48000 Hz");
        }
        return null;
    }
    Format outputFormat() { return decodedFormat; }
    @Override public void release() {
        super.release();
        if (handle != 0) { destroy(handle); handle = 0; }
    }
}

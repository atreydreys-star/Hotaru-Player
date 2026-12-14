package ru.vlad.valerioncinema;

import android.media.AudioTrack;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Keeps Media3's clock and hardware passthrough. Only multichannel PCM is encoded. */
final class SurroundSink extends ForwardingAudioSink {
    interface Report { void onAudio(String format); }
    static { System.loadLibrary("valerionsurround"); }
    private static native long open(int channels, int rate);
    private static native int encode(long handle, ByteBuffer pcm, int channels, ByteBuffer output);
    private static native void close(long handle);
    private static final int SAMPLES = 1536;
    private final AudioSink hardware;
    private final Report report;
    private final SurroundClock clock = "hengshan".equalsIgnoreCase(Build.DEVICE)
            ? new SurroundClock() : null;
    private final ByteBuffer pcm = ByteBuffer.allocateDirect(SAMPLES * 8 * 2).order(ByteOrder.nativeOrder());
    private final ByteBuffer packet = ByteBuffer.allocateDirect(8192).order(ByteOrder.nativeOrder());
    private long encoder, blockTimeUs, packetTimeUs;
    private int channels, rate;
    private ByteBuffer currentInput;
    private int inputStart;
    private boolean pending;
    private ChannelOrder order;
    private Format sinkFormat;

    SurroundSink(AudioSink sink, Report report) {
        super(sink);
        this.hardware = sink;
        this.report = report;
    }

    @Override public void configure(AudioSinkConfig config) throws ConfigurationException {
        discard();
        Format in = config.format;
        channels = 0;
        sinkFormat = in;
        boolean unchanged = identityMapping(config, in.channelCount);
        order = unchanged ? null : ChannelOrder.permutation(config.outputChannelMapping.toArray(), in.channelCount);
        boolean multichannel = MimeTypes.AUDIO_RAW.equals(in.sampleMimeType)
                && (in.channelCount == 6 || in.channelCount == 8)
                && in.pcmEncoding == C.ENCODING_PCM_16BIT
                && (in.sampleRate == 32000 || in.sampleRate == 44100 || in.sampleRate == 48000)
                && (unchanged || order != null);
        if (multichannel) {
            Format dolby = new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3)
                    .setChannelCount(in.channelCount).setSampleRate(in.sampleRate)
                    .setAverageBitrate(in.channelCount == 8 ? 896000 : 512000).build();
            if (hardware.supportsFormat(dolby)) {
                rate = in.sampleRate;
                channels = in.channelCount;
                sinkFormat = dolby;
                pcm.limit(SAMPLES * channels * 2);
                AudioSinkConfig converted = new AudioSinkConfig.Builder(dolby)
                        .setTimeline(config.timeline).setMediaPeriodId(config.mediaPeriodId).build();
                super.configure(converted);
                String desc = AudioModes.output(dolby);
                report.onAudio(desc);
                Log.i("ValerionAudio", "PCM " + channels + "ch " + rate + " Hz -> " + desc
                        + (order == null ? "" : " map " + config.outputChannelMapping));
                return;
            }
        }
        super.configure(config);
        report.onAudio(AudioModes.output(in));
        Log.i("ValerionAudio", "Native sink " + in.sampleMimeType + " " + in.channelCount
                + "ch " + in.sampleRate + " Hz, PCM encoding " + in.pcmEncoding);
    }

    private static boolean identityMapping(AudioSinkConfig config, int count) {
        if (config.outputChannelMapping == null || config.outputChannelMapping.length() == 0) return true;
        if (config.outputChannelMapping.length() != count) return false;
        for (int i = 0; i < count; i++) if (config.outputChannelMapping.get(i) != i) return false;
        return true;
    }

    @Override public boolean handleBuffer(ByteBuffer input, long timeUs, int units)
            throws InitializationException, WriteException {
        if (channels == 0) return super.handleBuffer(input, timeUs, units);
        if (currentInput != input) { currentInput = input; inputStart = input.position(); }
        while (true) {
            if (!drain()) return false;
            if (!input.hasRemaining()) { currentInput = null; return true; }
            if (pcm.position() == 0) {
                blockTimeUs = timeUs + (input.position() - inputStart) / (2L * channels) * 1_000_000L / rate;
            }
            int oldLimit = input.limit();
            input.limit(input.position() + Math.min(input.remaining(), pcm.remaining()));
            pcm.put(input);
            input.limit(oldLimit);
            if (!pcm.hasRemaining()) makePacket();
        }
    }

    private void makePacket() throws WriteException {
        if (order != null) order.reorder(pcm);
        if (encoder == 0) encoder = open(channels, rate);
        int size = encoder == 0 ? -1 : encode(encoder, pcm, channels, packet);
        if (size <= 0 || size > packet.capacity())
            throw new WriteException(AudioTrack.ERROR_BAD_VALUE, sinkFormat, false);
        pcm.clear();
        pcm.limit(SAMPLES * channels * 2);
        packet.clear();
        packet.limit(size);
        packetTimeUs = blockTimeUs;
        pending = true;
    }

    private boolean drain() throws InitializationException, WriteException {
        if (pending) {
            pending = !super.handleBuffer(packet, packetTimeUs, 1);
            if (!pending && clock != null) {
                clock.wrote(packetTimeUs, packetTimeUs + SAMPLES * 1_000_000L / rate, nowUs());
            }
        }
        return !pending;
    }

    private static long nowUs() { return SystemClock.elapsedRealtimeNanos() / 1000; }

    @Override public long getCurrentPositionUs(boolean sourceEnded) {
        long raw = super.getCurrentPositionUs(sourceEnded);
        if (channels == 0 || clock == null || !clock.hasWrittenAudio()) return raw;
        return clock.position(raw, nowUs());
    }

    @Override public boolean hasPendingData() {
        // The HDMI driver can report an empty queue while refusing the next encoded packet.
        return super.hasPendingData() || (channels != 0 && clock != null && pending && clock.hasWrittenAudio());
    }

    @Override public void play() {
        super.play();
        if (clock != null) clock.playing(true, nowUs());
    }

    @Override public void pause() {
        if (clock != null) clock.playing(false, nowUs());
        super.pause();
    }

    @Override public void setPlaybackParameters(PlaybackParameters parameters) {
        super.setPlaybackParameters(parameters);
        if (clock != null) clock.speed(super.getPlaybackParameters().speed, nowUs());
    }

    @Override public void playToEndOfStream() throws WriteException {
        if (channels != 0) {
            try {
                if (!drain()) return;
                if (pcm.position() > 0) {
                    while (pcm.hasRemaining()) pcm.put((byte)0);
                    makePacket();
                    if (!drain()) return;
                }
            } catch (InitializationException e) {
                WriteException failure = new WriteException(AudioTrack.ERROR_INVALID_OPERATION, sinkFormat, false);
                failure.initCause(e);
                throw failure;
            }
        }
        super.playToEndOfStream();
    }

    private void discard() {
        if (clock != null) clock.reset();
        if (encoder != 0) { close(encoder); encoder = 0; }
        pcm.clear();
        if (channels != 0) pcm.limit(SAMPLES * channels * 2);
        pending = false;
        currentInput = null;
    }
    @Override public boolean isEnded() { return !pending && pcm.position() == 0 && super.isEnded(); }
    @Override public void handleDiscontinuity() { discard(); super.handleDiscontinuity(); }
    @Override public void flush() { discard(); super.flush(); }
    @Override public void reset() { discard(); channels = 0; super.reset(); }
    @Override public void release() { discard(); channels = 0; super.release(); }
}

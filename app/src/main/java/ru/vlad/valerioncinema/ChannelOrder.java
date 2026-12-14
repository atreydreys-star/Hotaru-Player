package ru.vlad.valerioncinema;

import java.nio.ByteBuffer;

/** Map decoded interleaved PCM to Media3 output order, e.g. Opus in Vorbis order. */
final class ChannelOrder {
    private final int[] from;
    private final short[] frame;
    private ChannelOrder(int[] order) {
        from = order.clone();
        frame = new short[from.length];
    }
    static ChannelOrder permutation(int[] order, int channels) {
        if (order == null || order.length != channels || (channels != 6 && channels != 8)) return null;
        int taken = 0;
        for (int index : order) {
            if (index < 0 || index >= channels || (taken & (1 << index)) != 0) return null;
            taken |= 1 << index;
        }
        return new ChannelOrder(order);
    }
    void reorder(ByteBuffer pcm) {
        int stride = frame.length * 2;
        for (int base = 0; base + stride <= pcm.position(); base += stride) {
            for (int i = 0; i < from.length; i++) frame[i] = pcm.getShort(base + from[i] * 2);
            for (int i = 0; i < from.length; i++) pcm.putShort(base + i * 2, frame[i]);
        }
    }
}

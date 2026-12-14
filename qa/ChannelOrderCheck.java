package ru.vlad.valerioncinema;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public final class ChannelOrderCheck {
    private static void check(int[] map) {
        int n = map.length;
        ByteBuffer pcm = ByteBuffer.allocateDirect(1536 * n * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 1536 * n; ++i) pcm.putShort((short)(-30000 + i));
        ChannelOrder order = ChannelOrder.permutation(map,n);
        assert order != null;
        order.reorder(pcm);
        assert pcm.position() == pcm.capacity();
        pcm.flip();
        for (int i = 0; i < 1536; ++i)
            for (int ch : map) assert pcm.getShort() == -30000 + i * n + ch : Arrays.toString(map);
    }
    public static void main(String[] args) {
        check(new int[]{0,2,1,5,3,4});
        check(new int[]{0,2,1,7,5,6,3,4});
        assert ChannelOrder.permutation(new int[]{0,1,1,3,4,5},6) == null;
        assert ChannelOrder.permutation(new int[]{1,0},6) == null;
        assert ChannelOrder.permutation(new int[]{0,1,2,3,4,6},6) == null;
        System.out.println("PCM channel order OK");
    }
}

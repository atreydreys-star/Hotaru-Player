/* Feed the same groups of 16 access units as Media3. Test raw TrueHD only. */
#include "decode.h"
#include "surround.h"
#include <stdio.h>
#include <string.h>

int main(int argc, char **argv) {
    if (argc != 4) return 2;
    FILE *src = fopen(argv[1], "rb"), *pcm = fopen(argv[2], "wb"), *ec3 = fopen(argv[3], "wb");
    MovieDecoder *m = movie_open(MOVIE_TRUEHD, NULL, 0);
    if (!src || !pcm || !ec3 || !m) return 3;
    Surround *e = NULL;
    int groups = 0, ch = 0, filled = 0;
    static uint8_t encoded[8192], data[16 * 8192], samples[131072];
    static int16_t block[1536 * 8];
    for (;;) {
        int bytes = 0;
        for (int i = 0; i < 16; i++) {
            uint8_t *p = data + bytes;
            size_t n = fread(p, 1, 2, src);
            if (!n) break;
            if (n != 2) return 4;
            int unit = ((p[0] & 15) * 256 + p[1]) * 2;
            if (unit < 8 || fread(p + 2, 1, unit - 2, src) != (size_t)unit - 2) return 5;
            bytes += unit;
        }
        if (!bytes) break;
        int size = movie_decode(m, data, bytes, samples, sizeof(samples));
        if (size < 0) { fprintf(stderr, "decode %d at %d\n", size, groups); return 6; }
        if (!size) continue;
        if (!e) {
            ch = movie_channels(m);
            if (ch != 6 && ch != 8) return 7;
            e = surround_open(ch, 48000);
            if (!e) return 8;
        }
        if (ch != movie_channels(m) || fwrite(samples, 1, size, pcm) != (size_t)size) return 9;
        int pos = 0;
        while (pos < size) {
            int take = 1536 * ch * 2 - filled;
            if (take > size - pos) take = size - pos;
            memcpy((uint8_t *)block + filled, samples + pos, take);
            pos += take;
            filled += take;
            if (filled == 1536 * ch * 2) {
                int n = surround_encode(e, block, encoded, sizeof(encoded));
                if (n < 1 || fwrite(encoded, 1, n, ec3) != (size_t)n) return 10;
                filled = 0;
            }
        }
        groups++;
    }
    if (!groups || ferror(src) || fflush(pcm) || fflush(ec3)) return 11;
    movie_close(m);
    surround_close(e);
    fclose(src);
    fclose(pcm);
    fclose(ec3);
    printf("%d groups, %d channels\n", groups, ch);
    return 0;
}

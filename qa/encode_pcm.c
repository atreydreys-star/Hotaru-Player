#include <stdio.h>
#include <stdint.h>
#include <string.h>
#include "surround.h"

int main(int argc, char **argv) {
    if (argc != 3) return 2;
    FILE *input = fopen(argv[1], "rb"), *out = fopen(argv[2], "wb");
    Surround *state = surround_open(8, 48000);
    if (!input || !out || !state) return 3;
    int16_t samples[1536 * 8];
    uint8_t data[8192];
    int frames = 0;
    for (;;) {
        memset(samples, 0, sizeof(samples));
        size_t n = fread(samples, 1, sizeof(samples), input);
        if (!n) break;
        int bytes = surround_encode(state, samples, data, sizeof(data));
        if (bytes < 1 || fwrite(data, 1, bytes, out) != (size_t)bytes) return 4;
        frames++;
    }
    int failed = ferror(input) || fflush(out);
    fclose(input);
    fclose(out);
    surround_close(state);
    printf("%d 7.1 access units\n", frames);
    return failed ? 5 : 0;
}

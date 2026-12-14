#include "decode.h"
#include <stdio.h>
#include <stdint.h>

int main(int argc, char **argv) {
    if (argc != 3) return 1;
    MovieDecoder *state = movie_open(MOVIE_AC4, NULL, 0);
    FILE *in = fopen(argv[1], "rb"), *out = fopen(argv[2], "wb");
    if (!in || !out || !state) return 2;
    static uint8_t data[131072], pcm[131072];
    uint32_t size = 0;
    int frames = 0;
    while (fread(&size,sizeof(size),1,in)) {
        if (size < 4 || size > sizeof(data) || fread(data,1,size,in) != size) return 3;
        int count = movie_decode(state, data, size, pcm, sizeof(pcm));
        if (count < 0) { fprintf(stderr,"decode error %d at %d\n", count, frames); return 4; }
        if (fwrite(pcm,1,count,out) != (size_t)count) return 5;
        frames++;
    }
    printf("%d packets %d channels\n",frames,movie_channels(state));
    movie_close(state);
    fclose(in); fclose(out);
    return 0;
}

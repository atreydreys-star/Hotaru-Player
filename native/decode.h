#ifndef HOTARU_DECODE_H
#define HOTARU_DECODE_H

#include <stdint.h>
typedef struct MovieDecoder MovieDecoder;
enum { MOVIE_TRUEHD = 1, MOVIE_DTS = 2, MOVIE_FLAC = 3, MOVIE_AC4 = 4 };
MovieDecoder *movie_open(int codec, const uint8_t *extra, int extra_size);
void movie_close(MovieDecoder *m);
void movie_flush(MovieDecoder *m);
int movie_decode(MovieDecoder *m, const uint8_t *src, int length, uint8_t *dst, int capacity);
int movie_channels(const MovieDecoder *m);

#endif

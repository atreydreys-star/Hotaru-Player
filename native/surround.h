#ifndef VALERION_SURROUND_H
#define VALERION_SURROUND_H
#include <stdint.h>
typedef struct Surround Surround;
Surround *surround_open(int channels, int sample_rate);
/* Interleaved signed 16-bit PCM, exactly 1536 frames. Returns bytes written. */
int surround_encode(Surround *state, const int16_t *input, uint8_t *out, int capacity);
void surround_close(Surround *state);
#endif

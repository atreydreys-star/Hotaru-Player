#include "surround.h"
#include <stdlib.h>
#include <string.h>
#include <libavcodec/avcodec.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>

typedef struct {
    AVCodecContext *ctx;
    AVFrame *frame;
    AVPacket *packet;
} Stream;

struct Surround {
    Stream core;
    Stream extension;
    int channels;
    int64_t position;
};

static int stream_open(Stream *s, int rate, int dependent) {
    const AVCodec *codec = avcodec_find_encoder_by_name("eac3");
    if (!codec) return -1;
    s->ctx = avcodec_alloc_context3(codec);
    s->frame = av_frame_alloc();
    s->packet = av_packet_alloc();
    if (!s->ctx || !s->frame || !s->packet) return -1;
    s->ctx->sample_rate = rate;
    s->ctx->time_base = (AVRational){1, rate};
    s->ctx->sample_fmt = AV_SAMPLE_FMT_FLTP;
    s->ctx->bit_rate = dependent ? 384000 : 512000;
    av_channel_layout_from_mask(&s->ctx->ch_layout,
                                dependent ? AV_CH_LAYOUT_QUAD : AV_CH_LAYOUT_5POINT1);
    if (dependent && av_opt_set_int(s->ctx->priv_data, "dependent_surround", 1, 0) < 0)
        return -1;
    if (avcodec_open2(s->ctx, codec, NULL) < 0 || s->ctx->frame_size != 1536)
        return -1;
    s->frame->format = s->ctx->sample_fmt;
    s->frame->sample_rate = rate;
    s->frame->nb_samples = s->ctx->frame_size;
    if (av_channel_layout_copy(&s->frame->ch_layout, &s->ctx->ch_layout) < 0) return -1;
    return av_frame_get_buffer(s->frame, 0);
}

static void stream_close(Stream *s) {
    av_packet_free(&s->packet);
    av_frame_free(&s->frame);
    avcodec_free_context(&s->ctx);
}

void surround_close(Surround *s) {
    if (!s) return;
    stream_close(&s->core);
    stream_close(&s->extension);
    free(s);
}

Surround *surround_open(int channels, int rate) {
    if ((channels != 6 && channels != 8) ||
        (rate != 32000 && rate != 44100 && rate != 48000)) return NULL;
    Surround *s = calloc(1, sizeof(*s));
    if (!s) return NULL;
    s->channels = channels;
    if (stream_open(&s->core, rate, 0) < 0 ||
        (channels == 8 && stream_open(&s->extension, rate, 1) < 0)) {
        surround_close(s);
        return NULL;
    }
    return s;
}

static int emit(Stream *s, int64_t pts, uint8_t *out, int capacity) {
    s->frame->pts = pts;
    int e = avcodec_send_frame(s->ctx, s->frame);
    if (e < 0) return e;
    e = avcodec_receive_packet(s->ctx, s->packet);
    if (e < 0) return e;
    int count = s->packet->size;
    if (count <= 0 || count > capacity) count = -1;
    else memcpy(out, s->packet->data, count);
    av_packet_unref(s->packet);
    return count;
}

int surround_encode(Surround *s, const int16_t *in, uint8_t *out, int capacity) {
    if (!s || !in || !out || capacity <= 0) return -1;
    if (av_frame_make_writable(s->core.frame) < 0) return -1;
    if (s->channels == 8 && av_frame_make_writable(s->extension.frame) < 0) return -1;
    float *core[6], *extension[4];
    for (int c = 0; c < 6; c++) core[c] = (float *)s->core.frame->data[c];
    if (s->channels == 8)
        for (int c = 0; c < 4; c++) extension[c] = (float *)s->extension.frame->data[c];
    for (int n = 0; n < 1536; n++, in += s->channels) {
        for (int c = 0; c < 4; c++) core[c][n] = in[c] / 32768.f;
        for (int side = 0; side < 2; side++) {
            if (s->channels == 8) {
                float back = in[4 + side] / 32768.f;
                float lateral = in[6 + side] / 32768.f;
                core[4 + side][n] = (lateral + back) * .5f;
                extension[side][n] = lateral;
                extension[2 + side][n] = back;
            } else {
                core[4 + side][n] = in[4 + side] / 32768.f;
            }
        }
    }
    int core_bytes = emit(&s->core, s->position, out, capacity);
    if (core_bytes < 0) return core_bytes;
    int extra = 0;
    if (s->channels == 8) {
        extra = emit(&s->extension, s->position, out + core_bytes, capacity - core_bytes);
        if (extra < 0) return extra;
    }
    s->position += 1536;
    return core_bytes + extra;
}

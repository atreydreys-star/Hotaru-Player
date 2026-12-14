#include "decode.h"
#include <libavcodec/avcodec.h>
#include <libavutil/intreadwrite.h>
#include <libavutil/mem.h>
#include <libswresample/swresample.h>
#include <string.h>

// Media3 owns the timestamps. Decode complete access units and keep the native
// speaker order (FL FR FC LFE BL BR SL SR) expected by the E-AC-3 packer.
struct MovieDecoder {
    AVCodecContext *ctx;
    AVFrame *frame;
    AVPacket *pkt;
    SwrContext *swr;
    AVChannelLayout layout;
    int rate, format, channels, truehd, synced, skipped;
};

void movie_close(MovieDecoder *m) {
    if (!m) return;
    av_packet_free(&m->pkt);
    av_frame_free(&m->frame);
    avcodec_free_context(&m->ctx);
    swr_free(&m->swr);
    av_channel_layout_uninit(&m->layout);
    av_free(m);
}

MovieDecoder *movie_open(int codec, const uint8_t *extra, int extra_size) {
    enum AVCodecID id = codec == MOVIE_TRUEHD ? AV_CODEC_ID_TRUEHD :
                        codec == MOVIE_DTS ? AV_CODEC_ID_DTS :
                        codec == MOVIE_FLAC ? AV_CODEC_ID_FLAC :
                        codec == MOVIE_AC4 ? AV_CODEC_ID_AC4 : AV_CODEC_ID_NONE;
    const AVCodec *dec = avcodec_find_decoder(id);
    if (!dec || extra_size < 0 || extra_size > 65536 || (extra_size && !extra)) return NULL;
    MovieDecoder *m = av_mallocz(sizeof(*m));
    if (!m) return NULL;
    m->truehd = codec == MOVIE_TRUEHD;
    m->ctx = avcodec_alloc_context3(dec);
    m->frame = av_frame_alloc();
    m->pkt = av_packet_alloc();
    if (!m->ctx || !m->frame || !m->pkt) goto fail;
    m->ctx->thread_count = 1;
    if (extra_size) {
        m->ctx->extradata = av_mallocz(extra_size + AV_INPUT_BUFFER_PADDING_SIZE);
        if (!m->ctx->extradata) goto fail;
        memcpy(m->ctx->extradata, extra, extra_size);
        m->ctx->extradata_size = extra_size;
    }
    if (avcodec_open2(m->ctx, dec, NULL) < 0) goto fail;
    return m;
fail:
    movie_close(m);
    return NULL;
}

void movie_flush(MovieDecoder *m) {
    if (!m) return;
    avcodec_flush_buffers(m->ctx);
    av_packet_unref(m->pkt);
    av_frame_unref(m->frame);
    swr_free(&m->swr);
    av_channel_layout_uninit(&m->layout);
    m->synced = m->skipped = m->channels = 0;
}

int movie_channels(const MovieDecoder *m) { return m ? m->channels : 0; }

static int convert(MovieDecoder *m, uint8_t *dst, int capacity) {
    AVFrame *f = m->frame;
    int count = f->ch_layout.nb_channels;
    if (count < 1 || count > 8 || f->sample_rate < 8000 || f->sample_rate > 384000) return -1;
    if (m->swr && (m->rate != f->sample_rate || m->format != f->format ||
        av_channel_layout_compare(&m->layout, &f->ch_layout))) {
        swr_free(&m->swr);
        av_channel_layout_uninit(&m->layout);
    }
    if (!m->swr) {
        AVChannelLayout out = count > 6 ? (AVChannelLayout)AV_CHANNEL_LAYOUT_7POINT1 :
                              count > 2 ? (AVChannelLayout)AV_CHANNEL_LAYOUT_5POINT1 :
                              count == 2 ? (AVChannelLayout)AV_CHANNEL_LAYOUT_STEREO :
                              (AVChannelLayout)AV_CHANNEL_LAYOUT_MONO;
        if (m->channels && m->channels != out.nb_channels) return -2;
        if (av_channel_layout_copy(&m->layout, &f->ch_layout) < 0) return -3;
        m->rate = f->sample_rate;
        m->format = f->format;
        m->channels = out.nb_channels;
        if (swr_alloc_set_opts2(&m->swr, &out, AV_SAMPLE_FMT_S16, 48000, &m->layout,
                                f->format, f->sample_rate, 0, NULL) < 0 ||
            swr_init(m->swr) < 0) return -4;
    }
    int room = capacity / (m->channels * 2);
    if (room <= 0 || swr_get_out_samples(m->swr, f->nb_samples) > room) return -5;
    int n = swr_convert(m->swr, &dst, room, (const uint8_t **)f->extended_data, f->nb_samples);
    return n < 0 ? -6 : n * m->channels * 2;
}

static int access_unit(MovieDecoder *m, const uint8_t *src, int length, uint8_t *dst, int capacity) {
    if (av_new_packet(m->pkt, length) < 0) return -10;
    memcpy(m->pkt->data, src, length);
    int ret = avcodec_send_packet(m->ctx, m->pkt);
    av_packet_unref(m->pkt);
    if (ret < 0) return ret;
    int used = 0;
    for (;;) {
        ret = avcodec_receive_frame(m->ctx, m->frame);
        if (ret == AVERROR(EAGAIN) || ret == AVERROR_EOF) return used;
        if (ret < 0) return ret;
        int n = convert(m, dst + used, capacity - used);
        av_frame_unref(m->frame);
        if (n < 0) return n;
        used += n;
    }
}

int movie_decode(MovieDecoder *m, const uint8_t *src, int length, uint8_t *dst, int capacity) {
    if (!m || !src || !dst || capacity <= 0 || length <= 0 || length > 4 * 1024 * 1024) return -11;
    if (!m->truehd) return access_unit(m, src, length, dst, capacity);
    // MatroskaExtractor groups up to 16 TrueHD access units per buffer. Each
    // size is in 16-bit words. After a seek wait for a major sync before decoding.
    int used = 0;
    while (length) {
        if (length < 8) return -12;
        int size = (AV_RB16(src) & 0xfff) * 2;
        if (size < 8 || size > length) return -13;
        if (AV_RB32(src + 4) == 0xf8726fba) m->synced = 1;
        if (m->synced) {
            int n = access_unit(m, src, size, dst + used, capacity - used);
            if (n == AVERROR_INVALIDDATA) {
                avcodec_flush_buffers(m->ctx);
                m->synced = 0;
            } else if (n < 0) return n;
            else {
                used += n;
                if (n) m->skipped = 0;
            }
        }
        if (!m->synced && ++m->skipped > 256) return -14;
        src += size;
        length -= size;
    }
    return used;
}

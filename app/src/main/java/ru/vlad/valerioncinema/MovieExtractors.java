package ru.vlad.valerioncinema;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.ForwardingExtractor;
import androidx.media3.extractor.ForwardingExtractorOutput;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.text.SubtitleParser;
import java.util.List;
import java.util.Map;

final class MovieExtractors implements ExtractorsFactory {
    private final DefaultExtractorsFactory delegate = new DefaultExtractorsFactory();
    private final MovieHttp movie;
    volatile MovieTimeIndex index;

    MovieExtractors(MovieHttp movie) { this.movie = movie; }

    @Override public Extractor[] createExtractors() { return observe(delegate.createExtractors()); }

    @Override public Extractor[] createExtractors(Uri uri, Map<String, List<String>> headers) {
        Extractor[] formats = delegate.createExtractors(uri, headers);
        return movie.matches(uri) ? observe(formats) : formats;
    }

    private Extractor[] observe(Extractor[] formats) {
        for (int i = 0; i < formats.length; i++) {
            formats[i] = new ForwardingExtractor(formats[i]) {
                @Override public void init(ExtractorOutput output) {
                    super.init(new ForwardingExtractorOutput(output) {
                        private int videoTrack = C.INDEX_UNSET;

                        @Override public TrackOutput track(int id, int type) {
                            if (type == C.TRACK_TYPE_VIDEO && videoTrack == C.INDEX_UNSET) videoTrack = id;
                            return super.track(id, type);
                        }

                        @Override public void seekMap(SeekMap map) {
                            super.seekMap(map);
                            index = MovieTimeIndex.from(map, videoTrack);
                        }
                    });
                }
            };
        }
        return formats;
    }

    @Override public ExtractorsFactory setSubtitleParserFactory(SubtitleParser.Factory factory) {
        delegate.setSubtitleParserFactory(factory); return this;
    }
    @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.ExperimentalApi.class)
    @Override public ExtractorsFactory experimentalSetTextTrackTranscodingEnabled(boolean enabled) {
        delegate.experimentalSetTextTrackTranscodingEnabled(enabled); return this;
    }
    @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.ExperimentalApi.class)
    @Override public ExtractorsFactory experimentalSetCodecsToParseWithinGopSampleDependencies(int flags) {
        delegate.experimentalSetCodecsToParseWithinGopSampleDependencies(flags); return this;
    }
    @Override public ExtractorsFactory setParseHagcMetadata(boolean enabled) {
        delegate.setParseHagcMetadata(enabled); return this;
    }
}

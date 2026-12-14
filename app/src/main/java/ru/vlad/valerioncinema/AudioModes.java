package ru.vlad.valerioncinema;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.audio.AudioCapabilities;

final class AudioModes {
    private AudioModes() {}
    static String layout(int n) {
        switch(n){case 1:return "1.0";case 2:return "2.0";case 6:return "5.1";case 8:return "7.1";
            default:return n>0?n+" кан.":"";}
    }
    static String codec(String mime) {
        if(MimeTypes.AUDIO_E_AC3_JOC.equals(mime) || MimeTypes.AUDIO_E_AC3.equals(mime))return "Dolby Digital Plus";
        if(MimeTypes.AUDIO_AC3.equals(mime))return "Dolby Digital";
        if(MimeTypes.AUDIO_TRUEHD.equals(mime))return "Dolby TrueHD";
        if(MimeTypes.AUDIO_AC4.equals(mime))return "Dolby AC-4";
        if(MimeTypes.AUDIO_DTS_X.equals(mime))return "DTS:X";
        if(MimeTypes.AUDIO_DTS_HD.equals(mime))return "DTS-HD";
        if(MimeTypes.AUDIO_DTS_UHD_P2.equals(mime))return "DTS:X Profile 2";
        if(MimeTypes.AUDIO_DTS.equals(mime))return "DTS";
        if(MimeTypes.AUDIO_AAC.equals(mime))return "AAC";
        if(MimeTypes.AUDIO_FLAC.equals(mime))return "FLAC";
        if(MimeTypes.AUDIO_RAW.equals(mime))return "PCM";
        return mime==null?"":mime.replace("audio/","").toUpperCase(java.util.Locale.ROOT);
    }
    static String output(Format f) {
        if(MimeTypes.AUDIO_E_AC3_JOC.equals(f.sampleMimeType))return "Dolby Atmos";
        if(MimeTypes.AUDIO_DTS_X.equals(f.sampleMimeType))return "DTS:X";
        if(MimeTypes.AUDIO_RAW.equals(f.sampleMimeType)){
            if(f.channelCount==2)return "Стерео PCM 2.0";
            if(f.channelCount==1)return "Моно PCM 1.0";
        }
        return (codec(f.sampleMimeType)+" "+layout(f.channelCount)).trim();
    }
    static String source(Format f){
        // A JOC rendition may report decoding complexity instead of a speaker count.
        String layout=MimeTypes.AUDIO_E_AC3_JOC.equals(f.sampleMimeType) && f.channelCount>8?"":layout(f.channelCount);
        return (codec(f.sampleMimeType)+" "+layout).trim();
    }
    static String description(Format f,String mode,boolean menu) {
        String source=source(f);
        if(mode==null || mode.isEmpty())return source;
        boolean same=source.isEmpty() || source.equalsIgnoreCase(mode) ||
                (MimeTypes.AUDIO_RAW.equals(f.sampleMimeType) && output(f).equalsIgnoreCase(mode));
        if(same)return menu?"("+mode+")":mode;
        return menu?source+"   ("+mode+")":source+" → "+mode;
    }
    static boolean compatible(android.content.Context c) {
        int choice = PlayerSettings.AUDIO.value(c);
        return choice == 2 || (choice == 0 && "hengshan".equalsIgnoreCase(android.os.Build.DEVICE)
                && "VALERION".equalsIgnoreCase(android.os.Build.BRAND));
    }
    static boolean useDecoder(Format f, boolean compatible) {
        if (!compatible || f.cryptoType != C.CRYPTO_TYPE_NONE || f.drmInitData != null) return false;
        String mime = f.sampleMimeType;
        return MimeTypes.AUDIO_TRUEHD.equals(mime) || MimeTypes.AUDIO_DTS.equals(mime)
                || MimeTypes.AUDIO_DTS_HD.equals(mime) || MimeTypes.AUDIO_DTS_X.equals(mime)
                || (MimeTypes.AUDIO_FLAC.equals(mime) && f.channelCount > 2)
                || (MimeTypes.AUDIO_AC4.equals(mime) && f.channelCount == 6);
    }
    static String expected(Format f, AudioCapabilities caps, boolean compatible) {
        boolean software = useDecoder(f, compatible);
        if(!software && caps.isPassthroughPlaybackSupported(f,AudioAttributes.DEFAULT)){
            if(MimeTypes.AUDIO_DTS_HD.equals(f.sampleMimeType) && !caps.supportsEncoding(C.ENCODING_DTS_HD))
                return "DTS";
            return output(f);
        }
        if(f.channelCount==2)return "Стерео PCM 2.0";
        if(f.channelCount==1)return "Моно PCM 1.0";
        if(f.channelCount==6 || f.channelCount==8){
            int rate=software?48000:f.sampleRate;
            if(rate==Format.NO_VALUE)return "Автоматический выбор";
            Format converted=new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3)
                    .setChannelCount(f.channelCount).setSampleRate(rate).build();
            if((rate==32000 || rate==44100 || rate==48000) &&
                    caps.isPassthroughPlaybackSupported(converted,AudioAttributes.DEFAULT))return output(converted);
        }
        return "Автоматический выбор";
    }
}

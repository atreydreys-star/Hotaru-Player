package ru.vlad.valerioncinema;

import androidx.media3.common.C;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.VideoSize;
import java.util.Locale;

final class VideoQuality {
    static String describe(Format format,VideoSize size,String projectorMode){
        String mode=projectorMode;
        if(mode.isEmpty() && format!=null){
            String source=sourceMode(format);
            mode=source.isEmpty()?"Режим не определён":source+" (по видео)";
        }
        int width=format!=null && format.width>0?format.width:size.width;
        int height=format!=null && format.height>0?format.height:size.height;
        if(width<=0 || height<=0)return mode;
        return width+" × "+height+(mode.isEmpty()?"":" · "+mode);
    }
    static String sourceMode(Format format){
        if(MimeTypes.VIDEO_DOLBY_VISION.equals(format.sampleMimeType))return "Dolby Vision";
        if(format.codecs!=null)for(String component:format.codecs.split(",")){
            String codec=component.trim().toLowerCase(Locale.ROOT);
            if(codec.startsWith("dvhe.") || codec.startsWith("dvh1.") || codec.startsWith("dvav.")
                    || codec.startsWith("dva1.") || codec.startsWith("dav1."))return "Dolby Vision";
        }
        ColorInfo color=format.colorInfo;
        if(color==null)return "";
        switch(color.colorTransfer){
            case C.COLOR_TRANSFER_ST2084:
                return color.hdrStaticInfo!=null && color.colorSpace==C.COLOR_SPACE_BT2020 ? "HDR10" : "HDR (PQ)";
            case C.COLOR_TRANSFER_HLG:return "HLG";
            case C.COLOR_TRANSFER_SDR:case C.COLOR_TRANSFER_SRGB:case C.COLOR_TRANSFER_GAMMA_2_2:return "SDR";
            default:return "";
        }
    }
}

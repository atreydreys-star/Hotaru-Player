package ru.vlad.valerioncinema;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** The playback data source can split a box header or seek across a multi-gigabyte mdat. */
public final class TrackNamesCheck {
    private static byte[] box(String type,byte[]... parts){
        int size=8;for(byte[] bytes:parts)size+=bytes.length;
        ByteBuffer result=ByteBuffer.allocate(size);
        result.putInt(size).put(type.getBytes(StandardCharsets.ISO_8859_1));
        for(byte[] bytes:parts)result.put(bytes);
        return result.array();
    }
    private static byte[] track(int id,String type,String handler,String title){
        ByteBuffer tk=ByteBuffer.allocate(32);tk.putInt(12,id);
        byte[] name=handler.getBytes(StandardCharsets.UTF_8);
        ByteBuffer hd=ByteBuffer.allocate(24+name.length+1);hd.position(8);hd.put(type.getBytes(StandardCharsets.US_ASCII));hd.position(24);hd.put(name);
        return box("trak",box("tkhd",tk.array()),box("mdia",box("hdlr",hd.array()),box("minf",new byte[77])),
                box("udta",box("name",title.getBytes(StandardCharsets.UTF_8))));
    }
    private static void check(boolean condition){if(!condition)throw new AssertionError();}
    public static void main(String[] args){
        byte[] tracks=box("moov",track(3,"soun","SoundHandler","Дубляж · Студия А"),
                track(7,"soun","AVO (Переводчик Б)",""),track(5,"soun","SoundHandler",""),
                track(2,"vide","VideoHandler","Постановщик"));
        long large=5_000_000_000L;
        byte[] header=ByteBuffer.allocate(16).putInt(1).put("mdat".getBytes(StandardCharsets.US_ASCII)).putLong(large).array();
        for(int step:Arrays.asList(1,7,32,301,8192)){
            Mp4TrackNames names=new Mp4TrackNames();
            byte[] ftyp=box("ftyp");names.accept(0,ftyp,0,ftyp.length);names.accept(ftyp.length,header,0,header.length);
            for(int i=0;i<tracks.length;i+=step)names.accept(ftyp.length+large+i,tracks,i,Math.min(step,tracks.length-i));
            check(names.finished());check(names.get("3").equals("Дубляж · Студия А"));
            check(names.get("7").equals("AVO (Переводчик Б)"));check(names.get("5").isEmpty());check(names.get("2").isEmpty());
        }
        Mp4TrackNames other=new Mp4TrackNames();byte[] playlist="#EXTM3U\n".getBytes(StandardCharsets.US_ASCII);
        other.accept(0,playlist,0,playlist.length);check(other.finished());
        Mp4TrackNames broken=new Mp4TrackNames();byte[] data=box("moov",new byte[]{0,0,0,127,116,114,97,107});
        broken.accept(0,data,0,data.length);check(broken.finished());
        System.out.println("MP4 names, handler fallback, track IDs, split reads, seeks and malformed input passed");
    }
}

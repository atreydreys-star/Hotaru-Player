package ru.vlad.valerioncinema;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/** Reads track names from MP4 box headers already passing through the player's data source. */
final class Mp4TrackNames {
    private final ConcurrentHashMap<String,String> names=new ConcurrentHashMap<>();
    private final String[] parents=new String[8];
    private final long[] ends=new long[8];
    private final byte[] bytes=new byte[640];
    private long start,leafEnd,trackId;
    private int depth,filled,needed=8,boxes;
    private String leaf="",handler="",title="";
    private boolean audio;
    private volatile boolean done;

    String get(String id){return id==null?"":names.getOrDefault(id,"");}
    boolean finished(){return done;}

    synchronized void accept(long position,byte[] data,int offset,int length){
        long limit=position+length;
        while(!done && start+filled>=position && start+filled<limit){
            int index=offset+(int)(start+filled-position);
            int copy=(int)Math.min(needed-filled,limit-(start+filled));
            System.arraycopy(data,index,bytes,filled,copy);
            filled+=copy;
            if(filled<needed)return;
            if(leaf.isEmpty())header();else finishLeaf();
        }
    }
    private void header(){
        long size=uint(0);
        String type=fourcc(4);
        int header=8;
        if(size==1){
            if(needed==8){needed=16;return;}
            long high=uint(8);
            if(high>Integer.MAX_VALUE){done=true;return;}
            size=(high<<32)|uint(12);header=16;
        }
        if(++boxes>12000 || (depth==0 && boxes==1 && !type.matches("ftyp|moov|free|wide|mdat|styp|skip"))){done=true;return;}
        long parentEnd=depth==0?Long.MAX_VALUE:ends[depth-1];
        if(size==0)size=parentEnd-start;
        if(size<header || size>parentEnd-start){done=true;return;}
        long end=start+size,body=start+header;
        String parent=depth==0?"":parents[depth-1];
        boolean group=(parent.isEmpty() && type.equals("moov")) || (parent.equals("moov") && type.equals("trak"))
                || (parent.equals("trak") && (type.equals("mdia") || type.equals("udta")))
                || (parent.equals("udta") && type.equals("meta")) || (parent.equals("meta") && type.equals("ilst"))
                || (parent.equals("ilst") && type.equals("©nam"));
        if(group){
            if(type.equals("trak")){trackId=0;handler="";title="";audio=false;}
            if(type.equals("meta") && end-body>=4)body+=4;
            parents[depth]=type;ends[depth++]=end;
            advance(body);
        }else{
            boolean field=(parent.equals("trak") && type.equals("tkhd")) || (parent.equals("mdia") && type.equals("hdlr"))
                    || (parent.equals("udta") && (type.equals("name") || type.equals("©nam") || type.equals("titl")))
                    || (parent.equals("©nam") && type.equals("data"));
            if(field && body<end){
                leaf=type;leafEnd=end;start=body;filled=0;needed=(int)Math.min(bytes.length,end-body);
            }else advance(end);
        }
    }
    private void finishLeaf(){
        switch(leaf){
            case "tkhd":
                int idOffset=bytes[0]==1?20:12;
                if(filled>=idOffset+4)trackId=uint(idOffset);
                break;
            case "hdlr":
                if(filled>=24){audio="soun".equals(fourcc(8));handler=text(24);}
                break;
            default:
                int offset=leaf.equals("titl")?6:leaf.equals("data")?8:0;
                String value=text(offset);
                if(!value.isEmpty())title=value;
        }
        leaf="";advance(leafEnd);
    }
    private void advance(long next){
        while(depth>0 && ends[depth-1]-next<8){
            next=ends[depth-1];
            String ended=parents[--depth];
            if(ended.equals("trak") && audio && trackId>0){
                String name=title.isEmpty()?handler:title;
                if(!name.isEmpty())names.put(Long.toString(trackId),name);
            }
            if(ended.equals("moov"))done=true;
        }
        start=next;filled=0;needed=8;
    }
    private String text(int offset){
        if(offset>=filled)return "";
        // QuickTime also permits a Pascal string in the handler's name field.
        if(leaf.equals("hdlr") && (bytes[offset]&255)==filled-offset-1)offset++;
        while(offset<filled && (bytes[offset]&255)<32)offset++;
        int end=offset;while(end<filled && bytes[end]!=0)end++;
        String value=new String(bytes,offset,end-offset,StandardCharsets.UTF_8).trim();
        if(value.isEmpty() || value.length()>220 || value.contains("://") || value.indexOf('\ufffd')>=0)return "";
        String lower=value.toLowerCase(Locale.ROOT);
        return lower.endsWith("handler") || lower.equals("core media audio") || lower.equals("audio") ||
                lower.startsWith("iso media file produced by") ? "" : value;
    }
    private long uint(int i){
        return ((long)(bytes[i]&255)<<24)|((long)(bytes[i+1]&255)<<16)|((bytes[i+2]&255)<<8)|(bytes[i+3]&255);
    }
    private String fourcc(int offset){return new String(bytes,offset,4,StandardCharsets.ISO_8859_1);}
}

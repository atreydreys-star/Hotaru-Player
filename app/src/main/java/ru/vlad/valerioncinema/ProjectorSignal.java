package ru.vlad.valerioncinema;

import android.os.Build;
import android.os.SystemClock;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Read-only AWOL Link status from the projector running this player. */
final class ProjectorSignal implements AutoCloseable {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<String> pending;
    private long requestedAt, observedAt, readyAt;
    private String observed="",candidate="";

    static ProjectorSignal local(){
        return "VALERION".equalsIgnoreCase(Build.BRAND) || "hengshan".equalsIgnoreCase(Build.DEVICE)
                ? new ProjectorSignal() : null;
    }
    // The projector can still report the previous video's mode immediately after the first frame.
    void firstFrame(){readyAt=SystemClock.elapsedRealtime()+1200;}
    void sample(String mode,long when){
        observed=mode.equals(candidate) && when-observedAt<=6000?mode:"";
        candidate=mode;
        observedAt=when;
    }
    String stable(long now){return now-observedAt<6000?observed:"";}
    String current(){
        long now=SystemClock.elapsedRealtime();
        if(now<readyAt)return "";
        if(pending!=null && pending.isDone()){
            try{sample(pending.get(),requestedAt);}
            catch(ExecutionException failure){sample("",requestedAt);}
            catch(InterruptedException interrupted){Thread.currentThread().interrupt();sample("",requestedAt);}
            pending=null;
        }
        long interval=observed.isEmpty() && !candidate.isEmpty()?650:3000;
        if(pending==null && (requestedAt==0 || now-requestedAt>=interval)){
            requestedAt=now;
            pending=worker.submit(ProjectorSignal::read);
        }
        return stable(now);
    }
    @Override public void close(){worker.shutdownNow();}

    private static String read() throws IOException {
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress("127.0.0.1",4352),500);
            socket.setSoTimeout(650);
            return readModeReply(new BufferedInputStream(socket.getInputStream()),socket.getOutputStream());
        }
    }
    static String readModeReply(InputStream input,OutputStream output) throws IOException {
        if(!"PJLINK 0".equals(line(input)))return "";
        String mode=query(input,output,"%3PICT");
        boolean imax=mode.toUpperCase(Locale.ROOT).contains("IMAX");
        // Both SDR and HDR catalogues on VisionMaster include the bare FILMMAKER MODE and IMAX names.
        boolean sharedPreset=imax || "FILMMAKER MODE".equalsIgnoreCase(mode);
        String family=sharedPreset ? catalogueFamily(optionalQuery(input,output,"%3PICL")) : family(mode);
        if("HDR10".equals(family)){
            String gamma=optionalQuery(input,output,"%3GAMA");
            if("5".equals(gamma))family="HLG";
            else if(gamma.isEmpty() && !mode.toUpperCase(Locale.ROOT).startsWith("HDR10"))family="HDR";
        }
        return label(mode,family,imax);
    }
    static String label(String mode,String family,boolean imax){
        if(imax)return family.isEmpty()?"IMAX Enhanced":"IMAX Enhanced · "+family;
        if(family.isEmpty())return "";
        if(mode.regionMatches(true,0,family,0,family.length()))return mode;
        if(mode.regionMatches(true,0,"HDR ",0,4))return family+mode.substring(3);
        return family+" ("+mode+")";
    }
    static String catalogueFamily(String modes){
        String match="";
        for(String candidate:modes.split(",")){
            String family=family(candidate);
            if(family.isEmpty())continue;
            if(!match.isEmpty() && !match.equals(family))return "";
            match=family;
        }
        return match;
    }
    static String family(String mode){
        String upper=mode.trim().toUpperCase(Locale.ROOT);
        if(upper.startsWith("DOLBY VISION"))return "Dolby Vision";
        if(upper.startsWith("HDR10+"))return "HDR10+";
        if(upper.startsWith("HLG"))return "HLG";
        if(upper.startsWith("HDR"))return "HDR10";
        return Arrays.asList("DYNAMIC","VIVID","STANDARD","CINEMA","THEATER","SPORTS","ENERGY SAVING",
                "PC/GAME","GAME","CINEMA DAY","CINEMA NIGHT","THEATER DAY",
                "THEATER NIGHT","NETFLIX CALIBRATED").contains(upper) ? "SDR" : "";
    }
    private static String query(InputStream input,OutputStream output,String code) throws IOException {
        output.write((code+" ?\r").getBytes(StandardCharsets.US_ASCII));output.flush();
        String reply=line(input);
        if(!reply.startsWith(code+"="))return "";
        String value=reply.substring(code.length()+1).trim();
        return value.startsWith("ERR")?"":value;
    }
    private static String optionalQuery(InputStream input,OutputStream output,String code){
        try{return query(input,output,code);}catch(IOException unavailable){return "";}
    }
    private static String line(InputStream input) throws IOException {
        StringBuilder text=new StringBuilder();
        for(int i=0;i<2048;i++){
            int c=input.read();
            if(c<0)throw new IOException("Incomplete AWOL Link response");
            if(c=='\r')return text.toString().trim();
            if(c!='\n')text.append((char)c);
        }
        throw new IOException("AWOL Link response too long");
    }
}

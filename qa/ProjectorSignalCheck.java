package ru.vlad.valerioncinema;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public final class ProjectorSignalCheck {
    private static void check(String replies,String expected,String requests) throws Exception {
        var sent=new ByteArrayOutputStream();
        String actual=ProjectorSignal.readModeReply(new ByteArrayInputStream(replies.getBytes(StandardCharsets.US_ASCII)),sent);
        if(!expected.equals(actual) || !requests.equals(sent.toString(StandardCharsets.US_ASCII)))
            throw new AssertionError("Unexpected mode or requests: "+actual);
    }
    public static void main(String[] args) throws Exception {
        String hello="PJLINK 0 \r",mode="%3PICT ?\r",gamma="%3GAMA ?\r",list="%3PICL ?\r";
        check(hello+"%3PICT=Dolby Vision Bright\r","Dolby Vision Bright",mode);
        check(hello+"%3PICT=Cinema\r","SDR (Cinema)",mode);
        String filmmaker=hello+"%3PICT=FILMMAKER MODE\r";
        String hdrList="%3PICL=HDR Dynamic,HDR Standard,HDR Sports,HDR Energy Saving,HDR Cinema,FILMMAKER MODE,IMAX Mode\r";
        check(filmmaker+hdrList+"%3GAMA=4\r","HDR10 (FILMMAKER MODE)",mode+list+gamma);
        check(filmmaker+hdrList+"%3GAMA=5\r","HLG (FILMMAKER MODE)",mode+list+gamma);
        check(filmmaker+"%3PICL=Standard,Cinema,FILMMAKER MODE,IMAX Mode\r","SDR (FILMMAKER MODE)",mode+list);
        check(filmmaker+"%3PICL=Standard,HDR Cinema,FilmMaker Mode\r","",mode+list);
        check(filmmaker+"%3PICL=ERR1\r","",mode+list);
        check(filmmaker+"%3PICL=FILMMAKER MODE,IMAX Mode\r","",mode+list);
        check(hello+"%3PICT=IMAX Mode\r"+hdrList+"%3GAMA=4\r","IMAX Enhanced · HDR10",mode+list+gamma);
        check(hello+"%3PICT=HDR FILMMAKER MODE\r%3GAMA=4\r","HDR10 FILMMAKER MODE",mode+gamma);
        check(hello+"%3PICT=HDR Theater\r%3GAMA=1\r","HDR10 Theater",mode+gamma);
        check(hello+"%3PICT=HDR Theater\r%3GAMA=5\r","HLG Theater",mode+gamma);
        check(hello+"%3PICT=HDR Theater\r%3GAMA=ERR1\r","HDR Theater",mode+gamma);
        check(hello+"%3PICT=HDR10+ Theater\r","HDR10+ Theater",mode);
        check(hello+"%3PICT=IMAX Mode\r%3PICL=HDR Standard,IMAX Mode\r%3GAMA=1\r","IMAX Enhanced · HDR10",mode+list+gamma);
        check(hello+"%3PICT=IMAX Mode\r%3PICL=Standard,HDR Standard,IMAX Mode\r","IMAX Enhanced",mode+list);
        check(hello+"%3PICT=Unknown\r","",mode);
        check("PJLINK 1 challenge\r","","");
        try(ProjectorSignal probe=new ProjectorSignal()){
            probe.sample("Dolby Vision Dark",1200);
            assert probe.stable(1600).isEmpty();
            probe.sample("SDR (Cinema)",2100);
            assert probe.stable(2200).isEmpty();
            probe.sample("SDR (Cinema)",3000);
            assert "SDR (Cinema)".equals(probe.stable(4100));
            assert probe.stable(9200).isEmpty();
            probe.sample("SDR (Cinema)",9500);
            assert probe.stable(9500).isEmpty();
        }
        System.out.println("Read-only projector signal checks passed");
    }
}

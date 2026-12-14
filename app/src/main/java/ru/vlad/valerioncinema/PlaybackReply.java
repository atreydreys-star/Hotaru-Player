package ru.vlad.valerioncinema;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Android delivers the reply only to the activity which requested this playback. */
final class PlaybackReply {
    final int code;
    final Intent intent;
    private PlaybackReply(int code,Intent intent){this.code=code;this.intent=intent;}

    static long position(Intent input){
        Bundle extras=input.getExtras();
        if(extras!=null)for(String key:new String[]{"position","startfrom","extra_position"}){
            Object n=extras.get(key);
            if(n instanceof Number)return Math.max(0,((Number)n).longValue());
        }
        return 0;
    }
    static PlaybackReply make(Intent request,String source,Uri uri,long at,long duration,boolean watched,boolean failed){
        long length=Math.max(0,duration);
        long position=watched && length>0?length:Math.max(0,at);
        Intent answer=new Intent().setData(uri).putExtra("extra_position",position).putExtra("extra_duration",length);
        boolean returnResult=request.getBooleanExtra("return_result",false);
        if(returnResult && SourceAppearance.voKino(source)){
            // VoKino expects DDD-style long values and the exact last episode URI from the supplied list.
            answer.setAction("top.rootu.dddplayer.intent.result.VIEW")
                    .putExtra("position",position).putExtra("duration",length)
                    .putExtra("end_by",watched?"completion":failed?"error":"user");
            return new PlaybackReply(Activity.RESULT_OK,answer);
        }
        answer.putExtra("position",ResumePoint.millis(position)).putExtra("duration",ResumePoint.millis(length));
        if(returnResult){
            answer.setAction("com.mxtech.intent.result.VIEW")
                    .putExtra("end_by",watched?"playback_completion":failed?"error":"user");
            return new PlaybackReply(failed && !watched?Activity.RESULT_FIRST_USER:Activity.RESULT_OK,answer);
        }
        if(request.hasExtra("startfrom") || request.hasExtra("forceresume") || request.hasExtra("forcename")
                || request.hasExtra("asusfilelist") || "application/vnd.gtvbox.filelist".equals(request.getType())){
            answer.setAction("net.gtvbox.videoplayer.result").putExtra("url",uri.toString());
            return new PlaybackReply(watched?1:failed?4:0,answer);
        }
        answer.putExtra("end_by",watched?"completion":failed?"error":"user");
        return new PlaybackReply(failed && !watched?Activity.RESULT_CANCELED:Activity.RESULT_OK,answer);
    }
}

package ru.vlad.valerioncinema;

import android.content.Context;
import androidx.media3.common.*;
import androidx.media3.exoplayer.audio.AudioCapabilities;
import androidx.media3.exoplayer.hls.HlsTrackMetadataEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

final class TrackMenu {
    private static final String OFF="disabled";
    private static final Locale RU=new Locale("ru");
    private final WatchHistory history;
    private final Mp4TrackNames trackNames;
    private boolean restoreAudio=true,restoreText=true;
    TrackMenu(WatchHistory history,Mp4TrackNames trackNames){this.history=history;this.trackNames=trackNames;}
    private static String signature(Format f){
        return f.language+"|"+f.sampleMimeType+"|"+f.channelCount+"|"+f.label+"|"+f.roleFlags+"|"+f.selectionFlags;
    }
    private static int labelRank(String label,Locale language){
        String text=label.trim().toLowerCase(Locale.ROOT);
        if(text.isEmpty() || text.equals(language.getLanguage()) || text.equals(language.getDisplayLanguage(RU).toLowerCase(RU))
                || text.equals(language.getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT))
                || text.equals(language.getDisplayLanguage(language).toLowerCase(language)))return 0;
        if(text.matches("dub|dubbed|дубляж|original|оригинал|surround|stereo|mono|audio|commentary"))return 1;
        return 2;
    }
    private String audioLabel(Format f,Locale language){
        String chosen=trackNames.get(f.id);
        int best=labelRank(chosen,language)*4;
        if(f.label!=null && labelRank(f.label,language)*4>best){
            chosen=f.label.trim();best=labelRank(chosen,language)*4;
        }
        for(Label label:f.labels){
            String candidate=label.value.trim();
            int rank=labelRank(candidate,language)*4;
            if(rank==0)continue;
            if(label.language!=null && Locale.forLanguageTag(label.language).getLanguage().equals(RU.getLanguage()))rank+=2;
            else rank++;
            if(rank>best){chosen=candidate;best=rank;}
        }
        if(f.metadata!=null)for(int i=0;i<f.metadata.length();i++){
            Metadata.Entry entry=f.metadata.get(i);
            if(entry instanceof HlsTrackMetadataEntry){
                String name=((HlsTrackMetadataEntry)entry).name;
                if(name!=null && labelRank(name,language)*4>best){chosen=name.trim();best=labelRank(name,language)*4;}
            }
        }
        if(best==0)return "";
        return TrackLabel.clean(chosen,AudioModes.source(f),AudioModes.output(f),AudioModes.layout(f.channelCount));
    }
    private String title(Format f,int type){
        String lang=f.language==null || "und".equals(f.language)?"":Locale.forLanguageTag(f.language).getDisplayLanguage(RU);
        if(!lang.isEmpty())lang=lang.substring(0,1).toUpperCase(RU)+lang.substring(1);
        String label=type==C.TRACK_TYPE_AUDIO?audioLabel(f,Locale.forLanguageTag(f.language==null?"und":f.language))
                :f.label==null?"":f.label.trim();
        if(type==C.TRACK_TYPE_AUDIO && label.regionMatches(true,0,"dub,",0,4))
            label="Дубляж · "+label.substring(4).trim();
        else if(type==C.TRACK_TYPE_AUDIO && label.regionMatches(true,0,"dub (",0,5))
            label="Дубляж "+label.substring(4);
        switch(label.toLowerCase(Locale.ROOT)){
            case "dub": label="Дубляж";break;
            case "original":label="Оригинал";break;
            case "surround":label="Surround";break;
            case "forced":label="Только отдельные реплики";break;
            case "full":label="Полные";break;
        }
        if(label.isEmpty() && type==C.TRACK_TYPE_TEXT && (f.selectionFlags&C.SELECTION_FLAG_FORCED)!=0)label="Только отдельные реплики";
        if(lang.isEmpty())return label.isEmpty()?"Дорожка":label;
        return label.isEmpty() || label.equalsIgnoreCase(lang)?lang:lang+" · "+label;
    }
    static Format selectedAudio(Tracks tracks){
        for(Tracks.Group g:tracks.getGroups())if(g.getType()==C.TRACK_TYPE_AUDIO)
            for(int i=0;i<g.length;i++)if(g.isTrackSelected(i))return g.getTrackFormat(i);
        return null;
    }
    String nowPlaying(Format f,String output){
        if(f==null)return output;
        String name=title(f,C.TRACK_TYPE_AUDIO),detail=AudioModes.description(f,output,false);
        return detail.isEmpty() || name.equalsIgnoreCase(detail) || name.endsWith(" · "+detail) ||
                name.endsWith("("+detail+")") ? name : name+" · "+detail;
    }
    void restore(Player p,Tracks tracks){
        if(tracks.getGroups().isEmpty())return;
        if(restoreAudio)restoreAudio=!restoreType(p,tracks,C.TRACK_TYPE_AUDIO);
        if(restoreText)restoreText=!restoreType(p,tracks,C.TRACK_TYPE_TEXT);
    }
    private boolean restoreType(Player p,Tracks tracks,int type){
        String value=history.track(type);
        if(value==null)return true;
        if(OFF.equals(value)){apply(p,type,null);return true;}
        for(Tracks.Group g:tracks.getGroups())if(g.getType()==type){
            for(int i=0;i<g.length;i++)if(g.isTrackSupported(i) && signature(g.getTrackFormat(i)).equals(value)){
                if(!g.isTrackSelected(i))apply(p,type,new TrackSelectionOverride(g.getMediaTrackGroup(),i));
                return true;
            }
        }
        return false;
    }
    private static void apply(Player p,int type,TrackSelectionOverride item){
        TrackSelectionParameters.Builder b=p.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(type).setTrackTypeDisabled(type,item==null);
        if(item!=null)b.setOverrideForType(item);
        p.setTrackSelectionParameters(b.build());
    }
    void show(Context c,Player player,int type,String actual,Runnable onClose){
        ArrayList<TvMenu.Item> labels=new ArrayList<>();
        ArrayList<String> signatures=new ArrayList<>();
        ArrayList<TrackSelectionOverride> options=new ArrayList<>();
        Map<String,Integer> counts=new HashMap<>();
        boolean subs=type==C.TRACK_TYPE_TEXT;
        AudioCapabilities caps=subs?null:AudioCapabilities.getCapabilities(c,AudioAttributes.DEFAULT,null);
        int active=-1;
        if(subs){labels.add(new TvMenu.Item("Выключены","",R.drawable.ic_off));signatures.add(OFF);options.add(null);active=0;}
        for(Tracks.Group g:player.getCurrentTracks().getGroups())if(g.getType()==type){
            for(int i=0;i<g.length;i++)if(g.isTrackSupported(i)){
                Format f=g.getTrackFormat(i);boolean selected=g.isTrackSelected(i);
                if(selected)active=options.size();
                String name=title(f,type);
                String detail="";
                if(!subs){
                    String mode=selected && actual!=null && !actual.isEmpty()?actual:AudioModes.expected(f,caps,AudioModes.compatible(c));
                    detail=AudioModes.description(f,mode,true);
                }
                labels.add(new TvMenu.Item(name,detail,subs?R.drawable.ic_captions:R.drawable.ic_audio_track,!subs));
                String k=name+"|"+detail;counts.put(k,counts.getOrDefault(k,0)+1);
                signatures.add(signature(f));options.add(new TrackSelectionOverride(g.getMediaTrackGroup(),i));
            }
        }
        Map<String,Integer> seen=new HashMap<>();
        for(int i=0;i<labels.size();i++){
            TvMenu.Item item=labels.get(i);String k=item.title+"|"+item.detail;
            if(counts.getOrDefault(k,0)>1){
                int n=seen.getOrDefault(k,0)+1;seen.put(k,n);
                labels.set(i,new TvMenu.Item(item.title+" · "+n,item.detail,item.icon,item.wrapTitle));
            }
        }
        String name=subs?"Субтитры":"Звуковая дорожка";
        if(options.isEmpty() || (subs && options.size()==1)){android.widget.Toast.makeText(c,
                subs?"У этого видео нет доступных субтитров":"Дорожки ещё загружаются",android.widget.Toast.LENGTH_SHORT).show();onClose.run();return;}
        TvMenu.show(c,name,subs?R.drawable.ic_captions:R.drawable.ic_sound,labels,active,i->{
            if(subs)restoreText=false;else restoreAudio=false;
            history.track(type,signatures.get(i));apply(player,type,options.get(i));
        },onClose);
    }
}

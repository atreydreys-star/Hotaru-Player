package ru.vlad.valerioncinema;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Incoming lists keep the caller's order and the exact item URLs used to report results. */
final class EpisodeQueue {
    private static final Pattern CODE=Pattern.compile("(?iu)(?<![\\p{L}\\d])s(\\d{1,3})[ ._-]*e(\\d{1,4})(?!\\d)|(?<![\\p{L}\\d])(\\d{1,3})x(\\d{1,4})(?!\\d)");
    private static final Pattern SEASON=Pattern.compile("(?iu)(?:сезон|season)\\s*(\\d{1,3})|(\\d{1,3})\\s*сезон");
    private static final Pattern EPISODE=Pattern.compile("(?iu)(?:серия|эпизод|episode)\\s*(\\d{1,4})|(\\d{1,4})\\s*(?:серия|эпизод)");
    static final class Item {
        final Uri uri;
        final String name, identity;
        Item(Uri uri,String name,String identity){this.uri=uri;this.name=name;this.identity=identity;}
    }
    final ArrayList<Item> items=new ArrayList<>();
    int index;
    Item current(){return items.get(index);}
    boolean hasNext(){return index+1<items.size();}
    static boolean valid(Uri u){return u!=null && ("http".equals(u.getScheme()) || "https".equals(u.getScheme()) || "content".equals(u.getScheme()) || "file".equals(u.getScheme()));}

    static EpisodeQueue single(Uri uri,String title){
        EpisodeQueue q=new EpisodeQueue();q.items.add(new Item(uri,title,null));return q;
    }
    private static Object at(Object container,int index){
        if(container instanceof List){List<?> a=(List<?>)container;return index<a.size()?a.get(index):null;}
        return container!=null && container.getClass().isArray() && index<Array.getLength(container)?Array.get(container,index):null;
    }
    private static String text(Object value){return value instanceof CharSequence?value.toString().trim():"";}
    private static String value(Bundle b,String... keys){
        if(b!=null)for(String k:keys){String s=text(b.get(k));if(WatchHistory.providerTitle(s))return s;}
        return "";
    }
    private static String number(Pattern pattern,String input){
        Matcher m=pattern.matcher(input);if(!m.find())return "";
        return Integer.toString(Integer.parseInt(m.group(1)!=null?m.group(1):m.group(2)));
    }
    private static String label(String raw,String show,String season,String episode){
        String value=raw;
        Matcher code=CODE.matcher(value);
        if(code.find()){
            season=Integer.toString(Integer.parseInt(code.group(1)!=null?code.group(1):code.group(3)));
            episode=Integer.toString(Integer.parseInt(code.group(2)!=null?code.group(2):code.group(4)));
            value=code.replaceFirst(" ").replaceAll("^[ ._·|:—–-]+|[ ._·|:—–-]+$","").trim();
        }else{
            if(season.isEmpty())season=number(SEASON,value);
            if(episode.isEmpty())episode=number(EPISODE,value);
            if(!episode.isEmpty() || !season.isEmpty())
                value=EPISODE.matcher(SEASON.matcher(value).replaceAll(" ")).replaceAll(" ").replaceAll("^[ ._·|:—–-]+|[ ._·|:—–-]+$","").trim();
        }
        String name=value;
        if(!show.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(show.toLowerCase(Locale.ROOT)))
            name=name.isEmpty()?show:show+" · "+name;
        if(!season.isEmpty())name=join(name,"Сезон "+season);
        if(!episode.isEmpty())name=join(name,"Серия "+episode);
        return name.isEmpty()?raw:name;
    }
    private static String join(String a,String b){return a.isEmpty()?b:a+" · "+b;}
    private static String positive(Object item){
        if(item==null)return "";String s=item.toString();
        return s.matches("\\d{1,4}")?Integer.toString(Integer.parseInt(s)):"";
    }
    // VoKino uses the media selector h for season/episode, independently of the access token.
    static String[] episodeNumbers(Uri u){
        String[] n={"",""};
        String host=u.getHost();
        if(host==null || !host.toLowerCase(Locale.ROOT).matches("api\\.vokino\\.(org|co|tv|pro)") || !u.isHierarchical())return n;
        String h=u.getQueryParameter("h");
        if(h==null || h.length()>4096)return n;
        try{
            byte[] bytes=Base64.decode(h.replace('-','+').replace('_','/'),Base64.DEFAULT);
            JSONObject media=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            n[0]=positive(media.opt("season"));n[1]=positive(media.opt("episode"));
        }catch(IllegalArgumentException | JSONException ignored){}
        return n;
    }
    private static String episodeLabel(Uri u,String raw,String show,Object s,Object e){
        String season=positive(s),episode=positive(e);
        if(season.isEmpty() || episode.isEmpty()){
            String[] media=episodeNumbers(u);
            if(season.isEmpty())season=media[0];
            if(episode.isEmpty())episode=media[1];
        }
        return label((!season.isEmpty() || !episode.isEmpty()) && !WatchHistory.providerTitle(raw)?"":raw,show,season,episode);
    }
    static EpisodeQueue from(Intent intent,WatchHistory history){
        Bundle b=intent.getExtras()==null?Bundle.EMPTY:intent.getExtras();
        Uri active=intent.getData();
        Object files=b.get("video_list"),names=b.get("video_list.name");
        if(files==null){files=b.get("asusfilelist");names=b.get("asusnamelist");}
        String top=value(b,"title","forcename",Intent.EXTRA_TITLE,"mediaTitle","name","filename",Intent.EXTRA_SUBJECT);
        String show=value(b,"seriesTitle","showTitle","tvshow");
        EpisodeQueue q=new EpisodeQueue(); boolean found=false;
        for(int i=0;;i++){
            int size=files instanceof List?((List<?>)files).size():files!=null && files.getClass().isArray()?Array.getLength(files):0;
            if(i>=size)break;
            Object entry=at(files,i);
            Uri u=entry instanceof Uri?(Uri)entry:Uri.parse(text(entry));if(!valid(u))continue;
            boolean selected=u.equals(active);
            String raw=text(at(names,i));
            if(!WatchHistory.providerTitle(raw))raw=text(at(b.get("video_list.filename"),i));
            if(!WatchHistory.providerTitle(raw))raw=selected && !top.isEmpty()?top:history.knownTitle(u);
            String title=episodeLabel(u,raw,show,at(b.get("video_list.season"),i),at(b.get("video_list.episode"),i));
            String id=text(at(b.get("video_list.ident"),i));
            if(selected && !found){q.index=q.items.size();found=true;}
            q.items.add(new Item(u,title,id.isEmpty()?null:id));
        }
        if(!q.items.isEmpty() && (found || active==null || "application/vnd.gtvbox.filelist".equals(intent.getType())))return q;
        if(!valid(active))return null;
        String raw=top.isEmpty()?history.knownTitle(active):top;
        return single(active,episodeLabel(active,raw,show,b.get("season"),b.get("episode")));
    }
    String serialize(){
        JSONArray a=new JSONArray();
        for(Item i:items)a.put(new JSONArray().put(i.uri.toString()).put(i.name).put(i.identity));
        return a.toString();
    }
    static EpisodeQueue restore(String json,Uri active){
        if(json==null || active==null)return null;
        try{
            EpisodeQueue q=new EpisodeQueue();JSONArray a=new JSONArray(json);boolean match=false;
            for(int n=0;n<a.length();n++){
                JSONArray row=a.getJSONArray(n);Uri uri=Uri.parse(row.getString(0));if(!valid(uri))return null;
                if(uri.equals(active) && !match){q.index=n;match=true;}
                q.items.add(new Item(uri,row.getString(1),row.isNull(2)?null:row.getString(2)));
            }
            return match?q:null;
        }catch(JSONException | RuntimeException ignored){return null;}
    }
}

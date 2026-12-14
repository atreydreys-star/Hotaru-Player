package ru.vlad.valerioncinema;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Locale;

/** On-device bookmarks. The original URL stays in the app's private storage. */
final class WatchHistory {
    private final SharedPreferences data;
    final RecentPlays recent;
    private String key;
    private String sourceKey;
    private String catalogKey;
    private long lastWrite;
    private boolean watchedThisRun;

    WatchHistory(Context context) {
        data = context.getSharedPreferences("watch", Context.MODE_PRIVATE);
        recent=new RecentPlays(context);
        String last=data.getString("last.uri",null);
        if(last!=null && recent.latest()==null){
            Uri u=Uri.parse(last);
            if(EpisodeQueue.valid(u)){
                EpisodeQueue old=EpisodeQueue.restore(data.getString("last.queue",null),u);
                String name=data.getString("last.title","Фильм");
                if(old==null)old=EpisodeQueue.single(u,name);
                String k=itemKey(old.current());
                recent.record(k,name,null,"Hotaru",old,true,true);
                data.edit().putLong(k+".position",data.getLong("last.position",bookmark(old.current())))
                        .putLong(k+".duration",data.getLong("last.duration",0)).apply();
            }
        }
        if(data.contains("last.title"))data.edit().remove("last.uri").remove("last.title").remove("last.duration")
                .remove("last.position").remove("last.queue").apply();
    }
    long progress(RecentPlays.Entry e){return e==null?0:data.getLong(e.key+".position",0);}
    long length(RecentPlays.Entry e){return e==null?0:data.getLong(e.key+".duration",0);}
    boolean watched(RecentPlays.Entry e){return e!=null && data.getBoolean(e.key+".watched",false);}
    void duration(long value) { if(value>0 && data.getLong(key+".duration",0)!=value)data.edit().putLong(key+".duration",value).apply(); }
    boolean zoom() { return data.getBoolean("zoom", false); }
    void zoom(boolean value) { data.edit().putBoolean("zoom", value).apply(); }
    boolean autoplay(){return data.getBoolean("episodes.autoplay",true);}
    void autoplay(boolean value){data.edit().putBoolean("episodes.autoplay",value).apply();}
    EpisodeQueue lastQueue(Uri u){
        for(RecentPlays.Entry e:recent.entries())if(u.toString().equals(e.uri))return e.queue();
        return null;
    }
    void clear(){
        recent.clear();
        data.edit().clear().putBoolean("episodes.autoplay",autoplay()).putBoolean("zoom",zoom()).apply();
    }

    static boolean humanTitle(String s) {
        if (s == null) return false;
        String value = s.trim();
        if (value.isEmpty() || value.length() > 200 || value.contains("://") || value.contains("?")) return false;
        String stem = value.replaceFirst("(?i)\\.(mkv|mp4|webm|m4v|avi|mov|ts)$", "");
        if (stem.matches("(?i)[a-f0-9_-]{20,}") || stem.matches("[a-zA-Z0-9_-]{40,}")) return false;
        return (stem.matches("(?su).*\\p{L}.*") || stem.matches("\\d{1,6}")) && !"Фильм".equals(value);
    }
    static String contentHash(Uri uri) {
        String leaf=uri.getLastPathSegment();
        if(leaf==null)return null;
        String hash=leaf.replaceFirst("(?i)\\.[a-z0-9]{2,5}$","");
        return hash.matches("(?i)([a-f0-9]{32}|[a-f0-9]{40}|[a-f0-9]{64}|[a-f0-9]{128})")
                ? hash.toLowerCase(java.util.Locale.ROOT) : null;
    }
    static boolean providerTitle(String value){
        if(!humanTitle(value))return false;
        String stem=value.trim().replaceFirst("(?i)\\.(mp4|mkv|m3u8|mpd|webm|ts)$","");
        return !stem.matches("(?i)stream|index|master|video|videoplayback|playlist");
    }
    private static String sourceKey(Uri uri) {
        // Some providers rotate the signed parent path while keeping a content hash as the file name.
        String hash=contentHash(uri);
        String id=hash==null ? uri.buildUpon().fragment(null).build().toString() : "hash/"+hash;
        return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString();
    }
    static String digest(String value){
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)).toString();
    }
    private String itemKey(EpisodeQueue.Item item){
        Uri u=item.uri;
        String host=u.getHost()==null?"":u.getHost().toLowerCase(Locale.ROOT);
        if(item.identity!=null)return digest(host+"|id|"+item.identity);
        String linked=data.getString("item."+sourceKey(u),null);
        if(linked!=null)return linked;
        if(host.matches("api\\.vokino\\.(org|co|tv|pro)") && u.getPath()!=null){
            String path=u.getPath();
            if(path.matches(".*/[a-fA-F0-9]{20,64}/[^/]+")){
                String[] n=EpisodeQueue.episodeNumbers(u);
                if(!n[1].isEmpty())return digest("vokino|"+path+"|s"+n[0]+"e"+n[1]);
                if(providerTitle(item.name))return digest("vokino|"+path+"|"+item.name.toLowerCase(Locale.ROOT));
                if(u.getQueryParameter("h")!=null)return digest("vokino|"+path+"|"+u.getQueryParameter("h"));
            }
        }
        return sourceKey(u);
    }
    long bookmark(EpisodeQueue.Item item){
        return data.getLong(itemKey(item)+".position",data.getLong(sourceKey(item.uri)+".position",0));
    }
    boolean watched(EpisodeQueue.Item item){return data.getBoolean(itemKey(item)+".watched",false);}
    boolean watchedThisRun(){return watchedThisRun;}
    static boolean nearEnd(long at,long length){return ResumePoint.nearEnd(at,length);}
    String knownTitle(Uri uri) {
        String known=data.getString("title."+sourceKey(uri),null);
        if(humanTitle(known) && (data.getBoolean("manual."+sourceKey(uri),false) || providerTitle(known)))return known;
        RecentPlays.Entry previous=recent.latest();
        if(previous!=null && previous.uri!=null && sourceKey(Uri.parse(previous.uri)).equals(sourceKey(uri))
                && providerTitle(previous.name))return previous.name;
        if(uri.isHierarchical())for(String k:new String[]{"title","name","filename","dn"}){
            String name=uri.getQueryParameter(k);if(providerTitle(name))return name;
        }
        String name = uri.getLastPathSegment();
        if (providerTitle(name) && name.matches("(?iu).+\\.(mkv|mp4|webm|m4v|avi|mov|ts)"))
            return name.substring(0, name.lastIndexOf('.')).replace('_', ' ');
        return "Фильм";
    }
    long select(EpisodeQueue q,String title,long requested,boolean canReopen,boolean keepList,
                String source,String label,boolean fromCatalog) {
        EpisodeQueue.Item item=q.current();
        Uri uri=item.uri;
        sourceKey = sourceKey(uri);
        key = itemKey(item);
        catalogKey=key+".catalog."+digest(source==null?"":source);
        watchedThisRun=false;
        SharedPreferences.Editor edit=data.edit();
        if(humanTitle(title))edit.putString("title."+sourceKey,title);
        if(item.identity==null && !key.equals(sourceKey))edit.putString("item."+sourceKey,key);
        long local=data.getLong(key+".position",data.getLong(sourceKey+".position",-1));
        long start=fromCatalog ? ResumePoint.choose(local,requested,data.getLong(catalogKey+".in",-1),
                data.getLong(catalogKey+".out",-1)) : requested>0?requested:Math.max(0,local);
        if(fromCatalog && requested>0)edit.putLong(catalogKey+".in",requested);
        lastWrite = start;
        edit.putLong(key+".position",start).apply();
        recent.record(key,title,source,label,q,canReopen,keepList);
        return start;
    }
    void returned(long value){if(catalogKey!=null)data.edit().putLong(catalogKey+".out",value).apply();}
    void rename(String name) {
        data.edit().putString("title."+sourceKey,name).putBoolean("manual."+sourceKey,true).apply();
        recent.rename(key,name);
    }
    void position(long value, boolean force) {
        if (key == null || watchedThisRun || (!force && Math.abs(value - lastWrite) < 5000)) return;
        lastWrite = value;
        data.edit().putLong(key + ".position", Math.max(0,value)).apply();
    }
    void seek(long value,long length){
        if(length>0 && !nearEnd(value,length))watchedThisRun=false;
        position(value,true);
    }
    void finished() {
        if(key==null || watchedThisRun)return;
        watchedThisRun=true;lastWrite=0;
        data.edit().putLong(key+".position",0).putBoolean(key+".watched",true).apply();
    }
    String track(int type) { return data.getString(key + ".track." + type, null); }
    void track(int type, String signature) {
        data.edit().putString(key + ".track." + type, signature).apply();
    }
}

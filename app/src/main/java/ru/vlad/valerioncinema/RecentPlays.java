package ru.vlad.valerioncinema;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bounded private list. Large playlists stay out of the frequently updated bookmark file. */
final class RecentPlays {
    private static final int LIMIT=20, MAX_LIST_BYTES=256*1024;
    private final SharedPreferences store;

    final class Entry {
        final String key,name,source,label,uri;
        Entry(String k){
            key=k;
            name=store.getString(k+".name","Фильм");
            source=store.getString(k+".source",null);
            label=store.getString(k+".label","Hotaru");
            uri=store.getString(k+".uri",null);
        }
        EpisodeQueue queue(){
            if(uri==null)return null;
            Uri active=Uri.parse(uri);
            if(!EpisodeQueue.valid(active))return null;
            String list=store.getString(key+".list",null);
            EpisodeQueue q=list==null?null:EpisodeQueue.restore(store.getString("list."+list,null),active);
            if(q==null)q=EpisodeQueue.single(active,name);
            q.items.set(q.index,new EpisodeQueue.Item(active,name,store.getString(key+".id",null)));
            return q;
        }
    }
    RecentPlays(Context context){store=context.getSharedPreferences("recent_plays",Context.MODE_PRIVATE);}
    private ArrayList<String> keys(){
        String order=store.getString("order","");
        return order.isEmpty()?new ArrayList<>():new ArrayList<>(Arrays.asList(order.split(",")));
    }
    Entry latest(){
        List<String> order=keys();
        return order.isEmpty()?null:new Entry(order.get(0));
    }
    List<Entry> entries(){
        ArrayList<Entry> result=new ArrayList<>();
        for(String key:keys())result.add(new Entry(key));
        return result;
    }
    void record(String key,String name,String source,String label,EpisodeQueue q,boolean reopen,boolean keepList){
        ArrayList<String> order=keys();
        order.remove(key);order.add(0,key);
        SharedPreferences.Editor edit=store.edit();
        if(order.size()>LIMIT){
            String oldest=order.remove(order.size()-1);
            for(String suffix:new String[]{".name",".source",".label",".uri",".list",".id"})edit.remove(oldest+suffix);
        }
        String list=null;
        if(keepList && reopen && q.items.size()>1){
            String json=q.serialize();
            if(json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=MAX_LIST_BYTES){
                list=WatchHistory.digest(json);
                edit.putString("list."+list,json);
            }
        }
        Set<String> used=new HashSet<>();
        for(String k:order)used.add(k.equals(key)?list:store.getString(k+".list",null));
        for(String k:store.getAll().keySet())
            if(k.startsWith("list.") && !used.contains(k.substring(5)))edit.remove(k);
        edit.putString("order",String.join(",",order)).putString(key+".name",name)
                .putString(key+".source",source).putString(key+".label",label)
                .putString(key+".uri",reopen?q.current().uri.toString():null)
                .putString(key+".id",reopen?q.current().identity:null).putString(key+".list",list).apply();
    }
    void rename(String key,String name){store.edit().putString(key+".name",name).apply();}
    void clear(){store.edit().clear().apply();}
}

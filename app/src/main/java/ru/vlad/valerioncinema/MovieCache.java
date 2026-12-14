package ru.vlad.valerioncinema;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import androidx.media3.common.C;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** One shared disk limit for recent playback and read-ahead. */
final class MovieCache implements AutoCloseable {
    private static final long CHUNK=CacheBudget.CHUNK;
    private static final String TAG="ValerionCache";
    private static final Executor maintenance=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"Hotaru disk maintenance");t.setDaemon(true);return t;
    });
    private static volatile CacheBudget budget=CacheBudget.DEFAULT;
    private static final MovieEvictor evictor=new MovieEvictor(budget.bytes);
    private static SimpleCache store;
    private static File cacheDir;
    private static synchronized SimpleCache store(Context ctx) {
        if(store==null){
            Context app=ctx.getApplicationContext();
            budget=PlayerSettings.budget(app);
            evictor.resize(budget);
            cacheDir=app.getCacheDir();
            store=new SimpleCache(new File(cacheDir,"movies"),evictor,
                    new StandaloneDatabaseProvider(app));
            applyLimit(measure(store).limit(budget),null);
        }
        return store;
    }
    static CacheSpace space(Context context){return measure(store(context));}
    private static CacheSpace measure(SimpleCache disk){
        long used=disk.getCacheSpace();
        long free=cacheDir.getUsableSpace();
        return new CacheSpace(free,used);
    }
    static synchronized void configure(Context ctx, CacheBudget b, MovieCache current) {
        PlayerSettings.saveBudget(ctx,b);
        SimpleCache disk=store(ctx);
        applyLimit(measure(disk).limit(b),current);
    }
    private static synchronized void applyLimit(CacheBudget b,MovieCache current){
        if(b.bytes==budget.bytes && b.seconds==budget.seconds)return;
        budget=b;
        evictor.resize(b);
        if(current!=null){
            CacheWriter old=current.job;
            if(old!=null)old.cancel();
            synchronized(current.gate){current.gate.notifyAll();}
        }
        maintenance.execute(()->evictor.trim(store));
    }
    long fileBytes(){return end;}
    long diskUsage(){return cache.getCacheSpace();}
    final DataSource.Factory factory=WatchingSource::new;
    final Mp4TrackNames trackNames=new Mp4TrackNames();
    private final Uri movie;
    private final SimpleCache cache;
    private final MovieHttp movieHttp;
    private final MovieExtractors extractors;
    private final CacheDataSource.Factory writer, reader, segmentWriter;
    private final DefaultDataSource.Factory upstream;
    private final CacheKeyFactory keys;
    private final boolean network, progressive;
    private final Object gate=new Object();
    private final AtomicLong diskReads=new AtomicLong(), networkReads=new AtomicLong();
    private volatile long position=-1,end=C.LENGTH_UNSET,jobStart=-1,lastLog;
    private long lastSpaceCheck;
    private volatile boolean closed, sequential, playbackReady;
    private volatile String key;
    private volatile MovieEvictor.Window protectedWindow;
    private volatile CacheWriter job;
    private volatile boolean writingAuxiliary;
    private Thread worker;
    private final TransferListener meter=new TransferListener(){
        @Override public void onTransferInitializing(DataSource s,DataSpec d,boolean net){}
        @Override public void onTransferStart(DataSource s,DataSpec d,boolean net){}
        @Override public void onBytesTransferred(DataSource s,DataSpec d,boolean net,int n){
            if(net)networkReads.addAndGet(n);else diskReads.addAndGet(n);
        }
        @Override public void onTransferEnd(DataSource s,DataSpec d,boolean net){}
    };

    MovieCache(Context ctx,Uri movie,Map<String,String> headers){
        this.movie=movie;
        network="http".equals(movie.getScheme()) || "https".equals(movie.getScheme());
        String leaf=movie.getLastPathSegment();
        String name=leaf==null?"":leaf.toLowerCase(java.util.Locale.ROOT);
        progressive=network && !name.endsWith(".m3u8") && !name.endsWith(".mpd");
        cache=store(ctx);
        CacheBudget requested=PlayerSettings.budget(ctx);
        applyLimit(measure(cache).limit(requested),null);
        lastSpaceCheck=SystemClock.elapsedRealtime();
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setUserAgent(MovieHttp.AGENT)
                .setDefaultRequestProperties(headers).setConnectTimeoutMs(10000).setReadTimeoutMs(18000);
        upstream=new DefaultDataSource.Factory(ctx,http);
        movieHttp=new MovieHttp(movie,headers);
        extractors=new MovieExtractors(movieHttp);
        String hash=WatchHistory.contentHash(movie);
        keys=spec->spec.key==null && hash!=null && movie.equals(spec.uri)?"file/"+hash:CacheKeyFactory.DEFAULT.buildCacheKey(spec);
        CacheDataSink.Factory sink=new CacheDataSink.Factory().setCache(cache).setFragmentSize(CHUNK);
        writer=new CacheDataSource.Factory().setCache(cache).setCacheKeyFactory(keys)
                .setUpstreamDataSourceFactory(movieHttp).setCacheWriteDataSinkFactory(sink);
        reader=new CacheDataSource.Factory().setCache(cache).setCacheKeyFactory(keys)
                .setUpstreamDataSourceFactory(()->new TeeDataSource(movieHttp.createDataSource(),
                        new PlaybackCacheSink(cache,sink,(int)CHUNK,()->!closed && budget.bytes>0 && movieHttp.supportsRanges())))
                .setCacheWriteDataSinkFactory(null)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
        segmentWriter=new CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream)
                .setCacheWriteDataSinkFactory(sink).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }
    DefaultMediaSourceFactory mediaSources(){
        return progressive ? new DefaultMediaSourceFactory(factory,extractors) : new DefaultMediaSourceFactory(factory);
    }
    private synchronized void start(DataSpec spec,long reported){
        if(closed || worker!=null || sequential || budget.bytes==0)return;
        boolean bounded=spec.length!=C.LENGTH_UNSET;
        if(bounded && !movieHttp.supportsRanges() && movieHttp.length()<0)return;
        if(!movieHttp.supportsRanges()){
            try{movieHttp.probe();}catch(IOException e){Log.d(TAG,"Range probe unavailable");}
        }
        long total=movieHttp.length();
        if(total<=0 && !bounded)total=reported;
        if(!movieHttp.supportsRanges() || total<=0){
            if(!bounded || !movieHttp.supportsRanges())sequential=true;
            return;
        }
        end=total;key=keys.buildCacheKey(spec);
        MovieEvictor.Window window;
        synchronized(MovieCache.class){
            window=new MovieEvictor.Window(key,position,budget.capacity,budget.backLimit);
            protectedWindow=window;evictor.protect(window);
        }
        worker=new Thread(()->prefetch(spec,window),"Valerion read-ahead");worker.setDaemon(true);worker.start();
        Log.i(TAG,"Range prefetch active, disk limit "+budget.bytes);
    }
    private void cursor(long value,boolean newRequest){
        long old=position;
        position=value;
        MovieEvictor.Window w=protectedWindow;
        if(w!=null){
            if(w.indexed){
                if(newRequest && w.observe(value)){
                    CacheWriter active=job;if(active!=null)active.cancel();
                    synchronized(gate){gate.notifyAll();}
                }
                return;
            }
            w.readerPosition=value;
        }
        if(!newRequest || old==value)return;
        CacheWriter active=job;
        if(active!=null && (jobStart+CHUNK<value || jobStart>value+budget.capacity || Math.abs(value-old)>2*CHUNK))
            active.cancel();
        synchronized(gate){gate.notifyAll();}
    }
    void onSeek(){
        playbackReady=false;
        MovieEvictor.Window w=protectedWindow;
        if(w!=null)w.resetAuxiliary();
        CacheWriter active=job;
        if(active!=null)active.cancel();
    }
    private long contiguous(long at,long window){
        String current=key;
        return current==null || window<=0?0:Math.max(0,cache.getCachedLength(current,at,window));
    }
    private boolean diagnosticDue(long now){return now-lastLog>=3500 && Log.isLoggable(TAG,Log.DEBUG);}
    void playbackBuffer(boolean ready,boolean playing,boolean loading,long aheadMs,long playMs,long durationMs){
        long now=SystemClock.elapsedRealtime();
        if(network && now-lastSpaceCheck>=10000){
            lastSpaceCheck=now;
            maintenance.execute(()->{
                if(closed)return;
                CacheSpace space=measure(cache);
                synchronized(MovieCache.class){
                    if(!closed && !space.fits(budget))applyLimit(space.limit(budget),this);
                }
            });
        }
        MovieEvictor.Window window=protectedWindow;
        if(window!=null && durationMs>0){
            MovieTimeIndex index=extractors.index;
            long from=Math.max(0,playMs-budget.backMs());
            if(index!=null){
                long readyUntil=Math.min(durationMs,playMs+Math.max(0,aheadMs));
                long played=index.byteAtOrBefore(playMs);
                long buffered=Math.max(played,index.byteAtOrBefore(readyUntil));
                long upper=index.byteAtOrAfter(Math.min(durationMs,readyUntil+1000),end);
                window.video(played,buffered,upper,position,index.byteAtOrBefore(from));
            }
            else{
                // No byte/time index. Estimate only the retention budget; the timeline still uses real buffered time.
                double bytesPerMs=end/(double)durationMs;
                long queued=(long)(Math.max(0,Math.min(aheadMs,BufferStatus.TARGET_MS))*bytesPerMs);
                window.playByte=Math.max(0,window.readerPosition-queued);
                window.rewindFloor=Math.max(0,window.playByte-(long)((playMs-from)*bytesPerMs));
            }
        }
        if(diagnosticDue(SystemClock.elapsedRealtime()))indicator(playMs,aheadMs,durationMs>0?durationMs-playMs:-1);
        boolean prefetch=BufferStatus.canPrefetch(ready,playing,loading,aheadMs,playbackReady);
        if(playbackReady==prefetch)return;
        playbackReady=prefetch;
        if(!prefetch && !writingAuxiliary){CacheWriter active=job;if(active!=null)active.cancel();}
        synchronized(gate){gate.notifyAll();}
    }
    private void prefetch(DataSpec source,MovieEvictor.Window protectedRange){
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        byte[] scratch=new byte[128*1024];
        while(!closed){
            CacheBudget requestBudget=budget;
            if(requestBudget.bytes==0){waitForReader(1000);continue;}
            long side=protectedRange.auxiliary;
            long sideLimit=side<0?0:Math.max(0,Math.min(end-side,protectedRange.auxiliaryAhead()));
            long sideBytes=sideLimit==0?0:contiguous(side,sideLimit);
            boolean auxiliary=sideLimit>0 && sideBytes<Math.min(sideLimit,protectedRange.auxiliaryAhead()*3/4);
            if(!playbackReady && !auxiliary){waitForReader(300);continue;}
            long at=auxiliary?side:protectedRange.readerPosition;
            long window=auxiliary?sideLimit:protectedRange.forwardLength(cache,at,end);
            long present=auxiliary?sideBytes:contiguous(at,window);
            if(window<=present){waitForReader(400);continue;}
            long next=at+present;
            long batch=auxiliary?2*CHUNK:side>=0?4*CHUNK:MovieHttp.REQUEST_BYTES;
            long length=Math.min(batch,window-present);
            if(!auxiliary && length<CHUNK && at+window<end && present>0){waitForReader(300);continue;}
            long span=cache.getCachedLength(key,next,length);
            if(span>0)continue;
            length=Math.min(length,-span);
            try{
                DataSpec range=source.buildUpon().setPosition(next).setLength(length).setKey(key)
                        .setFlags(source.flags|DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION).build();
                CacheWriter active=new CacheWriter(writer.createDataSourceForDownloading(),range,scratch,null);
                writingAuxiliary=auxiliary;jobStart=next;job=active;
                if(closed)return;
                if(budget!=requestBudget || (auxiliary?protectedRange.auxiliary<0:!playbackReady))continue;
                active.cache();
            }catch(IOException | IllegalStateException e){
                if(!closed && (auxiliary || Math.abs(protectedRange.readerPosition-at)<CHUNK))waitForReader(450);
            }finally{job=null;jobStart=-1;writingAuxiliary=false;}
        }
    }
    private void waitForReader(long ms){
        synchronized(gate){if(!closed)try{gate.wait(ms);}catch(InterruptedException ignored){}}
    }
    String indicator(long playMs,long memoryAheadMs,long remainingMs){
        if(!network)return "";
        String current=key;
        long total=end;
        MovieTimeIndex index=extractors.index;
        long from=index==null?total:index.byteAtOrAfter(playMs,total);
        long capacity=current==null?0:Math.max(0,Math.min(budget.bytes,total-from));
        long stored=capacity>0?cache.getCachedBytes(current,from,capacity):0;
        String status=BufferStatus.describe(capacity,stored,memoryAheadMs,remainingMs);
        long now=SystemClock.elapsedRealtime();
        if(diagnosticDue(now)){
            lastLog=now;
            MovieEvictor.Window w=protectedWindow;
            long auxiliary=w==null?-1:w.auxiliary;
            long secondary=auxiliary<0?0:contiguous(auxiliary,w.auxiliaryAhead());
            Log.d(TAG,"cursor="+position+" video="+(w==null?-1:w.readerPosition)+" aux="+(w==null?-1:w.auxiliary)
                    +" auxAhead="+secondary+" stored="+stored+" capacity="+capacity+" diskRead="+diskReads.get()
                    +" networkRead="+networkReads.get()+" bufferedMs="+memoryAheadMs);
        }
        return status;
    }
    long[] downloadedTimes(){
        MovieTimeIndex index=extractors.index;
        String current=key;
        if(index==null || current==null)return MovieTimeIndex.EMPTY;
        return index.downloaded(cache.getCachedSpans(current),end);
    }
    @Override public synchronized void close(){
        closed=true;CacheWriter active=job;if(active!=null)active.cancel();
        evictor.release(protectedWindow);
        synchronized(gate){gate.notifyAll();}
        if(worker!=null)worker.interrupt();
    }
    private final class WatchingSource implements DataSource{
        final ArrayList<TransferListener> listeners=new ArrayList<>();
        DataSource data;boolean tracking,readNames;long offset;
        @Override public void addTransferListener(TransferListener l){listeners.add(l);if(data!=null)data.addTransferListener(l);}
        private void listen(){for(TransferListener l:listeners)data.addTransferListener(l);if(network)data.addTransferListener(meter);}
        @Override public long open(DataSpec spec)throws IOException{
            tracking=progressive && movie.equals(spec.uri) && spec.httpMethod==DataSpec.HTTP_METHOD_GET;
            readNames=!trackNames.finished() && movie.equals(spec.uri) && spec.httpMethod==DataSpec.HTTP_METHOD_GET;
            offset=spec.position;
            boolean remote="https".equals(spec.uri.getScheme()) || "http".equals(spec.uri.getScheme());
            boolean readOnly=tracking && !sequential;
            if(tracking)cursor(offset,true);
            boolean bypass=budget.bytes==0;
            data=bypass && tracking?movieHttp.createDataSource():!remote || bypass?upstream.createDataSource():!tracking?segmentWriter.createDataSource():
                    readOnly?reader.createDataSource():writer.createDataSource();
            listen();
            DataSpec writable=remote?spec.buildUpon().setFlags(spec.flags|DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION).build():spec;
            long remaining=data.open(readOnly?spec:writable);
            if(tracking && !bypass){
                start(spec,remaining<0?C.LENGTH_UNSET:offset+remaining);
                if(readOnly && sequential){
                    data.close();data=writer.createDataSource();listen();remaining=data.open(writable);
                }
            }
            return remaining;
        }
        @Override public int read(byte[] b,int off,int len)throws IOException{
            int n=data.read(b,off,len);
            if(n>0){
                if(readNames){trackNames.accept(offset,b,off,n);readNames=!trackNames.finished();}
                offset+=n;
                if(tracking)cursor(offset,false);
            }
            return n;
        }
        @Override public Uri getUri(){return data==null?null:data.getUri();}
        @Override public Map<String,List<String>> getResponseHeaders(){return data==null?Collections.emptyMap():data.getResponseHeaders();}
        @Override public void close()throws IOException{if(data!=null){try{data.close();}finally{data=null;}}}
    }
}

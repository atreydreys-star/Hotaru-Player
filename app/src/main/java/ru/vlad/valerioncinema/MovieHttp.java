package ru.vlad.valerioncinema;

import android.net.Uri;
import android.util.Log;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.TransferListener;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Validates byte positions before delivering a ranged response to the extractor or disk cache. */
final class MovieHttp implements DataSource.Factory {
    static final String AGENT="Hotaru/"+BuildConfig.VERSION_NAME;
    static final long REQUEST_BYTES = 64L * 1024 * 1024;
    private static final Pattern RANGE = Pattern.compile("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)", Pattern.CASE_INSENSITIVE);
    private final DefaultHttpDataSource.Factory transport;
    private final Map<String,String> headers;
    private final Uri movie;
    private volatile Uri resolved;
    private volatile long total = C.LENGTH_UNSET;
    private volatile boolean ranges;

    MovieHttp(Uri movie, Map<String,String> headers) {
        this.movie = movie;
        this.headers = new HashMap<>(headers);
        transport = new DefaultHttpDataSource.Factory().setUserAgent(AGENT)
                .setConnectTimeoutMs(8000).setReadTimeoutMs(20000);
    }
    long length() { return total; }
    boolean supportsRanges() { return ranges; }
    boolean matches(Uri uri) { return movie.equals(uri) || uri.equals(resolved); }
    void probe() throws IOException {
        Source s = new Source();
        try { s.open(new DataSpec.Builder().setUri(movie).setPosition(1).setLength(1).build()); }
        finally { s.close(); }
    }
    @Override public DataSource createDataSource() { return new Source(); }

    private static boolean sameOrigin(Uri a, Uri b) {
        return a.getScheme().equalsIgnoreCase(b.getScheme()) && a.getHost()!=null && b.getHost()!=null
                && a.getHost().equalsIgnoreCase(b.getHost()) && a.getPort()==b.getPort();
    }
    private static String header(Map<String,List<String>> map,String name) {
        for (Map.Entry<String,List<String>> entry : map.entrySet())
            if(name.equalsIgnoreCase(entry.getKey()) && !entry.getValue().isEmpty()) return entry.getValue().get(0);
        return "";
    }
    private Map<String,String> requestHeaders(DataSpec spec, Uri target, String range) {
        Map<String,String> all=new HashMap<>(headers);all.putAll(spec.httpRequestHeaders);
        // A resolved CDN URL may be on another host. Only forward original custom headers to their origin.
        if(!sameOrigin(movie,target)) all.clear();
        all.keySet().removeIf(k->"Range".equalsIgnoreCase(k) || "Accept-Encoding".equalsIgnoreCase(k));
        all.put("Range",range);
        return all;
    }
    private final class Source implements DataSource {
        private final List<TransferListener> listeners=new ArrayList<>();
        private DefaultHttpDataSource wire;
        private DataSpec original;
        private long position, remaining, partRemaining;
        private Uri actual;
        private Map<String,List<String>> response=Collections.emptyMap();
        @Override public void addTransferListener(TransferListener listener) {
            listeners.add(listener); if(wire!=null)wire.addTransferListener(listener);
        }
        @Override public long open(DataSpec spec) throws IOException {
            original=spec;position=spec.position;remaining=spec.length;actual=spec.uri;
            if(total!=C.LENGTH_UNSET && position==total){remaining=0;return 0;}
            openPiece();
            return remaining;
        }
        private void openPiece() throws IOException {
            Uri target=resolved!=null?resolved:movie;
            IOException last=null;
            for(int attempt=0;attempt<3;attempt++) {
                long limit=remaining==C.LENGTH_UNSET?REQUEST_BYTES:Math.min(REQUEST_BYTES,remaining);
                if(total>position)limit=Math.min(limit,total-position);
                if(limit<=0){partRemaining=0;return;}
                String requested="bytes="+position+"-"+(position+limit-1);
                wire=transport.createDataSource();
                for(TransferListener listener:listeners)wire.addTransferListener(listener);
                try{
                    // Supplying Range explicitly lets us inspect a 200 before Media3 tries to discard gigabytes.
                    DataSpec http=original.buildUpon().setUri(target).setPosition(0).setLength(C.LENGTH_UNSET)
                            .setFlags(original.flags & ~DataSpec.FLAG_ALLOW_GZIP)
                            .setHttpRequestHeaders(requestHeaders(original,target,requested)).build();
                    long body=wire.open(http);
                    actual=wire.getUri(); response=wire.getResponseHeaders();
                    int status=wire.getResponseCode();
                    String mime=header(response,"Content-Type").toLowerCase(Locale.ROOT);
                    if(mime.contains("html") || mime.contains("json") || mime.contains("xml") || mime.startsWith("text/"))
                        throw new IOException("Movie request returned a document instead of video");
                    if(status==206) {
                        Matcher m=RANGE.matcher(header(response,"Content-Range").trim());
                        if(!m.matches() || number(m.group(1))!=position)
                            throw new IOException("Incorrect starting byte in movie response");
                        long end=number(m.group(2));
                        if(end<position || (body!=C.LENGTH_UNSET && body!=end-position+1))
                            throw new IOException("Incorrect length in movie response");
                        if(!"*".equals(m.group(3))){
                            long document=number(m.group(3));
                            if(document<=end)throw new IOException("Invalid movie size in Content-Range");
                            total=document;
                        }
                        partRemaining=Math.min(end-position+1,limit);ranges=true;
                    }else if(status==200 && position==0) {
                        if(ranges && limit<body)throw new IOException("Server stopped honoring byte ranges");
                        if(body>=0)total=body;
                        partRemaining=body;
                    }else if(status==200 && !ranges && attempt==2 && body>position && (total<0 || total==body)) {
                        // A genuinely sequential file can still be sought if the server sends the complete document.
                        long skip=position;byte[] scratch=new byte[32768];
                        while(skip>0){int n=wire.read(scratch,0,(int)Math.min(skip,scratch.length));
                            if(n==C.RESULT_END_OF_INPUT)throw new EOFException("Incomplete sequential movie");
                            skip-=n;
                        }
                        total=body;partRemaining=body-position;
                    }else throw new IOException("Server did not return the requested movie range");
                    if(total>=0)remaining=remaining==C.LENGTH_UNSET?Math.max(0,total-position):Math.min(remaining,Math.max(0,total-position));
                    if(actual!=null)resolved=actual;
                    return;
                }catch(IOException e) {
                    last=e;Uri redirected=wire.getUri();
                    int responseCode=wire.getResponseCode();
                    closeWire();
                    if(e instanceof HttpDataSource.InvalidResponseCodeException) {
                        HttpDataSource.InvalidResponseCodeException bad=(HttpDataSource.InvalidResponseCodeException)e;
                        if(bad.responseCode==416 && position==androidx.media3.datasource.HttpUtil.getDocumentSize(header(bad.headerFields,"Content-Range"))){
                            remaining=0;partRemaining=0;return;
                        }
                    }
                    if(Thread.currentThread().isInterrupted())throw e;
                    if(Log.isLoggable("ValerionCache",Log.DEBUG))
                        Log.d("ValerionCache","Retrying movie range at "+position+" attempt "+(attempt+1)+
                                " status="+responseCode+" cause="+(e.getCause()==null?e:e.getCause()).getClass().getSimpleName());
                    if(target.equals(resolved))resolved=null;
                    target=attempt==0 && redirected!=null && !redirected.equals(target)?redirected:movie;
                }
            }
            throw last!=null?last:new IOException("Movie range unavailable");
        }
        @Override public int read(byte[] b,int off,int length) throws IOException {
            if(length==0)return 0;
            if(remaining==0)return C.RESULT_END_OF_INPUT;
            if(partRemaining==0){closeWire();openPiece();if(remaining==0)return C.RESULT_END_OF_INPUT;}
            int want=partRemaining<0?length:(int)Math.min(length,partRemaining);
            if(remaining>=0)want=(int)Math.min(want,remaining);
            int n=wire.read(b,off,want);
            if(n==C.RESULT_END_OF_INPUT) {
                if(partRemaining>0 || remaining>0)throw new EOFException("Movie response ended before its declared range");
                remaining=0;return n;
            }
            position+=n;if(remaining>=0)remaining-=n;if(partRemaining>=0)partRemaining-=n;
            return n;
        }
        @Override public Uri getUri(){return actual;}
        private long number(String value)throws IOException{
            try{return Long.parseLong(value);}catch(NumberFormatException e){throw new IOException("Invalid byte number in Content-Range",e);}
        }
        @Override public Map<String,List<String>> getResponseHeaders(){return response;}
        private void closeWire() throws IOException {if(wire!=null){try{wire.close();}finally{wire=null;}}}
        @Override public void close() throws IOException {closeWire();actual=null;response=Collections.emptyMap();original=null;}
    }
}

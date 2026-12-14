package ru.vlad.valerioncinema;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.util.*;

public final class CinemaActivity extends Activity {
    private static final int DOCUMENT = 10;
    private static final String THEME = "Тема оформления";
    private static final String SLEEP = "Таймер сна";
    private final SleepTimer timer=new SleepTimer();
    private HomeScreen homeScreen;
    private Uri uri;
    private String title, output = "";
    private Format sourceAudio;
    private ProjectorSignal projectorSignal;
    private boolean renderedFrame,restoreOutputs;
    private ExoPlayer player;
    private PlayerView view;
    private MovieCache cache;
    private CinemaPanel panel;
    private WatchHistory history;
    private EpisodeQueue queue;
    private Dialog postPlay;
    private Dialog controlsDialog;
    private Button homeSettings;
    private String sourcePackage;
    private PlayerTheme sourcePalette;
    private TrackMenu trackMenu;
    private MediaSession session;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastPosition, duration;
    private boolean completed, failed;
    private boolean fromHome;
    private final Runnable tick = new Runnable() {
        public void run() {
            if (player != null) { updateStatus(); handler.postDelayed(this, 900); }
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        history = new WatchHistory(this);
        if (saved != null && saved.getString("movie") != null) {
            fromHome=saved.getBoolean("home");
            setSource(saved.containsKey("source.package") ? saved.getString("source.package") : SourceAppearance.caller(this));
            Uri savedUri=Uri.parse(saved.getString("movie"));
            EpisodeQueue restored=EpisodeQueue.from(getIntent(),history);
            int item=saved.getInt("episode.index",-1);
            if(restored==null || item<0 || item>=restored.items.size() || !restored.items.get(item).uri.equals(savedUri)){
                restored=history.lastQueue(savedUri);item=restored==null?0:restored.index;
            }
            if(restored==null)restored=EpisodeQueue.single(savedUri,saved.getString("name"));
            playItem(restored,item,saved.getLong("time"));
            if (!saved.getBoolean("playing", true)) player.pause();
        } else accept(getIntent());
    }
    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if(player!=null && !Intent.ACTION_VIEW.equals(intent.getAction()))return;
        setIntent(intent);
        if(Intent.ACTION_VIEW.equals(intent.getAction()))timer.clear();
        accept(intent);
    }
    private void accept(Intent intent) {
        EpisodeQueue supplied=Intent.ACTION_VIEW.equals(intent.getAction())?EpisodeQueue.from(intent,history):null;
        if(supplied!=null){
            fromHome=false;
            setSource(SourceAppearance.caller(this));
            playItem(supplied,supplied.index,PlaybackReply.position(intent),true);
        } else if (player == null) {
            home();
        }
    }
    private void setSource(String source){
        if(Objects.equals(source,sourcePackage))return;
        sourcePackage=source;
        sourcePalette=SourceAppearance.resolve(this,source);
    }
    PlayerTheme sourceTheme(){return sourcePalette;}
    private static boolean valid(Uri u) {
        if (u == null) return false;
        return Arrays.asList("http", "https", "content", "file").contains(u.getScheme());
    }
    private void home() {
        fromHome=true;setSource(null);uri=null;queue=null;timer.clear();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        RecentPlays.Entry last=history.recent.latest();
        Runnable resume=last==null || last.uri==null?null:()->resume(last);
        homeScreen=new HomeScreen(this,history,resume,this::openFile,this::url,this::recent,()->controls(null));
        homeSettings=homeScreen.settings;
        setContentView(homeScreen);
    }
    private void resume(RecentPlays.Entry entry){
        EpisodeQueue q=entry.queue();
        if(q==null){
            message("Открой это видео снова в приложении «"+entry.label+"». Hotaru запомнил позицию.");
            return;
        }
        setSource(entry.source);
        playItem(q,q.index,history.progress(entry));
    }
    private void recent(){
        List<RecentPlays.Entry> entries=history.recent.entries();
        List<TvMenu.Item> rows=new ArrayList<>();
        for(RecentPlays.Entry e:entries){
            long at=history.progress(e),end=history.length(e);
            boolean seen=history.watched(e) && at==0;
            String status=seen?"Просмотрено":at>0?CinemaPanel.clock(at)+(end>0?" / "+CinemaPanel.clock(end):""):"С начала";
            if(e.uri==null)status+="   ·   Открыть в источнике";
            rows.add(new TvMenu.Item(e.name,e.label+"   ·   "+status,seen?R.drawable.ic_check:
                    e.uri==null?R.drawable.ic_link:R.drawable.ic_play,true));
        }
        rows.add(new TvMenu.Item("Очистить историю","Только на этом устройстве",R.drawable.ic_close));
        controlsDialog=TvMenu.show(this,"История",R.drawable.ic_history,rows,-1,i->{
            controlsDialog=null;
            if(i<entries.size())resume(entries.get(i));else confirmClear();
        },null);
        controlsDialog.setOnCancelListener(d->controlsDialog=null);
    }
    private void confirmClear(){
        List<TvMenu.Item> rows=Arrays.asList(new TvMenu.Item("Отмена","Сохранить историю",R.drawable.ic_back),
                new TvMenu.Item("Очистить","Удалить закладки, названия и выбор дорожек в Hotaru",R.drawable.ic_close));
        controlsDialog=TvMenu.show(this,"Очистить историю?",R.drawable.ic_history,rows,-1,i->{
            controlsDialog=null;
            if(i==0)recent();else{history.clear();home();}
        },null);
        controlsDialog.setOnCancelListener(d->recent());
    }
    private void openFile(){
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"),DOCUMENT);}
        catch(ActivityNotFoundException e){message("На проекторе недоступен выбор файлов.");}
    }
    private void url() {
        int keyboard=android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI;
        TvMenu.edit(this,"Ссылка на видео",R.drawable.ic_link,"",keyboard,"Открыть",s->{
            Uri u=Uri.parse(s);
            if(!valid(u))return "Введи ссылку HTTP или HTTPS.";
            start(u,history.knownTitle(u),0);return null;
        },null);
    }
    private Map<String,String> headers(Uri source) {
        Map<String,String> result=new HashMap<>();
        if (!source.equals(getIntent().getData())) return result;
        Bundle extras=getIntent().getBundleExtra("android.media.intent.extra.HTTP_HEADERS");
        if(extras!=null)for(String k:extras.keySet()){
            Object v=extras.get(k);
            if (v instanceof String && k.matches("[A-Za-z0-9-]+")
                    && ((String)v).indexOf('\r')<0 && ((String)v).indexOf('\n')<0) result.put(k,(String)v);
        }
        return result;
    }
    private void start(Uri u,String name,long requested) {
        playItem(EpisodeQueue.single(u,name),0,requested);
    }
    private void playItem(EpisodeQueue incoming,int index,long requested) {
        playItem(incoming,index,requested,false);
    }
    private void playItem(EpisodeQueue incoming,int index,long requested,boolean externalStart) {
        startItem(incoming,index,requested,externalStart,true);
    }
    private void startItem(EpisodeQueue incoming,int index,long requested,boolean externalStart,boolean allowAc4) {
        dispose();
        homeSettings=null;homeScreen=null;
        queue=incoming;queue.index=index;
        EpisodeQueue.Item item=queue.current();
        Uri u=item.uri;uri=u; title=item.name==null?history.knownTitle(u):item.name; output="";sourceAudio=null;
        renderedFrame=false;restoreOutputs=false;
        projectorSignal=ProjectorSignal.local();
        completed=false;failed=false;duration=0;
        Map<String,String> httpHeaders=headers(u);
        boolean reopen=httpHeaders.isEmpty() && (!"content".equals(u.getScheme())
                || getContentResolver().getPersistedUriPermissions().stream().anyMatch(p->p.isReadPermission() && u.equals(p.getUri())));
        reopen &= getIntent().getBundleExtra("android.media.intent.extra.HTTP_HEADERS")==null;
        boolean persistQueue=reopen;
        for(EpisodeQueue.Item entry:queue.items)if("content".equals(entry.uri.getScheme())
                && getContentResolver().getPersistedUriPermissions().stream().noneMatch(p->p.isReadPermission() && entry.uri.equals(p.getUri())))persistQueue=false;
        String label=SourceAppearance.label(this,sourcePackage,sourcePalette,u);
        lastPosition=history.select(queue,title,requested,reopen,persistQueue,sourcePackage,label,externalStart);
        cache=new MovieCache(this,u,httpHeaders);
        trackMenu=new TrackMenu(history,cache.trackNames);
        DefaultRenderersFactory factory=new DefaultRenderersFactory(this){
            @Override protected void buildAudioRenderers(Context ctx,int mode,
                    androidx.media3.exoplayer.mediacodec.MediaCodecSelector selector,boolean fallback,
                    AudioSink sink,Handler events,androidx.media3.exoplayer.audio.AudioRendererEventListener listener,
                    ArrayList<Renderer> renderers) {
                if(AudioModes.compatible(ctx))renderers.add(new MovieAudioRenderer(events,listener,sink,allowAc4));
                super.buildAudioRenderers(ctx,mode,selector,fallback,sink,events,listener,renderers);
            }
            @Override protected AudioSink buildAudioSink(Context ctx,boolean floatOutput,boolean playbackParams) {
                AudioSink sink=super.buildAudioSink(ctx,false,playbackParams);
                TrackMenu movie=trackMenu;
                return new SurroundSink(sink,s->handler.post(()->{
                    if(trackMenu==movie){output=s;updateStatus();}
                }));
            }
        };
        player=new ExoPlayer.Builder(this,factory)
                .setMediaSourceFactory(cache.mediaSources())
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(15000,BufferStatus.TARGET_MS,2400,6000)
                        .setTargetBufferBytes(48*1024*1024).build()).build();
        player.setAudioAttributes(AudioAttributes.DEFAULT,true);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(0xff000000);
        view=new PlayerView(this);view.setUseController(false);view.setPlayer(player);view.setFocusable(false);
        new CaptionPicker(this).apply(view.getSubtitleView());
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);resize();root.addView(view,new FrameLayout.LayoutParams(-1,-1));
        panel=new CinemaPanel(this,player,title,()->tracks(C.TRACK_TYPE_AUDIO),()->tracks(C.TRACK_TYPE_TEXT),()->controls(null),
                queue.hasNext()?this::nextEpisode:null);
        root.addView(panel,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
        tintBufferIndicator(PlayerTheme.current(this));
        player.addListener(new Player.Listener() {
            @Override public void onTracksChanged(Tracks tracks) {
                if(player==null)return;
                trackMenu.restore(player,tracks);
                sourceAudio=TrackMenu.selectedAudio(tracks);
                updateStatus();
            }
            @Override public void onRenderedFirstFrame(){
                if(!renderedFrame && projectorSignal!=null)projectorSignal.firstFrame();
                renderedFrame=true;updateStatus();
            }
            @Override public void onPlaybackStateChanged(int state){
                if(state==Player.STATE_ENDED && !completed){
                    completed=true;history.finished();
                    if(queue.hasNext() && !timer.atEnd() && !timer.expired(SystemClock.elapsedRealtime()))showUpNext();
                    else leave();
                }else updateStatus();
            }
            @Override public void onIsPlayingChanged(boolean playing){if(panel!=null)panel.playStateChanged();updateStatus();}
            @Override public void onPlayWhenReadyChanged(boolean play,int reason){
                if(play)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else{getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);saveCurrent();}
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo old,Player.PositionInfo next,int reason){
                if(reason==Player.DISCONTINUITY_REASON_SEEK && next.positionMs>=0 && !completed){
                    if(cache!=null)cache.onSeek();
                    history.seek(next.positionMs,duration);
                }
            }
            @Override public void onIsLoadingChanged(boolean loading){updateStatus();}
            @Override public void onMediaMetadataChanged(androidx.media3.common.MediaMetadata metadata){
                if("Фильм".equals(title) && metadata.title!=null && WatchHistory.humanTitle(metadata.title.toString()))
                    rename(metadata.title.toString());
            }
            @Override public void onPlayerError(PlaybackException e){
                // Some AC-4 presentations need the system decoder. Retry this item
                // only once, preserving the selected language and current position.
                if(allowAc4 && e instanceof ExoPlaybackException && player!=null && !isFinishing()){
                    ExoPlaybackException x=(ExoPlaybackException)e;
                    Format f=x.rendererFormat;
                    if(MovieAudioRenderer.NAME.equals(x.rendererName) && f!=null &&
                            MimeTypes.AUDIO_AC4.equals(f.sampleMimeType)){
                        ExoPlayer previous=player;
                        boolean playing=previous.getPlayWhenReady();
                        long at=previous.getCurrentPosition();
                        handler.post(()->{
                            if(player!=previous || isFinishing() || isDestroyed())return;
                            startItem(queue,queue.index,at,false,false);
                            if(!playing)player.pause();
                            message("AC-4 воспроизводится через Android");
                        });
                        return;
                    }
                }
                failed=true;
                android.util.Log.e("ValerionAudio",e.getErrorCodeName());
                if(!isFinishing())playbackError(e);
            }
        });
        session=new MediaSession(this,"ValerionCinema");
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){if(player!=null)player.play();}
            @Override public void onPause(){if(player!=null)player.pause();}
            @Override public void onSeekTo(long ms){if(player!=null)player.seekTo(ms);}
            @Override public void onStop(){leave();}
            @Override public void onSkipToNext(){nextEpisode();}
        });
        session.setActive(true);
        MediaItem.Builder media=new MediaItem.Builder().setUri(u);
        if(WatchHistory.humanTitle(title))
            media.setMediaMetadata(new androidx.media3.common.MediaMetadata.Builder().setTitle(title).build());
        if(u.equals(getIntent().getData())){
            String subtitle=getIntent().getStringExtra("forcedsrt");
            if(subtitle!=null && valid(Uri.parse(subtitle))) media.setSubtitleConfigurations(Collections.singletonList(
                    new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle)).setMimeType(MimeTypes.APPLICATION_SUBRIP)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()));
        }
        player.setMediaItem(media.build(),lastPosition);
        player.prepare();player.play();panel.show(false);handler.post(tick);
    }
    private void updateStatus() {
        if(player==null || panel==null || cache==null)return;
        long elapsed=SystemClock.elapsedRealtime();
        if(timer.expired(elapsed)){
            timer.clear();
            if(completed){if(postPlay!=null)postPlay.dismiss();leave();return;}
            player.pause();saveCurrent();
            if(hasWindowFocus())panel.show(false);
            message("Таймер сна · Видео на паузе");
        }
        long now=player.getCurrentPosition();
        long ms=player.getDuration();
        boolean ready=player.getPlaybackState()==Player.STATE_READY;
        long buffered=player.getTotalBufferedDuration();
        cache.playbackBuffer(ready,player.getPlayWhenReady(),player.isLoading(),buffered,now,ms);
        if(ready){
            lastPosition=now;
            if(player.isPlaying() && WatchHistory.nearEnd(now,player.getDuration()))history.finished();
            if(!completed)history.position(now,false);
        }
        if(ms>0 && ms!=duration && session!=null){
            duration=ms;history.duration(ms);
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION,ms).build());
        }
        if(panel.visible() && panel.isShown() && panel.getWindowVisibility()==View.VISIBLE){
            String mode=renderedFrame && projectorSignal!=null ? projectorSignal.current() : "";
            String video=VideoQuality.describe(player.getVideoFormat(),player.getVideoSize(),mode);
            String route=trackMenu.nowPlaying(sourceAudio,output);
            long left=ms>0?Math.max(0,ms-now):C.TIME_UNSET;
            String indicator=cache.indicator(now,buffered,left);
            String alarm=timer.active()?timer.summary(elapsed,queue.items.size()>1):"";
            panel.update(route.isEmpty()?"Загрузка дорожки…":route,video,indicator,alarm,cache.downloadedTimes());
        }
        if(session!=null)session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|
                        PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_STOP|(queue.hasNext()?PlaybackState.ACTION_SKIP_TO_NEXT:0))
                .setState(player.isPlaying()?PlaybackState.STATE_PLAYING:
                        player.getPlaybackState()==Player.STATE_BUFFERING?PlaybackState.STATE_BUFFERING:PlaybackState.STATE_PAUSED,
                        now,player.isPlaying()?1f:0f).build());
    }
    private void nextEpisode(){
        if(queue!=null && queue.hasNext())playItem(queue,queue.index+1,0);
    }
    private void showUpNext(){
        if(isFinishing() || isDestroyed() || !queue.hasNext())return;
        closeControls();
        postPlay=TvMenu.upNext(this,queue.items.get(queue.index+1).name,history.autoplay(),this::nextEpisode,this::leave);
    }
    private void episodes(){
        panel.menu(true);
        ArrayList<TvMenu.Item> rows=new ArrayList<>();
        for(EpisodeQueue.Item item:queue.items){
            long progress=history.bookmark(item);
            String detail=progress>0?"Продолжить с "+CinemaPanel.clock(progress):history.watched(item)?"Просмотрено":"";
            rows.add(new TvMenu.Item(item.name,detail,history.watched(item)?R.drawable.ic_check:R.drawable.ic_play));
        }
        controlsDialog=TvMenu.show(this,"Серии",R.drawable.ic_next,rows,queue.index,i->{
            finishControls();
            if(i!=queue.index)playItem(queue,i,0);
        },null);
        controlsDialog.setOnCancelListener(d->controls("Серии"));
    }
    private void playbackError(PlaybackException e) {
        closeControls();
        String detail=e.errorCode==PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
                ?"Источник не отдал выбранный фрагмент":"Повторить загрузку с текущего места";
        List<TvMenu.Item> actions=Arrays.asList(new TvMenu.Item("Повторить",detail,R.drawable.ic_restart),
                new TvMenu.Item("Закрыть просмотр","",R.drawable.ic_close));
        TvMenu.show(this,"Просмотр прерван",R.drawable.ic_restart,actions,-1,index->{
            if(index==0 && player!=null){failed=false;player.prepare();player.play();}
            if(index==1)leave();
        },null);
    }
    private void tracks(int type) {
        if(player==null || panel==null)return;
        CinemaPanel owner=panel;
        owner.menu(true);
        if(type==C.TRACK_TYPE_AUDIO)owner.showAudioSummary(false);
        trackMenu.show(this,player,type,output,()->{
            if(panel!=owner)return;
            if(type==C.TRACK_TYPE_AUDIO)owner.showAudioSummary(true);
            owner.menu(false);updateStatus();
        });
    }
    private void resize(){
        if(view!=null)view.setResizeMode(history.zoom()?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:AspectRatioFrameLayout.RESIZE_MODE_FIT);
    }
    private List<TvMenu.Action> playbackActions() {
        List<TvMenu.Action> items=new ArrayList<>();
        items.add(playbackAction("Перейти ко времени","",R.drawable.ic_timer,()->enterValue(true)));
        items.add(playbackAction(SLEEP,timer.summary(SystemClock.elapsedRealtime(),queue.items.size()>1),R.drawable.ic_sleep,this::sleepOptions));
        items.add(playbackAction("Масштаб",history.zoom()?"Заполнение экрана":"Целый кадр",R.drawable.ic_frame,()->{
            history.zoom(!history.zoom());resize();message(history.zoom()?"Заполнение экрана":"Целый кадр");
        }));
        if(queue.items.size()>1){
            items.add(playbackAction("Серии",String.valueOf(queue.items.size()),R.drawable.ic_next,this::episodes));
            items.add(playbackAction("Автопереход",history.autoplay()?"Через 10 с после окончания":"Выключен",R.drawable.ic_clock,()->{
                history.autoplay(!history.autoplay());
                message(history.autoplay()?"Автопереход включён":"Автопереход выключен");
            }));
        }
        items.add(playbackAction("Изменить название","",R.drawable.ic_edit,()->enterValue(false)));
        items.add(playbackAction("С начала","",R.drawable.ic_restart,()->player.seekTo(0)));
        return items;
    }
    private TvMenu.Action playbackAction(String title,String detail,int icon,Runnable run){
        return new TvMenu.Action(title,detail,icon,()->{
            finishControls();
            if(player!=null)run.run();
        });
    }
    private void tintBufferIndicator(PlayerTheme theme){
        if(view==null)return;
        View indicator=view.findViewById(androidx.media3.ui.R.id.exo_buffering);
        if(indicator instanceof ProgressBar)((ProgressBar)indicator).setIndeterminateTintList(ColorStateList.valueOf(theme.primary));
    }
    private void previewTheme(PlayerTheme theme){
        if(panel!=null){
            panel.applyTheme(theme);
            tintBufferIndicator(theme);
        }else if(homeScreen!=null)homeScreen.applyTheme(theme);
    }
    private void controls(String focus){
        if(isFinishing() || isDestroyed())return;
        List<TvMenu.Action> preferences=new ArrayList<>();
        preferences.add(new TvMenu.Action(THEME,PlayerTheme.current(this).summary(),R.drawable.ic_palette,this::chooseTheme));
        preferences.add(new TvMenu.Action(CachePicker.TITLE,PlayerSettings.budget(this).summary(),R.drawable.ic_cache,this::chooseCache));
        preferences.add(new TvMenu.Action(CaptionPicker.TITLE,new CaptionPicker(this).summary(),R.drawable.ic_captions,this::chooseCaptions));
        for(PlayerSettings option:PlayerSettings.values())
            preferences.add(new TvMenu.Action(option.title,option.label(this),option.icon,()->chooseSetting(option)));
        if(panel!=null)panel.menu(true);
        controlsDialog=TvMenu.controls(this,preferences,panel==null?Collections.emptyList():playbackActions(),focus);
        controlsDialog.setOnCancelListener(dialog->finishControls());
    }
    private void chooseTheme(){
        controlsDialog=ThemePicker.show(this,this::previewTheme,theme->{
            theme.save(this);
            previewTheme(theme);
            controls(THEME);
        },()->controls(THEME));
    }
    private void chooseSetting(PlayerSettings option){
        List<TvMenu.Item> items=new ArrayList<>();
        String[] hints={"Учитывать возможности устройства", "Передавать исходный звук, если доступно",
                "TrueHD, DTS и AC-4 5.1 через плеер. Atmos в DD+ идёт напрямую."};
        for(String label:option.labels)items.add(new TvMenu.Item(label,
                option==PlayerSettings.AUDIO?hints[items.size()]:"",option.icon));
        controlsDialog=TvMenu.show(this,option.title,option.icon,items,option.selected(this),index->{
            boolean restart=player!=null && option==PlayerSettings.AUDIO && option.selected(this)!=index;
            option.save(this,index);
            if(restart){
                boolean playing=player.getPlayWhenReady();
                long resume=player.getCurrentPosition();
                playItem(queue,queue.index,resume);
                if(!playing)player.pause();
            }
            if(panel!=null)panel.refreshControls();
            else if(homeScreen!=null)homeScreen.applyTheme(PlayerTheme.current(this));
            controls(option.title);
        },null);
        controlsDialog.setOnCancelListener(dialog->controls(option.title));
    }
    private void chooseCache(){
        controlsDialog=CachePicker.show(this,cache,duration,choice->{
            MovieCache.configure(this,choice,cache);
            updateStatus();controls(CachePicker.TITLE);
        },()->controls(CachePicker.TITLE));
    }
    private void chooseCaptions(){
        controlsDialog=new CaptionPicker(this).show(()->{
            if(view!=null)new CaptionPicker(this).apply(view.getSubtitleView());
            controls(CaptionPicker.TITLE);
        });
    }
    private void sleepOptions(){
        panel.menu(true);
        List<TvMenu.Item> options=new ArrayList<>();
        for(int value:SleepTimer.OPTIONS){
            String label=value>0?"Пауза через "+SleepTimer.label(value,false):SleepTimer.label(value,queue.items.size()>1);
            String sub=value==SleepTimer.END?"Завершить просмотр без автоперехода":"";
            options.add(new TvMenu.Item(label,sub,value==0?R.drawable.ic_off:R.drawable.ic_sleep));
        }
        controlsDialog=TvMenu.show(this,SLEEP,R.drawable.ic_sleep,options,timer.selected(),index->{
            timer.set(SleepTimer.OPTIONS[index],SystemClock.elapsedRealtime());
            finishControls();updateStatus();
            if(!timer.active())message("Таймер выключен");
        },null);
        controlsDialog.setOnCancelListener(d->controls(SLEEP));
    }
    private void finishControls(){
        controlsDialog=null;
        if(panel!=null)panel.menu(false);
        else if(homeSettings!=null)homeSettings.requestFocus();
    }
    private void closeControls(){
        if(controlsDialog!=null){
            controlsDialog.dismiss();
            finishControls();
            previewTheme(PlayerTheme.current(this));
        }
    }
    private void rename(String value){
        title=value;history.rename(value);if(panel!=null)panel.title(value);
        if(session!=null)session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title)
                .putLong(MediaMetadata.METADATA_KEY_DURATION,duration).build());
    }
    private void enterValue(boolean jump) {
        panel.menu(true);
        String name=jump?"Перейти ко времени":"Изменить название";
        String value=jump?CinemaPanel.clock(player.getCurrentPosition()):title;
        int keyboard=jump?android.text.InputType.TYPE_CLASS_DATETIME|android.text.InputType.TYPE_DATETIME_VARIATION_TIME:
                android.text.InputType.TYPE_CLASS_TEXT;
        controlsDialog=TvMenu.edit(this,name,jump?R.drawable.ic_clock:R.drawable.ic_edit,value,keyboard,jump?"Перейти":"Сохранить",s->{
            if(!jump){if(!WatchHistory.humanTitle(s))return "Введи название.";rename(s);finishControls();return null;}
            if(!s.matches("(\\d{1,3}:)?\\d{1,3}:[0-5]\\d"))return "Введи минуты и секунды, например 34:36";
            long seconds=0;for(String part:s.split(":"))seconds=seconds*60+Long.parseLong(part);
            if(player!=null){long end=player.getDuration();player.seekTo(end>0?Math.min(seconds*1000,end):seconds*1000);}
            finishControls();return null;
        },null);
        controlsDialog.setOnCancelListener(d->controls(name));
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req==DOCUMENT && result==RESULT_OK && data!=null && valid(data.getData())){
            if((data.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)!=0)
                try{getContentResolver().takePersistableUriPermission(data.getData(),Intent.FLAG_GRANT_READ_URI_PERMISSION);}
                catch(SecurityException ignored){}
            start(data.getData(),history.knownTitle(data.getData()),0);
        }
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(player!=null && panel!=null){
            if(e.getKeyCode()==KeyEvent.KEYCODE_MEDIA_NEXT && queue.hasNext()){
                if(e.getAction()==KeyEvent.ACTION_UP)nextEpisode();return true;
            }
            if(e.getKeyCode()==KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK || e.getKeyCode()==KeyEvent.KEYCODE_MENU){
                if(e.getAction()==KeyEvent.ACTION_UP)tracks(C.TRACK_TYPE_AUDIO);return true;
            }
            if(e.getKeyCode()==KeyEvent.KEYCODE_CAPTIONS){
                if(e.getAction()==KeyEvent.ACTION_UP)tracks(C.TRACK_TYPE_TEXT);return true;
            }
            if(panel.remote(e)){updateStatus();return true;}
        }
        return super.dispatchKeyEvent(e);
    }
    private void message(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override public void onBackPressed(){
        if(panel!=null && panel.visible()){panel.hidePanel();return;}
        if(player!=null)leave();else super.onBackPressed();
    }
    private void leave(){
        if(isFinishing())return;
        if(completed)history.finished();else saveCurrent();
        if(fromHome){dispose();home();return;}
        boolean seen=completed || history.watchedThisRun();
        if(uri!=null && getCallingPackage()!=null){
            PlaybackReply reply=PlaybackReply.make(getIntent(),sourcePackage,uri,lastPosition,duration,seen,failed);
            setResult(reply.code,reply.intent);
            if(!failed)history.returned(seen?duration:lastPosition);
        }
        finish();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        if(uri!=null){state.putString("movie",uri.toString());state.putString("name",title);state.putLong("time",player==null?lastPosition:player.getCurrentPosition());
            state.putString("source.package",sourcePackage);
            state.putBoolean("home",fromHome);
            state.putInt("episode.index",queue.index);
            state.putBoolean("playing",player!=null && player.getPlayWhenReady());}
    }
    @Override protected void onStop(){
        super.onStop();
        if(postPlay!=null){postPlay.dismiss();postPlay=null;}
        if(player==null)return;
        saveCurrent();
        player.pause();
        if(isFinishing() || completed || failed || restoreOutputs)return;
        // A second player can take HDMI and leave a paused AudioTrack pointing to
        // a defunct passthrough stream. Release both decoders while off screen.
        restoreOutputs=true;
        handler.removeCallbacks(tick);
        if(projectorSignal!=null){projectorSignal.close();projectorSignal=null;}
        renderedFrame=false;
        output="";
        player.stop();
        if(cache!=null)cache.onSeek();
    }
    @Override protected void onRestart(){
        super.onRestart();
        if(restoreOutputs && player!=null){
            restoreOutputs=false;
            // stop() keeps the playlist and the selected tracks. Re-open the outputs
            // from the same timestamp, without changing a pause into autoplay.
            projectorSignal=ProjectorSignal.local();
            player.prepare();
            handler.removeCallbacks(tick);
            handler.post(tick);
        }
        else if(homeScreen!=null && controlsDialog==null)home();
        else if(completed && queue!=null && queue.hasNext())showUpNext();
    }
    private void saveCurrent(){
        if(player==null || completed)return;
        if(player.getPlaybackState()!=Player.STATE_IDLE)lastPosition=player.getCurrentPosition();
        history.position(lastPosition,true);
    }
    private void dispose(){
        restoreOutputs=false;
        handler.removeCallbacks(tick);
        if(projectorSignal!=null){projectorSignal.close();projectorSignal=null;}
        closeControls();
        if(postPlay!=null){postPlay.dismiss();postPlay=null;}
        if(panel!=null){panel.detach();panel=null;}
        if(session!=null){session.release();session=null;}
        if(view!=null){view.setPlayer(null);view=null;}
        if(player!=null){saveCurrent();ExoPlayer old=player;player=null;old.release();}
        if(cache!=null){cache.close();cache=null;}
    }
    @Override protected void onDestroy(){dispose();super.onDestroy();}
}

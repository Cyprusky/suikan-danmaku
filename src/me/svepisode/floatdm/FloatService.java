package me.svepisode.floatdm;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.media.session.PlaybackState;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import static android.view.WindowManager.LayoutParams.*;
import static me.svepisode.floatdm.Ui.*;

public class FloatService extends Service implements SmartFollow.Host {
 static volatile boolean visible,smartActive;
 final Handler ui=new Handler(Looper.getMainLooper());
 final BroadcastReceiver off=new BroadcastReceiver(){public void onReceive(Context c,Intent i){stopSelf();}};
 Context ctx;
 WindowManager wm;
 WindowManager.LayoutParams bp;
 LinearLayout controls;
 TextView pill,clock,play,speed;
 SeekBar slider;
 boolean expanded,dragging,sync;
 QuarkClock source;
 SmartFollow smart;
 String player="quark";
 TextView episodeHint;
 boolean waiting(){return smart!=null&&!smart.phase.isEmpty();}
 @Override public void onPhase(){
  if(board!=null&&waiting()){board.hidden=true;board.invalidate();}
  if(controls!=null)update();
 }
 @Override public void onReady(AutoMatch.Loaded loaded,QuarkClock.Sample current){
  if(!visible || board==null)return;
  try{
   Board old=board;
   AutoMatch.Target t=loaded.target;
   attach(t,loaded.comments,current.duration);
   wm.removeViewImmediate(old);
   wm.addView(board,boardParams);
   board.setMuted(muted);
   accept(current.state);update();foreground();
   Toast.makeText(this,seriesName+"  ·  "+id+"  ·  "+loaded.comments.size()+" 条",Toast.LENGTH_SHORT).show();
  }catch(RuntimeException ex){stopSelf();}
 }
 private void attach(AutoMatch.Target t, List<DanmuParser.Entry> messages,long reported){
  Series series=t.series;id=series.displayId(t.s,t.e);
  long duration=series.duration(t.s,t.e);
  long end=messages.isEmpty()?0:messages.get(messages.size()-1).ms+12000L;
  if(duration==0)duration=Math.max(1800000L,end);
  if(!Series.SV.equals(series.uid))duration=Math.max(duration,end)+(sync?1800000L:0);
  if(reported>0 && reported<=Integer.MAX_VALUE)duration=Math.max(duration,reported);
  tl=new Timeline(Math.min(Integer.MAX_VALUE,duration));
  board=new Board(ctx,messages,tl,DanmuStyle.load(this));
  editKey=series.offsetKey(t.id);seriesName=series.title;
  videoMs=0;
  corrections=new Corrections(getSharedPreferences("cuts",0).getString(editKey,""));
  delta=corrections.at(0);
 }
 void acceptSample(QuarkClock.Sample data){
  if(smart!=null&&!smart.accept(data)){
   Follow.freeze(tl,now());status=Follow.WAIT;
   if(!board.hidden){board.hidden=true;board.invalidate();}
   return;
  }
  accept(data.state);
 }
 int status;
 long delta,videoMs;
 Corrections corrections;
 HandlerThread worker;
 Handler samples;
 int serial;
 boolean inFlight;
 // Also used for the initial position before attaching the window.
 void followOnce(){
  ++serial;inFlight=false;
  acceptSample(source.snapshot());
 }
 void requestSample(){
  if(inFlight || source==null || !visible)return;
  if(worker==null){
   worker=new HandlerThread("Video position");
   worker.start();samples=new Handler(worker.getLooper());
  }
  final int ticket=++serial;
  final QuarkClock current=source;
  inFlight=true;
  samples.post(()->{
   QuarkClock.Sample result=current.snapshot();
   ui.post(()->{
    if(ticket!=serial || !visible || source!=current)return;
    inFlight=false;
    acceptSample(result);update();
   });
  });
 }
 void accept(PlaybackState sample){
  boolean wasRunning=tl.running,wasHidden=board.hidden;
  long oldDelta=delta,oldBase=tl.base;
  status=QuarkClock.apply(sample,tl);
  if(status==Follow.READY){
   videoMs=Math.max(0,tl.base);
   delta=corrections.at(videoMs);
   tl.base+=delta;
   tl.running=tl.followSpeed>0 && tl.base<tl.length;
  }
  board.hidden=(status!=Follow.READY);
  // Continuous motion is driven only by the view's animation frames.
  if(wasRunning!=tl.running || wasHidden!=board.hidden || oldDelta!=delta ||
     (!tl.running && oldBase!=tl.base)){
   board.motion.reset();board.invalidate();
  }
 }
 Timeline tl;
 Board board;
 String id,editKey,seriesName;
 WindowManager.LayoutParams boardParams;
 boolean editing,muted;
 final SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
  if("updated".equals(key) && visible && board!=null && boardParams!=null){
   DanmuStyle value=DanmuStyle.load(this);
   board.applyStyle(value);
   boardParams.alpha=alphaOf(value);
   wm.updateViewLayout(board,boardParams);
  }
 };
 private float alphaOf(DanmuStyle st){
  float cap=.8f;
  if(Build.VERSION.SDK_INT>=31)cap=Math.min(cap,getSystemService(android.hardware.input.InputManager.class).getMaximumObscuringOpacityForTouch());
  return cap*st.opacity/100f;
 }

 long lastTap;
 final Runnable collapse=()->{if(expanded&&!editing&&!dragging&&tl.running)panel(false);};
 final Runnable timer=new Runnable(){public void run(){
  if(!visible)return;
  if(sync)requestSample();
  long t=tl.at(now());
  if(tl.running&&t>=tl.length){tl.seek(t,now());board.invalidate();}
  if(!sync)update();ui.postDelayed(this,sync?260:400);
 }};
 static long now(){return SystemClock.elapsedRealtime();}
 @Override public IBinder onBind(Intent i){return null;}
 @Override public void onCreate(){
  super.onCreate();
  DanmuStyle.prefs(this).registerOnSharedPreferenceChangeListener(changed);
  if(Build.VERSION.SDK_INT>=33)registerReceiver(off,new IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);
  else registerReceiver(off,new IntentFilter(Intent.ACTION_SCREEN_OFF));
  ctx=this;
  if(Build.VERSION.SDK_INT>=30){
   Display screen=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
   if(screen!=null)ctx=createDisplayContext(screen).createWindowContext(TYPE_APPLICATION_OVERLAY,null);
  }
  wm=ctx.getSystemService(WindowManager.class);
 }
 void foreground(){
  String c="sv_dm";
  NotificationManager nm=getSystemService(NotificationManager.class);
  nm.createNotificationChannel(new NotificationChannel(c,"弹幕播放",NotificationManager.IMPORTANCE_LOW));
  PendingIntent pi=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  PendingIntent end=PendingIntent.getService(this,2,new Intent(this,FloatService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
  Notification n=new Notification.Builder(this,c).setSmallIcon(R.drawable.note).setContentTitle("随看弹幕  ·  "+id).setContentText("点此选集，或直接关闭悬浮窗").setContentIntent(pi).addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,R.drawable.note),"关闭",end).build()).setOnlyAlertOnce(true).setOngoing(true).build();
  startForeground(15,n);
 }
 @Override public int onStartCommand(Intent i,int flags,int start){
  if(i==null||"stop".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
  try{
   id=i.getStringExtra("id");foreground();
   if(!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
   clear();
   Series series=Series.load(this,i.hasExtra("show")?i.getStringExtra("show"):Series.SV);
   int sn=Integer.parseInt(id.substring(1,3)),ep=Integer.parseInt(id.substring(4));
   sync=i.getBooleanExtra("sync",false);
   player=PlayerPrefs.player(this);
   boolean auto=sync&&i.getBooleanExtra("smart",false);
   AutoMatch.Target selected=new AutoMatch.Target(series,sn,ep);
   List<DanmuParser.Entry> messages=auto?Collections.emptyList():series.cache(this).read(id);
   if(!auto&&messages.isEmpty())throw new IOException("还没有本集弹幕");
   muted=false;editing=false;
   attach(selected,messages,0L);
   if(auto)smart=new SmartFollow(this,this,player,i.getBooleanExtra("online",false),selected);
   if(sync){source=new QuarkClock(this,player,auto);followOnce();}
   expanded=false;dragging=false;lastTap=now();
   buildViews();visible=true;smartActive=auto;ui.postDelayed(timer,sync?260:400);
  }catch(IOException ex){Toast.makeText(this,"请先获取或导入本集弹幕",Toast.LENGTH_LONG).show();stopSelf();}
  catch(Exception ex){Toast.makeText(this,"未能打开弹幕，请检查悬浮窗权限后重试",Toast.LENGTH_LONG).show();stopSelf();}
  return START_NOT_STICKY;
 }
 int sw(){return screen().x;}
 int sh(){return screen().y;}
 Point screen(){Point p=new Point();wm.getDefaultDisplay().getSize(p);return p;}
 WindowManager.LayoutParams params(int w,int h,int extra){
  WindowManager.LayoutParams p=new WindowManager.LayoutParams(w,h,TYPE_APPLICATION_OVERLAY,FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL|extra,PixelFormat.TRANSLUCENT);
  p.gravity=Gravity.TOP|Gravity.LEFT;return p;
 }
 void buildViews(){
  boardParams=params(-1,-1,FLAG_NOT_TOUCHABLE|FLAG_HARDWARE_ACCELERATED);
  boardParams.alpha=alphaOf(DanmuStyle.load(this));
  wm.addView(board,boardParams);
  controls=box(ctx,true,0);
  bp=params(-2,-2,0);
  bp.x=Math.max(0,sw()-dp(ctx,115));bp.y=Math.max(0,Math.round(sh()*.51f));
  wm.addView(controls,bp);panel(false);
 }
 void putKey(LinearLayout box,TextView key,int wt){
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(ctx,40),wt);p.leftMargin=dp(ctx,2);p.rightMargin=dp(ctx,2);box.addView(key,p);
 }
 TextView key(String label,int bg,int fg,View.OnClickListener cb){
  TextView v=text(ctx,label,14,fg,true);v.setGravity(Gravity.CENTER);v.setSingleLine(true);
  v.setBackground(Ui.bg(ctx,bg,9));v.setOnClickListener(y->{cb.onClick(y);touch();});return v;
 }
 void touch(){lastTap=now();ui.removeCallbacks(collapse);if(expanded&&!editing&&tl.running)ui.postDelayed(collapse,5700);}
 void label(TextView view,String value){if(!value.contentEquals(view.getText()))view.setText(value);}
 void update(){
  if(editing)return;
  long t=tl.at(now());String txt=Timeline.time(sync?videoMs:t);
  if(expanded){
   if(!dragging&&!sync){label(clock,id+"   "+txt);slider.setProgress((int)(t/1000));}
   if(sync){
    if(episodeHint!=null&&smart!=null)label(episodeHint,waiting()?smart.detail:seriesName+"  ·  "+id+"  ·  智能跟播");
    if(waiting()){label(play,"重试");label(clock,smart.phase);return;}
    label(play,"归零");
    label(clock,id+"   "+txt+"   "+(delta>0?"+":"")+(delta/1000)+"s");return;
   }
   label(play,tl.running?"暂停":t>=tl.length?"重播":"播放");
   label(speed,(tl.speed==0?"1":String.valueOf(Timeline.RATES[tl.speed]))+"×");
  }else{
   if(sync){label(pill,waiting()?smart.phase:status==Follow.WAIT?("quark".equals(player)?"等夸克":"等播放器"):status!=Follow.READY?"缺进度":(smart!=null?(tl.running?id+"  ":"暂停 "+id+"  "):(tl.running?"跟随 ":"暂停 "))+txt);pill.setAlpha(tl.running&&now()-lastTap>4500?.62f:1f);return;}
   label(pill,tl.running?"幕  "+txt:t==0?"▶  开始":t>=tl.length?"幕  已结束":"幕  已暂停");
   pill.setAlpha(tl.running&&now()-lastTap>4500?.53f:1f);
  }
 }
 void offset(long value){
  if(waiting())return;
  corrections.set(videoMs,value);persistCorrections();
 }
 void persistCorrections(){
  getSharedPreferences("cuts",0).edit().putString(editKey,corrections.save()).apply();
  delta=corrections.at(videoMs);board.motion.reset();followOnce();board.invalidate();update();
 }
 void seek(long ms){board.motion.reset();tl.seek(ms,now());board.invalidate();update();touch();}
 void flip(){board.motion.reset();tl.toggle(now());board.invalidate();update();touch();}
 void editor(){
  ui.removeCallbacks(collapse);editing=true;expanded=true;
  controls.removeAllViews();
  bp.width=Math.min(dp(ctx,345),sw()-dp(ctx,10));
  bp.height=Math.min(dp(ctx,506),sh()-dp(ctx,16));
  LinearLayout header=box(ctx,false,0);put(controls,header,0);
  TextView title=key("弹幕设置    ·    可拖动",0,0xffffffff,v->{});putKey(header,title,3);drag(title);
  putKey(header,key("完成",MINT,DARK,v->panel(false)),1);
  ScrollView scroll=new ScrollView(ctx);scroll.addView(new StylePanel(ctx,true).content);
  controls.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  move(bp.x,bp.y);
 }
 void panel(boolean full){
  editing=false;bp.height=-2;
  expanded=full;
  controls.removeAllViews();int pad=dp(ctx,full?7:0);
  controls.setPadding(pad,pad,pad,pad);controls.setBackground(bg(ctx,full?0xf510312b:0,14));
  bp.width=full?Math.min(dp(ctx,334),sw()-dp(ctx,8)):dp(ctx,smart!=null?151:sync?111:97);
  if(!full){
   pill=key("",0xe4133830,MINT,v->{if(!sync&&!tl.running&&tl.at(now())==0){flip();}else panel(true);});
   controls.addView(pill,new LinearLayout.LayoutParams(-1,dp(ctx,41)));drag(pill);
   pill.setOnLongClickListener(v->{panel(true);return true;});
  }else{
   LinearLayout head=box(ctx,false,0);put(controls,head,0);
   clock=key("",0,0xffffffff,v->{});putKey(head,clock,sync?7:4);drag(clock);
   putKey(head,key("收起",0xff36544d,0xffffffff,v->panel(false)),2);
   putKey(head,key("关",0xff56332c,0xffffe6d7,v->stopSelf()),1);
   if(sync){
    TextView hint=text(ctx,"从此处调弹幕（秒） · 归零清除本集调整",12,0xffdbe7de,false);
    episodeHint=hint;
    if(smart!=null){
     hint.setSingleLine(true);hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
     hint.setTextColor(MINT);
     hint.setOnClickListener(v->{
      panel(false);
      try{startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
      catch(Exception ignore){}
     });
    }
    hint.setGravity(Gravity.CENTER);controls.addView(hint,new LinearLayout.LayoutParams(-1,dp(ctx,32)));
   }else{
   slider=new SeekBar(ctx);slider.setMax((int)(tl.length/1000));
   slider.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
   slider.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));
   slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onStartTrackingTouch(SeekBar s){dragging=true;ui.removeCallbacks(collapse);}
    public void onProgressChanged(SeekBar s,int p,boolean byUser){if(byUser)label(clock,id+"   "+Timeline.time(p*1000L));}
    public void onStopTrackingTouch(SeekBar s){dragging=false;seek(s.getProgress()*1000L);}
   });
   slider.setContentDescription("弹幕时间");controls.addView(slider,new LinearLayout.LayoutParams(-1,dp(ctx,37)));
   }
   LinearLayout line=box(ctx,false,0);put(controls,line,0);
   play=key("",MINT,DARK,v->{if(waiting()){smart.retry();return;}if(sync){corrections.reset();persistCorrections();}else flip();});putKey(line,play,3);
   for(int d:(sync?new int[]{-30,-5,-1,1,5,30}:new int[]{-5,-1,1,5}))putKey(line,key((d>0?"+":"")+d,0xff31574d,0xffffffff,v->{if(sync)offset(delta+1000L*d);else seek(tl.at(now())+1000L*d);}),2);
   speed=key("",0xff31574d,MINT,v->{tl.setSpeed((tl.speed+1)%Timeline.RATES.length,now());update();});if(!sync)putKey(line,speed,3);
   LinearLayout tools=box(ctx,false,0);put(controls,tools,5);
   putKey(tools,key(muted?"显示弹幕":"隐藏弹幕",0xff31574d,MINT,v->{
    muted=!muted;board.setMuted(muted);((TextView)v).setText(muted?"显示弹幕":"隐藏弹幕");
   }),1);
   putKey(tools,key("弹幕设置",0xff31574d,MINT,v->editor()),1);
  }
  update();move(bp.x,bp.y);touch();
 }
 void move(int x,int y){
  bp.x=Math.max(0,Math.min(x,sw()-bp.width-dp(ctx,5)));
  bp.y=Math.max(0,Math.min(y,sh()-(editing?bp.height+dp(ctx,4):dp(ctx,expanded?190:52))));
  if(controls!=null&&controls.isAttachedToWindow())wm.updateViewLayout(controls,bp);
  else if(controls!=null) {try{wm.updateViewLayout(controls,bp);}catch(IllegalArgumentException ignored){}}
 }
 void drag(View target){target.setOnTouchListener(new View.OnTouchListener(){
  float x,y;int left,top;boolean moved;long down;
  public boolean onTouch(View v,MotionEvent e){
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();left=bp.x;top=bp.y;moved=false;down=now();ui.removeCallbacks(collapse);return true;
    case MotionEvent.ACTION_MOVE:
     int dx=Math.round(e.getRawX()-x),dy=Math.round(e.getRawY()-y);
     if(Math.abs(dx)+Math.abs(dy)>dp(ctx,6))moved=true;
     if(moved)move(left+dx,top+dy);return true;
    case MotionEvent.ACTION_UP:
     if(!moved){if(!expanded&&now()-down>520)panel(true);else v.performClick();}touch();return true;
    default:touch();return true;
   }
  }
 });}
 @Override public void onConfigurationChanged(Configuration c){
  super.onConfigurationChanged(c);ui.postDelayed(()->{if(visible){if(editing)editor();else move(sw(),Math.round(sh()*.51f));board.invalidate();}},220);
 }
 void clear(){
  if(smart!=null){smart.close();smart=null;}episodeHint=null;
  visible=false;smartActive=false;++serial;inFlight=false;source=null;ui.removeCallbacksAndMessages(null);
  if(worker!=null){samples.removeCallbacksAndMessages(null);worker.quitSafely();worker=null;samples=null;}
  if(wm!=null){for(View v:new View[]{board,controls})if(v!=null)try{wm.removeViewImmediate(v);}catch(Exception ignored){}}
  board=null;controls=null;boardParams=null;
 }
 @Override public void onDestroy(){DanmuStyle.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);clear();unregisterReceiver(off);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}

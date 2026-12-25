package me.svepisode.floatdm;
import android.media.session.*;
import android.media.session.MediaController;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import java.util.HashSet;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk={27,28,33})
public class Smoke {
 @Before public void seedLocalCache() throws Exception {
  Context app=RuntimeEnvironment.getApplication();
  var cache=Series.load(app,Series.SV).cache(app);
  var fixture=Arrays.asList(
   new DanmuParser.Entry(500,1,0xffffff,"测试滚动"),
   new DanmuParser.Entry(1300,5,0x88ee99,"测试顶部"),
   new DanmuParser.Entry(2400,4,0xffffff,"测试底部"));
  for(int[] ep:new int[][]{{1,1},{1,2},{1,3},{1,8},{2,4},{3,3},{3,4},{6,7}}){
   cache.put(Timeline.id(ep[0],ep[1]),fixture,false);
  }
 }
 static TextView find(View v,String s){
  if(v instanceof TextView && ((TextView)v).getText().toString().contains(s)) return (TextView)v;
  if(v instanceof ViewGroup) {ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView n=find(g.getChildAt(i),s); if(n!=null)return n;}}
  return null;
 }
 static TextView button(View v,String label){
  if(v instanceof TextView && v.isClickable() && label.contentEquals(((TextView)v).getText()))return (TextView)v;
  if(v instanceof ViewGroup){
   ViewGroup group=(ViewGroup)v;
   for(int i=0;i<group.getChildCount();i++){
    TextView match=button(group.getChildAt(i),label);
    if(match!=null)return match;
   }
  }
  return null;
 }
 @Test public void launch(){
  ShadowSettings.setCanDrawOverlays(false);
  var c=Robolectric.buildActivity(MainActivity.class).setup();var a=c.get();View root=a.getWindow().getDecorView();
  assertNotNull(find(root,"S01E01"));button(root,"S6").performClick();button(root,"7").performClick();assertNotNull(find(root,"S06E07"));
  a.start();assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Shadows.shadowOf(a).getNextStartedActivity().getAction());
  ShadowSettings.setCanDrawOverlays(true);a.start();assertEquals("S06E07",Shadows.shadowOf(a).getNextStartedService().getStringExtra("id"));
  c.pause().stop().destroy();
 }
 @Test public void service(){
  ShadowSettings.setCanDrawOverlays(true);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  f.onStartCommand(new Intent().putExtra("id","S01E01"),0,1);
  assertTrue(FloatService.visible);assertArrayEquals(new int[]{500,1300,2400},f.board.times);assertFalse(f.tl.running);f.pill.performClick();assertTrue(f.tl.running);
  f.pill.performClick();assertTrue(f.expanded);f.play.performClick();assertFalse(f.tl.running);f.seek(12345);assertEquals(12345,f.tl.base);f.speed.performClick();assertEquals(1,f.tl.speed);
  f.board.layout(0,0,1600,320);f.board.draw(new android.graphics.Canvas());assertEquals(1600,f.board.pixelWidth);
  for(int k=1;k<f.board.starts.length;k++) assertTrue(f.board.starts[k]>=f.board.starts[k-1]);
  f.onStartCommand(new Intent().putExtra("id","S06E07"),0,2);
  assertTrue(FloatService.visible);assertEquals("S06E07",f.id);assertFalse(f.tl.running);
  c.destroy();assertFalse(FloatService.visible);
 }
 @Test public void catalogWithoutBundledComments() throws Exception {
  Context app=RuntimeEnvironment.getApplication();
  var assets=Arrays.asList(app.getAssets().list(""));
  assertTrue(assets.contains("catalog.json"));
  var show=Series.load(app,Series.SV);
  assertArrayEquals(new int[]{8,10,10,10,8,7},show.counts);
  assertEquals(53,show.total());
  var ids=new HashSet<Long>();
  for(int s=1;s<=show.counts.length;s++){
   for(int e=1;e<=show.counts[s-1];e++){
    String id=Timeline.id(s,e);
    assertFalse(id+" must not be bundled",assets.contains(id+".json"));
    assertTrue(id,show.duration(s,e)>1000000L);
    assertTrue(id,show.cid(s,e)>0);
    assertTrue("duplicate cid at "+id,ids.add(show.cid(s,e)));
   }
  }
  assertEquals(53,ids.size());
 }
 @Test public void manualOverlayTools(){checkOverlayTools(false);}
 @Test public void automaticOverlayTools(){checkOverlayTools(true);}
 private void checkOverlayTools(boolean auto){
  ShadowSettings.setCanDrawOverlays(true);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  try{
   f.onStartCommand(intent("S01E01",auto),0,1);
   Board initial=f.board;
   assertNotNull(initial);assertFalse(f.expanded);
   assertTrue((f.boardParams.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)!=0);
   assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,f.boardParams.height);
   if(!auto){assertTrue(f.pill.performClick());assertTrue(f.tl.running);assertFalse(f.expanded);}
   assertTrue(f.pill.performClick());assertTrue(f.expanded);
   boolean running=f.tl.running,waiting=initial.hidden;
   assertFalse(f.muted);
   assertTrue(button(f.controls,"隐藏弹幕").performClick());assertTrue(f.muted);
   assertTrue(button(f.controls,"显示弹幕").performClick());assertFalse(f.muted);
   assertEquals(waiting,initial.hidden);assertEquals(running,f.tl.running);
   assertTrue(button(f.controls,"弹幕设置").performClick());
   assertTrue(f.editing);assertTrue(f.expanded);
   assertNotNull(find(f.controls,"字号"));assertNotNull(find(f.controls,"滚动速度"));
   boolean before=DanmuStyle.load(f).bold;
   assertTrue(button(f.controls,"加粗").performClick());
   assertEquals(!before,DanmuStyle.load(f).bold);
   assertTrue(button(f.controls,"完成").performClick());
   assertFalse(f.editing);assertFalse(f.expanded);assertSame(f.controls,f.pill.getParent());
   assertSame(initial,f.board);assertEquals(running,f.tl.running);assertEquals(waiting,initial.hidden);
   assertTrue(f.pill.performClick());assertTrue(f.expanded);
   assertTrue(button(f.controls,"弹幕设置").performClick());
   assertEquals(!before,button(f.controls,"加粗").isSelected());
   assertTrue(button(f.controls,"完成").performClick());
  }finally{c.destroy();}
 }
 @Test public void autoPermissionAndPreference(){
   ShadowSettings.setCanDrawOverlays(true);
   var c=Robolectric.buildActivity(MainActivity.class).setup();
   try{
    var a=c.get();View root=a.getWindow().getDecorView();var s=Shadows.shadowOf(a);
    assertFalse(SessionAccess.enabled(a));find(root,"已选手动计时").performClick();
    assertTrue(a.getSharedPreferences("pick",0).getBoolean("follow",false));
    find(root,"配置自动跟随").performClick();
    assertNull(s.getNextStartedService());
    android.app.AlertDialog d=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    assertTrue(d.isShowing());d.getButton(-1).performClick();
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,s.getNextStartedActivity().getAction());
    var rights=Shadows.shadowOf(a.getSystemService(android.app.NotificationManager.class));
    rights.setNotificationListenerAccessGranted(SessionAccess.name(a),true);
    a.refresh(); assertTrue(SessionAccess.enabled(a)); find(root,"开启自动跟随").performClick();
    assertTrue(s.getNextStartedService().getBooleanExtra("sync",false));
    find(root,"已选自动跟随").performClick();find(root,"打开悬浮弹幕").performClick();
    assertFalse(s.getNextStartedService().getBooleanExtra("sync",true));
   }finally{c.pause().stop().destroy();}
 }
 static Intent intent(String id,boolean follow){return new Intent().putExtra("id",id).putExtra("sync",follow);}
 @Test public void noOverlay(){
  ShadowSettings.setCanDrawOverlays(false);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  try{
   f.onStartCommand(intent("S01E01",true),0,1);
   assertFalse(FloatService.visible);assertNull(f.board);assertTrue(Shadows.shadowOf(f).isStoppedBySelf());
  }finally{c.destroy();}
 }
 @Test public void noSessionExpandAdjustReset(){
  ShadowSettings.setCanDrawOverlays(true);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  try{
   f.onStartCommand(intent("S01E01",true),0,1);
   assertTrue(FloatService.visible);assertTrue(f.sync);assertTrue(f.board.hidden);assertFalse(f.tl.running);
   assertEquals("等夸克",f.pill.getText().toString());f.pill.performClick();assertTrue(f.expanded);
   assertNull(f.slider);assertTrue(find(f.controls,"归零").isShown()||f.play.getParent()!=null);
   find(f.controls,"+5").performClick();assertEquals(5000,f.delta);find(f.controls,"-1").performClick();assertEquals(4000,f.delta);
   assertTrue(f.clock.getText().toString().contains("+4s"));
   f.onStartCommand(intent("S01E02",true),0,2);assertEquals(0,f.delta);
   f.onStartCommand(intent("S01E01",true),0,3);assertEquals(4000,f.delta);
   f.pill.performClick();f.play.performClick();assertEquals(0,f.delta);
   f.offset(Long.MAX_VALUE);assertEquals(1200000,f.delta);f.offset(Long.MIN_VALUE);assertEquals(-1200000,f.delta);
   f.onStartCommand(intent("S01E01",false),0,4);assertFalse(f.sync);assertFalse(f.board.hidden);assertEquals(0,f.tl.base);
  }finally{c.destroy();}
 }
 @Test public void longTouchAndSeek(){
  ShadowSettings.setCanDrawOverlays(true);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  try {
   f.onStartCommand(intent("S01E01",false),0,1);
   long t=FloatService.now(); TextView p=f.pill;
   p.dispatchTouchEvent(MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,10,10,0));
   org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(530));
   p.dispatchTouchEvent(MotionEvent.obtain(t,t+530,MotionEvent.ACTION_UP,10,10,0));
   assertTrue(f.expanded);assertFalse(f.tl.running);
   f.slider.setProgress(97);
   var listener=Shadows.shadowOf(f.slider).getOnSeekBarChangeListener();
   listener.onStartTrackingTouch(f.slider);assertTrue(f.dragging);
   listener.onProgressChanged(f.slider,97,true);assertTrue(f.clock.getText().toString().contains("01:37"));
   listener.onStopTrackingTouch(f.slider);assertFalse(f.dragging);assertEquals(97000L,f.tl.base);
   find(f.controls,"-5").performClick();assertEquals(92000L,f.tl.base);
   f.play.performClick();assertTrue(f.tl.running);
   org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(1100));f.play.performClick();
   assertFalse(f.tl.running);assertEquals(93100,f.tl.base);
   f.seek(f.tl.length+5000);assertEquals(f.tl.length,f.tl.base);f.play.performClick();assertTrue(f.tl.running);assertEquals(0,f.tl.base);
  }finally{c.destroy();}
 }
 static MediaController controller(String pkg,int state,long pos,float speed,long update) {
    MediaController controller=org.robolectric.shadow.api.Shadow.newInstanceOf(MediaController.class);
    Shadows.shadowOf(controller).setPackageName(pkg);
    state(controller,state,pos,speed,update);return controller;
 }
 static void state(MediaController controller,int state,long pos,float speed,long update) {
    Shadows.shadowOf(controller).setPlaybackState(new PlaybackState.Builder().setState(state,pos,speed,update).build());
 }
 @Test public void segmentedQuarkOffsetsSurviveRestartAndReset(){
  ShadowSettings.setCanDrawOverlays(true);
  final int paused=PlaybackState.STATE_PAUSED;
  final String episode="S01E08";
  final long[][] checks={{180000,175000},{40000,40000},{280000,245000}};
  for(int pass=0;pass<2;pass++){
   var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
   var sessions=Shadows.shadowOf(f.getSystemService(MediaSessionManager.class));
   try{
    long now=FloatService.now();
    var quark=controller("com.quark.browser",paused,90000,0f,now);
    sessions.addController(quark);
    f.onStartCommand(intent(episode,true),0,1);f.followOnce();
    assertEquals(Follow.READY,f.status);assertFalse(f.tl.running);
    if(pass==0){
     f.offset(-5000);assertEquals(85000L,f.tl.at(now));
     state(quark,paused,200000,0f,now);f.followOnce();
     f.offset(-35000);assertEquals(165000L,f.tl.at(now));
    }
    for(long[] point:checks){
     state(quark,paused,point[0],0f,now);f.followOnce();
     assertEquals("pass "+pass+" at "+point[0],point[1],f.tl.at(now));
    }
    if(pass==1){
     f.pill.performClick();assertEquals("归零",f.play.getText().toString());assertTrue(f.play.performClick());
     for(long[] point:checks){
      state(quark,paused,point[0],0f,now);f.followOnce();
      assertEquals("reset at "+point[0],point[0],f.tl.at(now));
     }
    }
   }finally{sessions.clearControllers();c.destroy();}
  }
 }
 @Test public void overlaySmoothsSessionJitterButSnapsOnSeekAndPause(){
  ShadowSettings.setCanDrawOverlays(true);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  var sessions=Shadows.shadowOf(f.getSystemService(MediaSessionManager.class));
  try{
   var tick=java.time.Duration.ofMillis(260);
   org.robolectric.shadows.ShadowSystemClock.advanceBy(tick);
   f.onStartCommand(intent("S03E03",true),0,1);
   var board=f.board;
   var params=(WindowManager.LayoutParams)board.getLayoutParams();
   assertTrue((params.flags & WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)!=0);
   long now=FloatService.now(),position=60000L;
   var quark=controller("com.quark.browser",PlaybackState.STATE_PLAYING,position,1f,now);
   sessions.addController(quark);f.followOnce();assertTrue(f.tl.running);
   double previous=board.motion.step(now,f.tl.at(now),f.tl.followSpeed);
   for(int jitter:new int[]{200,-200,200,-200}){
    org.robolectric.shadows.ShadowSystemClock.advanceBy(tick);
    now=FloatService.now();position+=260L;
    state(quark,PlaybackState.STATE_PLAYING,position+jitter,1f,now);f.followOnce();
    double current=board.motion.step(now,f.tl.at(now),f.tl.followSpeed);
    assertEquals("display step with jitter "+jitter,260.0,current-previous,30.0);
    previous=current;
   }
   org.robolectric.shadows.ShadowSystemClock.advanceBy(tick);now=FloatService.now();
   state(quark,PlaybackState.STATE_PLAYING,300000L,1f,now);f.followOnce();
   assertEquals(300000.0,board.motion.step(now,f.tl.at(now),f.tl.followSpeed),0.0);
   org.robolectric.shadows.ShadowSystemClock.advanceBy(tick);now=FloatService.now();
   state(quark,PlaybackState.STATE_PAUSED,300120L,0f,now);f.followOnce();
   assertFalse(f.tl.running);
   assertEquals(300120.0,board.motion.step(now,f.tl.at(now),f.tl.followSpeed),0.0);
   f.onStartCommand(intent("S03E04",true),0,2);
   assertTrue(FloatService.visible);assertEquals("S03E04",f.id);assertNotSame(board,f.board);
   assertEquals(Follow.READY,f.status);
  }finally{sessions.clearControllers();c.destroy();}
  assertFalse(FloatService.visible);assertNull(f.board);
 }
 @Test public void fakeQuarkSession(){
  ShadowSettings.setCanDrawOverlays(true);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  var sessions=Shadows.shadowOf(f.getSystemService(MediaSessionManager.class));
  try{
   org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(7000));long now=FloatService.now();
   sessions.addController(controller("com.other.browser",3,61000,1,now));
   f.onStartCommand(intent("S01E03",true),0,1);
   assertEquals(Follow.WAIT,f.status);assertTrue(f.board.hidden);
   now=FloatService.now();var quark=controller("com.quark.browser",PlaybackState.STATE_PLAYING,55000,1.5f,now-2000);
   sessions.addController(quark);
   f.followOnce();f.update();assertEquals(Follow.READY,f.status);assertTrue(f.tl.running);assertFalse(f.board.hidden);
   assertEquals(58000,f.tl.at(now));assertEquals(59500,f.tl.at(now+1000));assertTrue(f.pill.getText().toString().startsWith("跟随"));
   f.offset(-5000);assertEquals(53000,f.tl.at(now));
   state(quark,PlaybackState.STATE_PAUSED,87400,1,now-1500);
   f.followOnce();f.update();assertEquals(82400,f.tl.at(now+7000));assertFalse(f.tl.running);
   assertTrue(f.pill.getText().toString().startsWith("暂停"));
   state(quark,PlaybackState.STATE_PLAYING,454000,2,now);f.followOnce();assertEquals(451000,f.tl.at(now+1000));
   state(quark,PlaybackState.STATE_BUFFERING,454000,1,now);f.followOnce();assertFalse(f.tl.running);
   state(quark,PlaybackState.STATE_PLAYING,454000,1,0);f.followOnce();assertEquals(Follow.NO_CLOCK,f.status);assertTrue(f.board.hidden);
   state(quark,PlaybackState.STATE_PLAYING,-1,1,now);f.followOnce();assertEquals(Follow.NO_POSITION,f.status);
   sessions.clearControllers();f.followOnce();assertEquals(Follow.WAIT,f.status);assertFalse(f.tl.running);
   sessions.addController(controller("com.quark.clouddrive",3,61000,1,now));
   f.followOnce();assertEquals(Follow.READY,f.status);assertEquals(56000,f.tl.at(now));
  }finally{sessions.clearControllers();c.destroy();}
 }

 @Test public void asyncReadAndDismissOldResult() throws Exception {
  ShadowSettings.setCanDrawOverlays(true);
  var c=Robolectric.buildService(FloatService.class).create();var f=c.get();
  var sessions=Shadows.shadowOf(f.getSystemService(MediaSessionManager.class));
  try{
   f.onStartCommand(intent("S01E01",true),0,1);
   assertEquals(Follow.WAIT,f.status);
   var q=controller("com.quark.browser",PlaybackState.STATE_PAUSED,135000L,0f,FloatService.now());
   sessions.addController(q);f.requestSample();
   var first=new java.util.concurrent.CountDownLatch(1);
   f.samples.post(first::countDown);
   assertTrue(first.await(3,java.util.concurrent.TimeUnit.SECONDS));
   Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   assertFalse(f.inFlight);assertEquals(Follow.READY,f.status);
   assertEquals(135000L,f.videoMs);
   state(q,PlaybackState.STATE_PAUSED,340000L,0f,FloatService.now());
   f.requestSample();
   var last=new java.util.concurrent.CountDownLatch(1);f.samples.post(last::countDown);
   assertTrue(last.await(3,java.util.concurrent.TimeUnit.SECONDS));
   f.onStartCommand(intent("S02E04",false),0,2);
   Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   assertNull(f.worker);assertFalse(f.sync);assertEquals(0,f.videoMs);
   assertEquals("S02E04",f.id);assertEquals(0,f.tl.at(FloatService.now()));
  }finally{sessions.clearControllers();c.destroy();}
 }
}

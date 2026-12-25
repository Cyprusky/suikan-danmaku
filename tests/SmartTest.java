package me.svepisode.floatdm;

import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Looper;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowMediaSessionManager;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.shadows.ShadowSystemClock;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={27,28,33})
@LooperMode(LooperMode.Mode.PAUSED)
public class SmartTest {
 private static final String DRIVE="com.quark.clouddrive",VLC="org.videolan.vlc";
 private static final String ONE=sample(1),TWO=sample(2);
 private static String sample(int ep){return "《硅谷》 - "+Timeline.id(1,ep)+" - 样例.mkv";}
 private ServiceController<FloatService> service;
 private FloatService f;
 private ShadowMediaSessionManager sessions;
 private Series show;
 private long reportedAt;

 @Before public void setup() throws Exception {
  ShadowSettings.setCanDrawOverlays(true);
  ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
  service=Robolectric.buildService(FloatService.class).create();
  f=service.get();
  sessions=Shadows.shadowOf(f.getSystemService(MediaSessionManager.class));
  sessions.clearControllers();
  show=Series.load(f,Series.SV);
  var cache=show.cache(f);
  // Distinguishable timelines catch a correct label attached to the wrong data.
  for(int ep=1;ep<=2;ep++){
   cache.put(Timeline.id(1,ep),Arrays.asList(
    new DanmuParser.Entry(ep*1000,1,0xffffff,"测试第"+ep+"集"),
    new DanmuParser.Entry(ep*1000+100,5,0x77bbff,"顶部"+ep)),false);
  }
 }
 @After public void cleanup(){
  if(sessions!=null)sessions.clearControllers();
  if(service!=null)service.destroy();
 }

 private MediaController add(String pkg,String title,long pos,boolean playing){
  MediaController c=Shadow.newInstanceOf(MediaController.class);
  Shadows.shadowOf(c).setPackageName(pkg);
  video(c,title,pos,playing);
  sessions.addController(c);
  return c;
 }
 private void video(MediaController c,String title,long pos,boolean playing){
  reportedAt=FloatService.now();
  Shadows.shadowOf(c).setMetadata(title==null?null:new MediaMetadata.Builder()
    .putString(MediaMetadata.METADATA_KEY_TITLE,title)
    .putLong(MediaMetadata.METADATA_KEY_DURATION,1800000L).build());
  Shadows.shadowOf(c).setPlaybackState(new PlaybackState.Builder()
    .setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,
      pos,playing?1f:0f,reportedAt).build());
 }
 private void start(String player){
  PlayerPrefs.prefs(f).edit().putString("source",player).apply();
  f.onStartCommand(new Intent().putExtra("show",Series.SV).putExtra("id","S01E01")
    .putExtra("sync",true).putExtra("smart",true).putExtra("online",false),0,1);
  assertTrue(FloatService.visible);
  assertNotNull(f.smart);
  // Feed deterministic snapshots without a competing timer.
  f.ui.removeCallbacks(f.timer);
 }
 private void sample(){f.followOnce();f.update();}
 private void fence() throws Exception {
  f.smart.engine.submit(()->{}).get(5,TimeUnit.SECONDS);
 }
 private void drain() throws Exception {
  fence();
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 private void ready(int ep,long pos,boolean playing){
  String id=Timeline.id(1,ep);
  assertFalse(f.smart.detail,f.waiting());assertFalse(f.board.hidden);
  assertEquals(Follow.READY,f.status);
  assertEquals(id,f.id);assertEquals(id,f.editKey);
  assertArrayEquals(new int[]{ep*1000,ep*1000+100},f.board.times);
  assertEquals(playing,f.tl.running);assertEquals(pos+(playing?f.tl.start-reportedAt:0),f.videoMs);
  assertEquals(1,f.getSharedPreferences("pick",0).getInt("s",-1));
  assertEquals(ep,f.getSharedPreferences("pick",0).getInt("e",-1));
 }
 private MediaController startFirst() throws Exception {
  MediaController c=add(DRIVE,ONE,30000,true);
  start("quark");
  assertTrue(f.waiting());assertTrue(f.board.hidden);
  sample();drain();ready(1,30000,true);
  return c;
 }

 @Test public void switchesBothWaysAndKeepsOffsetsPerEpisode() throws Exception {
  var c=startFirst();
  video(c,ONE,45000,false);sample();
  f.offset(-5000);assertEquals(40000,f.tl.base);
  Board first=f.board;
  video(c,TWO,50000,true);sample();
  assertTrue(f.waiting());assertTrue(first.hidden);assertFalse(f.tl.running);
  sample();fence();
  // A newer pause arrives after the worker posts its result but before attachment.
  video(c,TWO,57000,false);sample();drain();
  ready(2,57000,false);
  assertNotSame(first,f.board);assertEquals(0L,f.delta);assertEquals(57000,f.tl.base);
  Board second=f.board;
  video(c,ONE,55000,false);sample();sample();drain();
  ready(1,55000,false);
  assertNotSame(second,f.board);assertEquals(-5000L,f.delta);assertEquals(50000,f.tl.base);
 }

 @Test public void stalePostedMatchCannotReplaceTheReturnedEpisode() throws Exception {
  var c=startFirst();
  Board first=f.board;
  long selected=f.getSharedPreferences("pick",0).getLong("episodeChanged",0);
  video(c,TWO,12000,true);sample();sample();
  fence(); // The E02 completion is already enqueued on the paused main looper.
  assertTrue(f.waiting());assertTrue(first.hidden);
  video(c,ONE,72500,false);sample();drain();
  ready(1,72500,false);
  assertSame(first,f.board);
  assertEquals(selected,f.getSharedPreferences("pick",0).getLong("episodeChanged",0));
 }

 @Test public void pauseSeekAndResumeUnderSameTitleDoNotRecreateBoard() throws Exception {
  var c=startFirst();
  Board first=f.board;Timeline clock=f.tl;
  for(long pos:new long[]{31000,700000,10000,0,65000}){
   video(c,ONE,pos,false);sample();drain();
   ready(1,pos,false);assertEquals(pos,f.tl.base);
   assertSame(first,f.board);assertSame(clock,f.tl);
  }
  video(c,ONE,66000,true);sample();drain();
  ready(1,66000,true);assertSame(first,f.board);assertSame(clock,f.tl);
 }

 @Test public void noTitleWaitsAndNeverShowsThePreviouslyLoadedComments() throws Exception {
  var c=add(DRIVE,null,45000,true);
  start("quark");sample();drain();
  assertEquals("等片名",f.smart.phase);assertTrue(f.board.hidden);
  assertFalse(f.tl.running);assertEquals(0,f.board.times.length);
  video(c,TWO,37000,true);sample();sample();drain();ready(2,37000,true);
  video(c,"  ",67000,true);sample();sample();drain();
  assertEquals("等片名",f.smart.phase);assertTrue(f.board.hidden);assertFalse(f.tl.running);
  sessions.clearControllers();sample();drain();
  assertEquals("等播放器",f.smart.phase);assertTrue(f.board.hidden);
  add(DRIVE,ONE,22000,false);sample();sample();drain();ready(1,22000,false);
 }

 @Test public void selectedPlayerUsesAlbumAndIgnoresOtherPlayingSessions() throws Exception {
  add(DRIVE,ONE,21000,true);
  var selected=add(VLC,null,93000,false);
  Shadows.shadowOf(selected).setMetadata(new MediaMetadata.Builder()
    .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE,"第2集")
    .putString(MediaMetadata.METADATA_KEY_ALBUM,"硅谷 第一季").build());
  start(VLC);sample();drain();
  ready(2,93000,false);
  sessions.clearControllers();
  add(DRIVE,ONE,22000,true);sample();sample();drain();
  assertTrue(f.waiting());assertTrue(f.board.hidden);assertFalse(f.tl.running);
 }

 @Test public void localAliasAndManualOffsetAreScopedToThePlayer() throws Exception {
  var base=new AutoMatch.Target(show,1,1);
  var english=new AutoMatch.Clue("Silicon.Valley.S01E02.sample.webm","",0);
  assertEquals("S01E02",AutoMatch.local(f,"quark",english,base).id);
  var alias=new AutoMatch.Clue("样例剧S01E01.mp4","",0);
  assertNull(AutoMatch.local(f,"quark",alias,base));
  AutoMatch.remember(f,"quark",alias,new AutoMatch.Target(show,1,2));
  assertEquals("S01E02",AutoMatch.local(f,"quark",alias,base).id);
  assertNull(AutoMatch.local(f,VLC,alias,base));
  var next=new AutoMatch.Clue("样例剧S01E02.mp4","",0);
  assertEquals("S01E03",AutoMatch.local(f,"quark",next,base).id);
 }
}

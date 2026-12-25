package me.svepisode.floatdm;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import java.util.Arrays;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowMediaSessionManager;
import static android.media.session.PlaybackState.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={27,28,33})
public class ClockTest {
 private static final String PLAYER="org.example.video";
 private Context app;
 private ShadowMediaSessionManager sessions;

 @Before public void setup(){
  app=RuntimeEnvironment.getApplication();
  sessions=Shadows.shadowOf(app.getSystemService(MediaSessionManager.class));
  sessions.clearControllers();
 }
 @After public void cleanup(){sessions.clearControllers();}

 private static PlaybackState state(int code,long pos,long stamp){
  return new PlaybackState.Builder().setState(code,pos,code==STATE_PLAYING?1.25f:0f,stamp).build();
 }
 private MediaController add(String name,PlaybackState state,MediaMetadata metadata){
  MediaController c=Shadow.newInstanceOf(MediaController.class);
  Shadows.shadowOf(c).setPackageName(name);
  Shadows.shadowOf(c).setPlaybackState(state);
  Shadows.shadowOf(c).setMetadata(metadata);
  sessions.addController(c);
  return c;
 }
 private static MediaMetadata info(String title){
  return new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title)
   .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE,"备用标题")
   .putString(MediaMetadata.METADATA_KEY_ALBUM,"  测试剧  ")
   .putLong(MediaMetadata.METADATA_KEY_DURATION,1799500L).build();
 }
 private static void assertEmpty(QuarkClock.Sample sample){
  assertNotNull(sample);assertNull(sample.state);assertEquals("",sample.pkg);
  assertEquals("",sample.title);assertEquals("",sample.album);assertEquals(0L,sample.duration);
 }

 @Test public void defaultAcceptsOnlyQuarkAndExplicitPackagesAreExact(){
  add(PLAYER+".beta",state(STATE_PLAYING,100,1000),info("other"));
  add(PLAYER,state(STATE_PAUSED,12345,1500),info("chosen"));
  assertEmpty(new QuarkClock(app).snapshot());
  assertEmpty(new QuarkClock(app,"org.example",true).snapshot());
  assertEmpty(new QuarkClock(app,"*",true).snapshot());
  add("com.quark.browser",state(STATE_PAUSED,3000,2500),info("browser"));
  add("com.quark.clouddrive",state(STATE_PLAYING,5000,2000),info("drive"));
  var quark=new QuarkClock(app);
  assertEquals(5000,quark.read().getPosition());
  assertEquals("com.quark.clouddrive",quark.snapshot().pkg);
  assertEquals("",quark.snapshot().title);
  assertEquals("drive",new QuarkClock(app,"quark",true).snapshot().title);
  assertEquals("browser",new QuarkClock(app,"com.quark.browser",true).snapshot().title);
  var user=new QuarkClock(app,PLAYER,true);
  var sample=user.snapshot();
  assertEquals(PLAYER,sample.pkg);assertEquals("chosen",sample.title);
  assertEquals(12345,user.read().getPosition());
  Timeline timeline=new Timeline(60000);
  assertEquals(Follow.READY,QuarkClock.apply(sample.state,timeline));
  assertEquals(12345L,timeline.base);assertFalse(timeline.running);
 }

 @Test public void chosenMetadataFallsBackAndNeverLeaksAcrossChanges(){
  var c=add(PLAYER,state(STATE_PLAYING,7900,2600),info("  S02E03  "));
  var clock=new QuarkClock(app,PLAYER,true);
  var first=clock.snapshot();
  assertEquals("S02E03",first.title);assertEquals("测试剧",first.album);
  assertEquals(1799500L,first.duration);
  assertEquals(1.25f,first.state.getPlaybackSpeed(),0f);
  var blind=new QuarkClock(app,PLAYER,false).snapshot();
  assertEquals(7900L,blind.state.getPosition());assertEquals(PLAYER,blind.pkg);
  assertEquals("",blind.title);assertEquals("",blind.album);assertEquals(0L,blind.duration);
  Shadows.shadowOf(c).setMetadata(new MediaMetadata.Builder()
   .putString(MediaMetadata.METADATA_KEY_TITLE,"  ")
   .putText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE,"第五集")
   .putLong(MediaMetadata.METADATA_KEY_DURATION,-1).build());
  var second=clock.snapshot();
  assertEquals("第五集",second.title);assertEquals("",second.album);assertEquals(0L,second.duration);
  Shadows.shadowOf(c).setMetadata(null);
  var noTitle=clock.snapshot();
  assertEquals("",noTitle.title);assertEquals("",noTitle.album);assertEquals(0L,noTitle.duration);
  assertEquals(7900L,noTitle.state.getPosition());
  sessions.clearControllers();
  assertEmpty(clock.snapshot());assertNull(clock.read());
 }

 @Test public void picksNewestIdleSessionAndPrioritizesPlaying(){
  var clock=new QuarkClock(app,PLAYER,true);
  add(PLAYER,null,info("missing"));
  add(PLAYER,state(STATE_STOPPED,0,9000),info("stopped"));
  add(PLAYER,state(STATE_ERROR,0,11000),info("error"));
  assertEmpty(clock.snapshot());
  add(PLAYER,state(STATE_CONNECTING,1000,2000),info("connecting"));
  add(PLAYER,state(STATE_BUFFERING,2000,3000),info("buffering"));
  add(PLAYER,state(STATE_PAUSED,3000,1000),info("paused"));
  assertEquals("buffering",clock.snapshot().title);
  assertEquals(2000L,clock.read().getPosition());
  add(PLAYER,state(STATE_PLAYING,4000,500),info("playing"));
  assertEquals("playing",clock.snapshot().title);
  assertEquals(4000L,clock.read().getPosition());
 }

 // Count binder-facing calls to distinguish suppressing text from never reading it.
 @Implements(MediaController.class)
 public static class Probe {
  String pkg;
  int states,metadata;
  boolean broken;
  @Implementation protected String getPackageName(){return pkg;}
  @Implementation protected PlaybackState getPlaybackState(){
   states++;return state(STATE_PLAYING,8800,2300);
  }
  @Implementation protected MediaMetadata getMetadata(){
   metadata++;
   if(broken)throw new IllegalStateException("session ended");
   return info("selected");
  }
 }
 private Probe probe(String pkg){
  MediaController c=Shadow.newInstanceOf(MediaController.class);
  Probe p=Shadow.extract(c);p.pkg=pkg;
  sessions.addController(c);
  return p;
 }
 @Test @Config(shadows=Probe.class)
 public void pickerOnlyReadsPackageNamesAndMetadataIsOptIn(){
  Probe other=probe("org.example.unselected"),selected=probe(PLAYER),duplicate=probe(PLAYER);
  assertEquals(Arrays.asList(other.pkg,PLAYER),QuarkClock.active(app));
  assertEquals(0,other.states+selected.states+duplicate.states);
  assertEquals(0,other.metadata+selected.metadata+duplicate.metadata);
  var clock=new QuarkClock(app,PLAYER,true);
  assertNotNull(clock.read());
  assertNotNull(new QuarkClock(app,PLAYER,false).snapshot().state);
  assertEquals(0,selected.metadata);
  assertEquals("selected",clock.snapshot().title);
  assertEquals(1,selected.metadata);
  selected.broken=true;
  var interrupted=clock.snapshot();
  assertEquals(8800L,interrupted.state.getPosition());assertEquals("",interrupted.title);
  assertEquals(0,other.states+other.metadata+duplicate.metadata);
 }
}

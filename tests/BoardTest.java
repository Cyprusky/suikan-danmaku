package me.svepisode.floatdm;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static me.svepisode.floatdm.Ui.dp;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={27,28,33})
public class BoardTest {
 private static final int WHITE=0xffffff;
 private static DanmuParser.Entry row(int ms,int mode,int rgb,String text){
  return new DanmuParser.Entry(ms,mode,rgb,text);
 }
 private static DanmuStyle defaults(){
  DanmuStyle s=new DanmuStyle();
  s.size=17;s.area=100;s.speed=100;s.density=100;
  s.outline=false;s.merge=s.color=s.top=s.bottom=s.scroll=s.protect=true;
  return s;
 }
 private static Board board(DanmuStyle s,DanmuParser.Entry... entries){
  Board b=new Board(RuntimeEnvironment.getApplication(),Arrays.asList(entries),new Timeline(600000),s);
  resize(b,820,400);
  return b;
 }
 private static void resize(Board b,int w,int h){
  b.layout(0,0,dp(b.getContext(),w),dp(b.getContext(),h));
 }

 // Snapshot paint values at each draw call because the board reuses its Paint objects.
 private static class Ink {
  final String text;
  final float x,y,size;
  final int color;
  final Paint.Style kind;
  final Typeface face;
  Ink(String t,float x,float y,Paint p){
   text=t;this.x=x;this.y=y;size=p.getTextSize();color=p.getColor();
   kind=p.getStyle();face=p.getTypeface();
  }
 }
 private static class Frame extends Canvas {
  final List<Ink> glyphs=new ArrayList<>();
  @Override public void drawText(String t,float x,float y,Paint p){
   glyphs.add(new Ink(t,x,y,p));
  }
  Ink find(String t){
   for(Ink k:glyphs)if(k.text.equals(t)&&k.kind==Paint.Style.FILL)return k;
   throw new AssertionError("Missing text: "+t);
  }
 }
 private static Frame at(Board b,int ms){
  // A paused timeline gives an exact media time, independent of simulator frame jitter.
  b.tl.seek(ms,FloatService.now());
  Frame result=new Frame();
  b.onDraw(result);
  return result;
 }
 private static int visible(Board b){
  int count=0;
  for(int lane:b.tracks)if(lane>=0)count++;
  return count;
 }

 @Test public void fixedEdgesAndScrollingShareRowsWithoutOverlap(){
  DanmuStyle s=defaults();
  Board b=board(s,row(1000,1,WHITE,"move"),row(1000,5,0x67cbab,"top"),
    row(1000,4,WHITE,"bottom"));
  Frame a=at(b,1400),z=at(b,2600);
  assertEquals(3,a.glyphs.size());
  assertEquals(0,b.tracks[1]);
  assertEquals(b.lanes-1,b.tracks[2]);
  assertTrue(a.find("top").y<a.find("move").y);
  assertTrue(a.find("move").y<a.find("bottom").y);
  assertTrue(a.find("bottom").y<=b.getHeight()*.78f);
  assertEquals(0xff67cbab,a.find("top").color);
  assertEquals(0xffffffff,a.find("bottom").color);
  assertEquals((b.getWidth()-b.widths[1])/2f,a.find("top").x,.01f);
  assertEquals(a.find("top").x,z.find("top").x,0f);
  assertEquals(a.find("bottom").x,z.find("bottom").x,0f);
  assertTrue(z.find("move").x<a.find("move").x);
  assertEquals(1,at(b,5001).glyphs.size());
 }

 @Test public void filtersCanBeCombinedAndCleared(){
  DanmuStyle s=defaults();
  Board b=board(s,row(1000,1,WHITE,"keep"),row(1000,4,WHITE,"bottom"),
    row(1000,5,WHITE,"top"),row(1000,1,0xff0055,"color"),row(1000,1,WHITE,"剧透别看"),
    row(1000,1,WHITE,"广告"),row(1000,1,WHITE,"spam"),row(1000,1,WHITE,"屏蔽"));
  assertEquals(8,at(b,1500).glyphs.size());
  s.keywords("剧透，广告,spam\n屏蔽");
  s.color=false;
  b.applyStyle(s);
  assertEquals(3,at(b,1500).glyphs.size());
  for(int i=3;i<8;i++)assertEquals(-1,b.tracks[i]);
  s.top=s.bottom=false;b.applyStyle(s);
  Frame only=at(b,1500);
  assertEquals(1,only.glyphs.size());only.find("keep");
  s.scroll=false;s.bottom=true;b.applyStyle(s);
  only=at(b,1500);
  assertEquals(1,only.glyphs.size());only.find("bottom");
  s.bottom=false;b.applyStyle(s);
  assertTrue(at(b,1500).glyphs.isEmpty());
  s.keywords("");s.scroll=s.top=s.bottom=s.color=true;b.applyStyle(s);
  assertEquals(8,at(b,1500).glyphs.size());
 }

 @Test public void mergeIsTimeBoundedAndReversible(){
  DanmuStyle s=defaults();
  Board b=board(s,row(1000,1,WHITE,"同文"),row(1200,1,WHITE,"同文"),
   row(2200,1,WHITE,"同文"),row(8500,1,WHITE,"同文"));
  Frame a=at(b,2500);assertEquals(1,a.glyphs.size());a.find("同文 ×3");
  assertEquals(2,visible(b));
  Frame later=at(b,9000);assertEquals(1,later.glyphs.size());later.find("同文");
  s.merge=false;b.applyStyle(s);
  assertEquals(3,at(b,2500).glyphs.size());assertEquals(4,visible(b));
  s.merge=true;b.applyStyle(s);
  at(b,2500).find("同文 ×3");
 }

 @Test public void areaProtectionFontAndSpeedUpdateWhilePaused(){
  DanmuStyle s=defaults();
  Board b=board(s,row(1000,4,WHITE,"anchor"),row(1000,1,WHITE,"moving"));
  Frame protectedFrame=at(b,2000);
  int protectedLanes=b.lanes;
  s.protect=false;b.applyStyle(s);
  Frame full=at(b,2000);
  assertTrue(b.lanes>protectedLanes);
  assertTrue(full.find("anchor").y>protectedFrame.find("anchor").y);
  s.area=50;s.speed=50;s.bold=true;s.size=26;s.outline=true;b.applyStyle(s);
  Frame slow=at(b,2000);
  assertTrue(b.lanes<protectedLanes);
  assertTrue(slow.find("anchor").y<=b.getHeight()*.5f);
  assertEquals(4,slow.glyphs.size());
  assertEquals(Paint.Style.STROKE,slow.glyphs.get(0).kind);
  assertEquals(Typeface.DEFAULT_BOLD,slow.find("moving").face);
  assertEquals(dp(b.getContext(),26),slow.find("moving").size,0f);
  int before=b.lanes;
  resize(b,820,800);
  Frame tall=at(b,2000);
  assertTrue(b.lanes>before);
  assertTrue(tall.find("anchor").y>slow.find("anchor").y);
  assertEquals(4,at(b,4000).glyphs.size());
  s.speed=180;s.outline=false;b.applyStyle(s);
  assertTrue(at(b,2000).find("moving").x<slow.find("moving").x);
  assertEquals(1,at(b,4000).glyphs.size());
 }

 @Test public void densityIsStableAcrossSeekAndStyleChanges(){
  DanmuStyle s=defaults();
  DanmuParser.Entry[] rows=new DanmuParser.Entry[100];
  for(int i=0;i<100;i++)rows[i]=row(1000+2000*i,1,WHITE,"message"+i);
  Board b=board(s,rows);
  at(b,2200);assertEquals(100,visible(b));
  s.density=20;b.applyStyle(s);
  at(b,180000);assertEquals(20,visible(b));
  int[] selected=b.tracks.clone();
  b.applyStyle(s);at(b,2000);
  assertArrayEquals(selected,b.tracks);
  s.density=60;b.applyStyle(s);
  at(b,160000);assertEquals(60,visible(b));
  for(int i=0;i<100;i++)if(selected[i]>=0)assertTrue(b.tracks[i]>=0);
 }

 @Test public void denseBurstsQueueBrieflyAndKeepStartTimesSorted(){
  DanmuStyle s=defaults();s.size=26;s.area=50;
  DanmuParser.Entry[] rows=new DanmuParser.Entry[90];
  for(int i=0;i<rows.length;i++)rows[i]=row(1000+i,1,WHITE,"line"+i);
  Board b=board(s,rows);resize(b,820,102);
  Frame f=at(b,2800);
  assertEquals(1,b.lanes);
  assertTrue(visible(b)>1&&visible(b)<rows.length);
  for(int i=1;i<rows.length;i++){
   assertTrue(b.starts[i]>=b.starts[i-1]);
   if(b.tracks[i]>=0)assertTrue(b.starts[i]-b.times[i]<=1550);
  }
  float right=-1;
  for(int i=0;i<rows.length;i++)if(b.tracks[i]>=0){
   float x=f.find(rows[i].text).x;
   assertTrue(x>right);right=x+b.widths[i];
  }
 }

 @Test public void mutingNeverOverridesMissingSessionOrChangesTime(){
  Board b=board(defaults(),row(1000,1,WHITE,"one"));
  Frame a=at(b,2000);a.find("one");
  b.setMuted(true);
  Frame m=new Frame();b.onDraw(m);assertTrue(m.glyphs.isEmpty());
  assertFalse(b.hidden);assertEquals(2000,b.tl.base);
  b.hidden=true;b.setMuted(false);
  Frame h=new Frame();b.onDraw(h);assertTrue(h.glyphs.isEmpty());
  b.hidden=false;
  Frame r=new Frame();b.onDraw(r);
  assertEquals(a.find("one").x,r.find("one").x,0f);
 }
}

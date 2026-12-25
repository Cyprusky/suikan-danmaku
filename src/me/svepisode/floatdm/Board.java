package me.svepisode.floatdm;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import static me.svepisode.floatdm.Ui.dp;

final class Board extends View {
 private static final int TOP=5, BOTTOM=4, MERGE_MS=5000, MAX_WAIT_MS=1550;
 private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
 final int[] times,starts,tracks;
 final String[] lines;
 final float[] widths;
 private final DanmuParser.Entry[] source;
 private final int[] counts;
 private final TextPaint fill=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
 private final Paint outline=new Paint();
 final Timeline tl;
 final MotionClock motion=new MotionClock();
 private DanmuStyle style;
 int pixelWidth,lanes;
 private int pixelHeight,fixedMs;
 private float step,firstBaseline,pxPerMs;
 private long maxLife;
 boolean hidden;
 private boolean muted,dirty;
 // getDrawingTime uses uptime. PlaybackState uses elapsedRealtime. Screen off
 // stops the service so this offset is stable for the lifetime of the view.
 private final long clockOffset=SystemClock.elapsedRealtime()-SystemClock.uptimeMillis();

 Board(Context c,List<DanmuParser.Entry> messages,Timeline tl,DanmuStyle style){
  super(c);this.tl=tl;
  int n=messages.size();
  source=messages.toArray(new DanmuParser.Entry[n]);
  times=new int[n];starts=new int[n];tracks=new int[n];counts=new int[n];
  lines=new String[n];widths=new float[n];
  for(int i=0;i<n;i++)times[i]=source[i].ms;
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  applyStyle(style);
 }

 void applyStyle(DanmuStyle value){
  style=value;
  // Coalesce slider callbacks before the next frame. Opacity belongs to the window.
  dirty=true;
  invalidate();
 }

 void setMuted(boolean value){
  if(muted==value)return;
  muted=value;
  motion.reset();
  invalidate();
 }

 private void filter(){
  Arrays.fill(counts,0);
  HashMap<String,Integer> recent=style.merge?new HashMap<>():null;
  for(int i=0;i<source.length;i++){
   DanmuParser.Entry e=source[i];
   boolean show=e.mode==TOP?style.top:e.mode==BOTTOM?style.bottom:style.scroll;
   if(!show||(!style.color&&(e.color&0xffffff)!=0xffffff)||
      e.text.isEmpty()||style.blocks(e.text))continue;
   if(recent!=null){
    Integer first=recent.get(e.text);
    if(first!=null && times[i]-times[first]<=MERGE_MS){
     counts[first]++;
     continue;
    }
    recent.put(e.text,i);
   }
   counts[i]=1;
  }
  // The same percentage always selects the same comments, including after seeking.
  int rank=0;
  for(int i=0;i<counts.length;i++)if(counts[i]!=0){
   if(rank>=style.density)counts[i]=0;
   rank=(rank+37)%100;
  }
 }

 private int nextFixed(int from,int mode){
  for(int j=from;j<source.length;j++)if(counts[j]!=0&&source[j].mode==mode)return j;
  return source.length;
 }

 private void measureLine(int i,boolean fixed,float size,boolean fontChanged,boolean resized){
  String suffix=counts[i]>1?" ×"+counts[i]:"";
  String text=source[i].text;
  String line=suffix.isEmpty()?text:text+suffix;
  if(!fontChanged&&!(fixed&&resized)&&line.equals(lines[i]))return;
  float width=fill.measureText(line);
  // Fixed comments cannot pan in from offscreen. Keep their count visible too.
  if(fixed&&width>pixelWidth-size){
   float space=Math.max(0,pixelWidth-size-fill.measureText(suffix));
   line=TextUtils.ellipsize(text,fill,space,TextUtils.TruncateAt.END).toString()+suffix;
   width=fill.measureText(line);
  }
  lines[i]=line; widths[i]=width;
 }

 void plan(){
  boolean resized=pixelWidth!=getWidth();
  pixelWidth=getWidth();pixelHeight=getHeight();
  if(pixelWidth<=0||pixelHeight<=0)return;
  dirty=false;
  float size=dp(getContext(),style.size);
  Typeface face=style.bold?Typeface.DEFAULT_BOLD:MEDIUM;
  boolean fontChanged=fill.getTextSize()!=size||fill.getTypeface()!=face;
  if(fontChanged||resized)Arrays.fill(lines,null);
  fill.setStyle(Paint.Style.FILL);fill.setTypeface(face);fill.setTextSize(size);
  outline.set(fill);
  outline.setStyle(Paint.Style.STROKE);
  outline.setStrokeWidth(Math.max(1f,size*.115f));
  outline.setStrokeJoin(Paint.Join.ROUND);

  Paint.FontMetrics fm=fill.getFontMetrics();
  float height=pixelHeight*Math.min(style.area,style.protect?78:100)/100f;
  float lineHeight=(float)Math.ceil(Math.max(size*1.5f,fm.descent-fm.ascent+size*.25f));
  lanes=Math.max(1,(int)(height/lineHeight));
  step=lanes>1?(height-lineHeight)/(lanes-1):lineHeight;
  firstBaseline=(Math.min(height,lineHeight)-fm.ascent-fm.descent)*.5f;
  pxPerMs=Math.max(pixelWidth/6200f,dp(getContext(),88)/1000f)*style.speed/100f;
  fixedMs=Math.round(4000f*100/style.speed);
  filter();
  // A scrolling line can follow as soon as the previous tail clears the right
  // edge. A stationary line must wait until the entire row has cleared.
  long[] scrollFree=new long[lanes],fixedFree=new long[lanes];
  maxLife=0;
  int previous=0,nextTop=0,nextBottom=0;
  for(int i=0;i<times.length;i++){
   int at=starts[i]=Math.max(previous,times[i]);
   tracks[i]=-1;
   if(counts[i]==0)continue;
   int mode=source[i].mode;
   boolean fixed=mode==TOP||mode==BOTTOM;
   measureLine(i,fixed,size,fontChanged,resized);
   int lane=-1;
   long ready=Long.MAX_VALUE;
   long life=fixed?fixedMs:(long)Math.ceil((widths[i]+pixelWidth+size)/pxPerMs);
   if(fixed){
    for(int j=0;j<(lanes+1)/2;j++){
     int l=mode==TOP?j:lanes-1-j;
     if(fixedFree[l]<ready){lane=l;ready=fixedFree[l];}
     if(ready<=at)break;
    }
   }else{
    // Leave an edge free only when a fixed comment is actually approaching.
    if(nextTop<=i)nextTop=nextFixed(i+1,TOP);
    if(nextBottom<=i)nextBottom=nextFixed(i+1,BOTTOM);
    for(int l=0;l<lanes;l++){
     long exit=Math.max(at,scrollFree[l])+life;
     if(lanes>1&&l==0&&nextTop<times.length&&times[nextTop]<exit)continue;
     if(lanes>1&&l==lanes-1&&nextBottom<times.length&&times[nextBottom]<exit)continue;
     if(scrollFree[l]<ready){lane=l;ready=scrollFree[l];}
    }
   }
   if(lane<0||ready>Integer.MAX_VALUE||ready-times[i]>MAX_WAIT_MS)continue;
   previous=starts[i]=Math.max(at,(int)ready);
   tracks[i]=lane;
   fixedFree[lane]=previous+life;
   scrollFree[lane]=fixed?fixedFree[lane]:previous+(long)Math.ceil((widths[i]+size*1.9f)/pxPerMs);
   maxLife=Math.max(maxLife,life);
  }
 }

 @Override protected void onDetachedFromWindow(){motion.reset();super.onDetachedFromWindow();}

 @Override protected void onDraw(Canvas c){
  if(hidden||muted){motion.reset();return;}
  if(dirty||pixelWidth!=getWidth()||pixelHeight!=getHeight())plan();
  if(pixelWidth<=0||pixelHeight<=0||maxLife==0)return;
  long stamp=getDrawingTime();
  long frameMs=stamp>0?stamp+clockOffset:FloatService.now();
  long raw=tl.at(frameMs);
  if(raw>=tl.length||(!tl.running&&raw==0)){motion.reset();return;}
  float rate=tl.running?(tl.followSpeed>0?tl.followSpeed:Timeline.RATES[tl.speed]):0f;
  double time=motion.step(frameMs,raw,rate);
  for(int i=Timeline.lower(starts,(long)time-maxLife);i<starts.length&&starts[i]<=time;i++){
   if(tracks[i]<0)continue;
   double age=time-starts[i];
   DanmuParser.Entry e=source[i];
   float x;
   if(e.mode==TOP||e.mode==BOTTOM){
    if(age>=fixedMs)continue;
    x=(pixelWidth-widths[i])*.5f;
   }else{
    x=pixelWidth-(float)(age*pxPerMs);
    if(x+widths[i]<0)continue;
   }
   float y=firstBaseline+step*tracks[i];
   fill.setColor(0xff000000|e.color);
   if(style.outline){
    int light=Color.red(e.color)*3+Color.green(e.color)*6+Color.blue(e.color);
    outline.setColor(light<780?0xf7ffffff:0xf7000000);
    c.drawText(lines[i],x,y,outline);
   }
   c.drawText(lines[i],x,y,fill);
  }
  if(tl.running)postInvalidateOnAnimation();
 }
}

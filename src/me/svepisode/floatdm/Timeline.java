package me.svepisode.floatdm;
import java.util.Locale;
final class Timeline {
 static final int[] COUNT={8,10,10,10,8,7};
 static final float[] RATES={1f,1.25f,1.5f,1.75f,2f,0.75f};
 static String id(int s,int e){return String.format(Locale.ROOT,"S%02dE%02d",s,e);}
 static String time(long t){return String.format(Locale.ROOT,"%02d:%02d",t/60000,(t/1000)%60);}
 long length,base,start;
 int speed;
 float followSpeed=0;
 void follow(long pos,long stamp,float rate,long delta,long now){
  start=now;
  base=pos+Math.round((now-stamp)*rate)+delta;
  followSpeed=rate;
  running=rate>0 && base<length;
 }
 boolean running;
 Timeline(long length){this.length=length;}
 long at(long now){return Math.max(0,Math.min(length, base+(running?Math.round((now-start)*(followSpeed>0?followSpeed:RATES[speed])):0)));}
 void seek(long ms,long now){base=Math.min(length,Math.max(0,ms));start=now;if(base>=length) running=false;}
 void toggle(long now){long t=at(now);if(t>=length){seek(0,now);running=true;}else {seek(t,now);running=!running;}}
 void setSpeed(int n,long now){seek(at(now),now);speed=n;}
 static int lower(int[] list,long v){int l=0,h=list.length;while(l<h){int m=(l+h)>>>1;if(list[m]<v)l=m+1;else h=m;}return l;}
}

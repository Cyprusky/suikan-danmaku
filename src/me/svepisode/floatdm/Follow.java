package me.svepisode.floatdm;
final class Follow {
 static final int WAIT=0, READY=1, NO_POSITION=2, NO_CLOCK=3;
 static boolean accepts(String pkg){
  return "com.quark.browser".equals(pkg)||"com.quark.clouddrive".equals(pkg);
 }
 // A session is sampled in Android's elapsedRealtime clock domain.
 static int apply(Timeline t,long pos,long updated,boolean playing,float rate,long now,long delta){
  if(pos<0){freeze(t,now);return NO_POSITION;}
  if(playing&&(updated<=0||updated>now+1000||!(rate>0&&rate<=8))){
   t.follow(pos,now,0f,delta,now);return NO_CLOCK;
  }
  if(pos>t.length+15000){freeze(t,now);return NO_POSITION;}
  t.follow(pos,Math.min(updated,now),playing?rate:0f,delta,now);return READY;
 }
 static void freeze(Timeline t,long now){long current=t.at(now);t.running=false;t.base=current;t.start=now;t.followSpeed=0;}
}

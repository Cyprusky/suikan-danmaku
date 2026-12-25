package me.svepisode.floatdm;

// Presentation only. The actual playback time and the per-scene edit list
// always use the unfiltered media session clock.
final class MotionClock {
 private static final long SEEK_MS=1250;
 private long lastFrame;
 private double visible;
 private float lastRate;
 private boolean haveSample;
 void reset(){haveSample=false;}
 double step(long frameMs,long targetMs,float rate){
  long dt=frameMs-lastFrame;
  double projected=visible+dt*(double)rate;
  double error=targetMs-projected;
  if(!haveSample || rate<=0f || rate!=lastRate || dt<0 || dt>500 ||
     targetMs<=0 || Math.abs(error)>=SEEK_MS){
   visible=targetMs;
  }else{
   // Never step back on a small timing correction. Steer by at most 6%
   // of normal motion and ignore one or two frames of timestamp jitter.
   double drift=Math.copySign(Math.max(0,Math.abs(error)-32),error);
   double limit=dt*(double)rate*.06;
   double adjustment=Math.max(-limit,Math.min(limit,drift*dt/2100.0));
   visible=projected+adjustment;
  }
  lastFrame=frameMs;lastRate=rate;haveSample=true;
  return visible;
 }
}

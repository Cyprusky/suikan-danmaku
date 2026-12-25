package me.svepisode.floatdm;
public class TimingTest {
 static int tests;
 static void ok(boolean c){tests++;if(!c)throw new AssertionError("test #"+tests);}
 public static void main(String[] args){
  Timeline t=new Timeline(1761000);
  ok(Follow.accepts("com.quark.clouddrive"));ok(Follow.accepts("com.quark.browser"));ok(!Follow.accepts("com.example"));
  ok(Follow.apply(t,80000,1000,true,1,2000,0)==Follow.READY);
  ok(t.at(3000)==82000); // extrapolation
  Follow.apply(t,82000,3000,false,0,3100,0);ok(t.at(120000)==82000&&!t.running);
  Follow.apply(t,600000,121000,true,1.5f,121500,0);ok(t.at(122000)==601500);
  Follow.apply(t,60000,122000,true,2f,122500,-1000);ok(t.at(123000)==61000);
  Follow.apply(t,11000,123000,false,0,123150,3000);ok(t.at(123200)==14000);
  Follow.apply(t,0,123300,true,1,123300,-2000);ok(t.at(123350)==0);ok(t.at(126300)==1000);
  ok(Follow.apply(t,-1,126400,true,1,126400,0)==Follow.NO_POSITION&&!t.running);
  ok(Follow.apply(t,0,0,true,1,130000,0)==Follow.NO_CLOCK&&!t.running);
  ok(Follow.apply(t,0,150000,true,1,130000,0)==Follow.NO_CLOCK&&!t.running);
  ok(Follow.apply(t,2400000,140000,true,1,140100,0)==Follow.NO_POSITION&&!t.running);
  Follow.apply(t,1760000,140000,true,1,140000,0);ok(t.at(142000)==1761000);
  t=new Timeline(10000);t.toggle(10);t.setSpeed(2,110);ok(t.at(1110)==1600);
  t.toggle(1110);ok(!t.running&&t.at(3110)==1600);
  t.seek(-5,3200);ok(t.at(3500)==0);
  ok(Timeline.time(1746000).equals("29:06"));ok(Timeline.id(5,4).equals("S05E04"));
  int[] ticks={10,30,30,30,90};ok(Timeline.lower(ticks,30)==1);ok(Timeline.lower(ticks,31)==4);
  Corrections edits=new Corrections("");
  ok(edits.at(10000)==0);edits.set(9900,-5000);edits.set(10900,-6000);
  ok(edits.at(8000)==0);ok(edits.at(9800)==-6000);
  edits.set(120000,-30000);ok(edits.at(119999)==-6000);ok(edits.at(120000)==-30000);
  edits=new Corrections(edits.save());ok(edits.at(125000)==-30000);ok(edits.at(110000)==-6000);
  edits.set(80000,0);ok(edits.at(110000)==0);ok(edits.at(125000)==-30000);
  edits.reset();ok(edits.at(125000)==0);ok(edits.save().equals(""));
  for(int hz:new int[]{60,90,120}){
   for(boolean quantized:new boolean[]{false,true}) checkFrames(hz,quantized);
  }
  System.out.println("PASS: "+tests+" checks");
 }

 static void checkFrames(int hz, boolean quantized){
  MotionClock m=new MotionClock();
  long old=0,priorRaw=0,report=0,bias=0;
  int oldBack=0,back=0;
  double last=0,drift=0;
  for(int frame=0;frame<=hz*45;frame++){
   long now=Math.round(frame*1000.0/hz);
   if(now>=report){
    bias=quantized ? -(now%1000) : (report==0 ? 0 : (report/260%2==1?200:-200));
    report+=260;
   }
   long raw=60000+now+bias;
   double shown=m.step(now,raw,1f);
   if(frame!=0){
    if(raw<priorRaw) oldBack++;
    if(shown<=last) back++;
    double change=(shown-last)/(now-old);
    if(change<.9399 || change>1.0601) throw new AssertionError("motion rate "+change);
   }
   drift=Math.max(drift,Math.abs(shown-(60000+now)));
   last=shown;old=now;priorRaw=raw;
  }
  ok(back==0 && oldBack>0);
  ok(drift<(quantized?820:40));
  ok(m.step(old+16,300000,1f)==300000);
  ok(m.step(old+33,5000,1f)==5000);
  ok(m.step(old+50,5021,0f)==5021);
  ok(m.step(old+250,5021,0f)==5021);
  ok(m.step(old+265,5036,1f)==5036);
  m.reset();ok(m.step(old+270,4136,1f)==4136);
  System.out.printf("%d Hz, %s, old/new reverse steps %d/%d, max deviation from ideal %.1f ms%n", hz,quantized?"seconds":"jitter",oldBack,back,drift);
 }
}

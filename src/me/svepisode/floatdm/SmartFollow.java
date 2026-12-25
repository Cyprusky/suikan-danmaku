package me.svepisode.floatdm;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;

// The sampling clock keeps running while this separate worker loads a new episode.
final class SmartFollow {
 interface Host {void onReady(AutoMatch.Loaded loaded,QuarkClock.Sample current);void onPhase();}
 final Context c; final Host host; final String player; final boolean online;
 final Handler main=new Handler(Looper.getMainLooper());
 final ExecutorService engine=Executors.newSingleThreadExecutor();
 private Future<?> job;
 private AutoMatch.Target selection;
 private String seen="",loaded="";
 private int repeated,epoch;
 private boolean attempted,closed;
 private QuarkClock.Sample latest;
 String phase="等片名",detail="在所选播放器中播放视频";
 SmartFollow(Context context,Host h,String player,boolean online,AutoMatch.Target base){
  c=context.getApplicationContext();host=h;this.player=player;this.online=online;selection=base;
 }
 private void cancel(){epoch++;if(job!=null)job.cancel(true);job=null;}
 void close(){closed=true;cancel();engine.shutdownNow();}
 private void status(String shortName,String longName){
  if(!phase.equals(shortName)||!detail.equals(longName)){phase=shortName;detail=longName;host.onPhase();}
 }
 boolean accept(QuarkClock.Sample sample){
  if(closed)return false;
  latest=sample;
  String identity=sample.state==null||sample.title.isEmpty()?"":sample.pkg+"\n"+sample.title+"\n"+sample.album;
  if(!seen.equals(identity)){
   cancel();seen=identity;repeated=0;attempted=false;
  }
  if(identity.isEmpty()){
   if(sample.state==null)status("等播放器","请在所选 App 中播放视频");
   else status("等片名","播放器没提供片名，可改用选集跟随");
   return false;
  }
  if(loaded.equals(identity)){status("","");return true;}
  if(++repeated<2){status("识别中","正在确认片名和集数");return false;}
  if(!attempted){
   attempted=true;
   final int ticket=epoch;
   final AutoMatch.Target base=selection;
   status("匹配中","查找剧集，加载本集弹幕");
   job=engine.submit(()->{
    try{
     AutoMatch.Clue clue=new AutoMatch.Clue(sample.title,sample.album,sample.duration);
     AutoMatch.Loaded data=AutoMatch.resolve(c,player,clue,base,online);
     AutoMatch.check();
     if(data.downloaded)data.target.series.cache(c).put(data.target.id,data.comments,true);
     AutoMatch.check();
     main.post(()->{
      if(closed||ticket!=epoch)return;
      loaded=identity;selection=data.target;
      if(selection.series.uid.startsWith("b"))selection.series.save(c);
      selection.select(c);
      c.getSharedPreferences("pick",0).edit().putLong("episodeChanged",System.nanoTime()).apply();
      phase="";detail="";
      host.onReady(data,latest);
     });
    }catch(Exception ex){
     String reason=ex instanceof AutoMatch.Problem?ex.getMessage():"弹幕暂不可用，点此重试或手动搜索";
     main.post(()->{if(!closed&&ticket==epoch)status(ex instanceof AutoMatch.Problem?"需选剧":"可重试",reason);});
    }
   });
  }
  return false;
 }
 void retry(){
  cancel();attempted=false;repeated=0;loaded="";
  status("识别中","正在重新匹配");
 }
}

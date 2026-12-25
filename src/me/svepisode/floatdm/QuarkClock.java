package me.svepisode.floatdm;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

final class QuarkClock {
 static final class Sample {
  final PlaybackState state;
  final String title,pkg,album;
  final long duration;
  Sample(PlaybackState state,String title,String pkg,String album,long duration){
   this.state=state;this.title=title;this.pkg=pkg;this.album=album;this.duration=duration;
  }
 }
 private static final Sample EMPTY=new Sample(null,"","","",0);
 private final ComponentName listener;
 private final MediaSessionManager sessions;
 private final String player;
 private final boolean recognize;

 QuarkClock(Context c){this(c,"quark",false);}
 QuarkClock(Context c,String player,boolean recognize){
  this.player=player;this.recognize=recognize;
  listener=SessionAccess.name(c);
  sessions=c.getSystemService(MediaSessionManager.class);
 }

 private static List<MediaController> controllers(MediaSessionManager manager,ComponentName listener){
  if(manager!=null){
   try{
    List<MediaController> result=manager.getActiveSessions(listener);
    if(result!=null)return result;
   }catch(RuntimeException ignored){ /* Access can be revoked while following. */ }
  }
  return Collections.emptyList();
 }

 // The picker only needs active package names, in the system's priority order.
 static List<String> active(Context c){
  LinkedHashSet<String> names=new LinkedHashSet<>();
  for(MediaController controller:controllers(c.getSystemService(MediaSessionManager.class),SessionAccess.name(c))){
   try{
    String name=controller.getPackageName();
    if(name!=null&&!name.isEmpty())names.add(name);
   }catch(RuntimeException ignored){ /* A session may have disappeared. */ }
  }
  return new ArrayList<>(names);
 }

 PlaybackState read(){return select(false).state;}
 Sample snapshot(){return select(recognize);}

 private Sample select(boolean withMetadata){
  PlaybackState state=null;
  MediaController selected=null;
  String pkg="";
  for(MediaController controller:controllers(sessions,listener)){
   try{
    String name=controller.getPackageName();
    if(name==null||name.isEmpty())continue;
    if("quark".equals(player)?!Follow.accepts(name):!name.equals(player))continue;
    PlaybackState candidate=controller.getPlaybackState();
    if(candidate==null)continue;
    int code=candidate.getState();
    if(code!=PlaybackState.STATE_PLAYING&&code!=PlaybackState.STATE_PAUSED&&
       code!=PlaybackState.STATE_BUFFERING&&code!=PlaybackState.STATE_CONNECTING)continue;
    if(state==null||code==PlaybackState.STATE_PLAYING||
       candidate.getLastPositionUpdateTime()>state.getLastPositionUpdateTime()){
     state=candidate;selected=controller;pkg=name;
    }
    if(code==PlaybackState.STATE_PLAYING)break;
   }catch(RuntimeException ignored){ /* Ignore a stale session and check the next one. */ }
  }
  if(selected==null)return EMPTY;
  // Only the chosen session can supply metadata. A missing or broken metadata
  // provider should never stop a usable playback clock.
  if(withMetadata){
   try{
    MediaMetadata data=selected.getMetadata();
    if(data!=null){
     String title=text(data,MediaMetadata.METADATA_KEY_TITLE);
     if(title.isEmpty())title=text(data,MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
     String album=text(data,MediaMetadata.METADATA_KEY_ALBUM);
     long duration=Math.max(0L,data.getLong(MediaMetadata.METADATA_KEY_DURATION));
     return new Sample(state,title,pkg,album,duration);
    }
   }catch(RuntimeException ignored){ /* Keep the selected state below. */ }
  }
  return new Sample(state,"",pkg,"",0);
 }

 private static String text(MediaMetadata m,String key){
  CharSequence value=m.getText(key);
  return value==null?"":value.toString().trim();
 }

 static int apply(PlaybackState selected,Timeline tl){
  long now=FloatService.now();
  if(selected==null){Follow.freeze(tl,now);return Follow.WAIT;}
  return Follow.apply(tl,selected.getPosition(),selected.getLastPositionUpdateTime(),selected.getState()==PlaybackState.STATE_PLAYING,selected.getPlaybackSpeed(),now,0);
 }
}

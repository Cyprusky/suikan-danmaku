package me.svepisode.floatdm;
import java.util.Map;
import java.util.TreeMap;

// Each point stores an absolute offset in milliseconds. Look up by video time,
// never by comment time, so a seek across an edit restores the previous value.
final class Corrections {
 private final TreeMap<Long,Long> points=new TreeMap<>();
 private long lastEdit=-1;
 Corrections(String saved){
  for(String pair:saved.split(",")){
   int i=pair.indexOf('=');
   if(i<=0)continue;
   try{
    long at=Long.parseLong(pair.substring(0,i)),value=Long.parseLong(pair.substring(i+1));
    if(at>=0 && value>=-1200000L && value<=1200000L)points.put(at,value);
   }catch(NumberFormatException ignored){}
  }
 }
 long at(long time){
  Map.Entry<Long,Long> p=points.floorEntry(time);
  return p==null?0:p.getValue();
 }
 void set(long time,long value){
  // Group repeated nudges while the scene continues playing.
  long anchor=Math.max(0,time)/1000*1000;
  Long current=points.floorKey(anchor);
  if(current!=null && current==lastEdit && anchor-lastEdit<=8000)anchor=lastEdit;
  lastEdit=anchor;
  points.put(anchor,Math.max(-1200000,Math.min(1200000,value)));
 }
 void reset(){points.clear();lastEdit=-1;}
 String save(){
  StringBuilder out=new StringBuilder();
  for(Map.Entry<Long,Long> p:points.entrySet()){
   if(out.length()!=0)out.append(',');
   out.append(p.getKey()).append('=').append(p.getValue());
  }
  return out.toString();
 }
}

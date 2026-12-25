package me.svepisode.floatdm;
import android.content.*;
import org.json.*;
import java.io.*;
import java.util.*;

final class Series {
 static final String SV="sv";
 final String uid,title;
 final JSONArray data;
 final int[] counts;
 private Series(String uid,String title,JSONArray a)throws JSONException{
  if(!uid.matches("(sv|[a-z0-9]{1,48})")||a.length()<1||a.length()>99)throw new JSONException("invalid series");
  this.uid=uid;this.title=title;this.data=a;
  counts=new int[a.length()];
  for(int i=0;i<counts.length;i++){
   counts[i]=a.getJSONArray(i).length();
   if(counts[i]<1||counts[i]>9999)throw new JSONException("invalid episode count");
  }
 }
 int displaySeason(int s){
  if(counts.length!=1 || !uid.startsWith("b"))return s;
  int season=EpisodeName.seasonOf(title);
  return season>0?season:s;
 }
 String displayId(int s,int e){return Timeline.id(displaySeason(s),e);}
 long cid(int s,int e){return data.optJSONArray(s-1).optJSONArray(e-1).optLong(0);}
 long duration(int s,int e){return data.optJSONArray(s-1).optJSONArray(e-1).optLong(1);}
 String label(int s,int e){return data.optJSONArray(s-1).optJSONArray(e-1).optString(2,"");}
 int total(){int n=0;for(int v:counts)n+=v;return n;}
 String offsetKey(String ep){return (SV.equals(uid)?"":uid+"-")+ep;}
 DmCache cache(Context c){return new DmCache(new File(c.getFilesDir(),"comments/"+uid),counts);}
 static Series manual(String name,int[] counts)throws Exception {
  JSONArray a=new JSONArray();int total=0;
  for(int count:counts){
   if(count<=0 || count>9999 || (total+=count)>9999)throw new Exception("请填写有效集数，总数不超过 9999 集");
   JSONArray season=new JSONArray();
   for(int i=0;i<count;i++)season.put(new JSONArray().put(0).put(0).put(""));
   a.put(season);
  }
  return new Series("l"+UUID.randomUUID().toString().replace("-",""),name,a);
 }
 static Series from(BiliCatalog b)throws Exception{
  JSONArray season=new JSONArray();
  for(BiliCatalog.Episode x:b.episodes)season.put(new JSONArray().put(x.cid).put(x.duration).put(x.label));
  return new Series("b"+b.episodes.get(0).cid,b.title,new JSONArray().put(season));
 }
 private static SharedPreferences library(Context c){return c.getSharedPreferences("library",0);}
 void save(Context c){
  if(!SV.equals(uid))library(c).edit().putString("title."+uid,title).putString("shows."+uid,data.toString()).apply();
 }
 static ArrayList<String> ids(Context c){
  List<String> keys=new ArrayList<>(library(c).getAll().keySet());Collections.sort(keys);
  ArrayList<String> result=new ArrayList<>();result.add(SV);
  for(String k:keys)if(k.startsWith("title."))result.add(k.substring(6));
  return result;
 }
 static String title(Context c,String uid){return SV.equals(uid)?"硅谷":library(c).getString("title."+uid,"未命名");}
 static Series load(Context c,String uid){
  try{
   String s;
   if(SV.equals(uid)){
    try(InputStream in=c.getAssets().open("catalog.json");ByteArrayOutputStream b=new ByteArrayOutputStream()){
     byte[] buf=new byte[4096];int n;
     while((n=in.read(buf))>0)b.write(buf,0,n);
     s=b.toString("UTF-8");
    }
   }else s=library(c).getString("shows."+uid,"[]");
   return new Series(uid,title(c,uid),new JSONArray(s));
  }catch(Exception ex){
   if(!SV.equals(uid))return load(c,SV);
   throw new IllegalStateException("分集索引不可用",ex);
  }
 }
 void forget(Context c){
  if(SV.equals(uid))return;
  library(c).edit().remove("title."+uid).remove("shows."+uid).apply();
  SharedPreferences mappings=c.getSharedPreferences("bindings",0);
  SharedPreferences.Editor forget=mappings.edit();
  for(Map.Entry<String,?> pair:mappings.getAll().entrySet())if(String.valueOf(pair.getValue()).startsWith(uid+":"))forget.remove(pair.getKey());
  forget.apply();
  SharedPreferences cuts=c.getSharedPreferences("cuts",0);
  SharedPreferences.Editor change=cuts.edit();
  for(String k:cuts.getAll().keySet())if(k.startsWith(uid+"-"))change.remove(k);
  change.apply();
  c.getSharedPreferences("pick",0).edit().remove(uid+"s").remove(uid+"e").apply();
  File d=new File(c.getFilesDir(),"comments/"+uid);File[] items=d.listFiles();
  if(items!=null)for(File f:items)if(f.isFile())f.delete();d.delete();
 }
}

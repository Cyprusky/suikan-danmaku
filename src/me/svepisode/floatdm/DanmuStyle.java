package me.svepisode.floatdm;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
final class DanmuStyle {
 int size=17,speed=100,area=40,opacity=90,density=100;
 boolean scroll=true,top=true,bottom=true,color=true,merge=true,outline=true,bold=false,protect=true;
 String raw="";
 private final ArrayList<String> words=new ArrayList<>();
 void keywords(String value){
  words.clear();raw=value.trim();
  for(String w:raw.toLowerCase(Locale.ROOT).split("[,，、;；\\r\\n]+")){
   w=w.trim();if(w.length()>0 && !words.contains(w))words.add(w);
  }
 }
 boolean blocks(String message){
  if(words.isEmpty())return false;
  String key=message.toLowerCase(Locale.ROOT);
  for(String w:words)if(key.contains(w))return true;
  return false;
 }
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("style2",0);}
 static DanmuStyle load(Context c){
  SharedPreferences p=prefs(c);DanmuStyle s=new DanmuStyle();
  s.size=p.getInt("size",s.size);s.speed=p.getInt("speed",s.speed);
  s.area=p.getInt("area",s.area);s.opacity=p.getInt("opacity",s.opacity);s.density=p.getInt("density",s.density);
  s.scroll=p.getBoolean("scroll",true);s.top=p.getBoolean("top",true);s.bottom=p.getBoolean("bottom",true);
  s.color=p.getBoolean("color",true);s.merge=p.getBoolean("merge",true);s.outline=p.getBoolean("outline",true);
  s.bold=p.getBoolean("bold",false);s.protect=p.getBoolean("protect",true);s.keywords(p.getString("keywords",""));return s;
 }
 void save(Context c){
  prefs(c).edit().putInt("size",size).putInt("speed",speed).putInt("area",area).putInt("opacity",opacity)
   .putInt("density",density).putBoolean("scroll",scroll).putBoolean("top",top)
   .putBoolean("bottom",bottom).putBoolean("color",color).putBoolean("merge",merge)
   .putBoolean("outline",outline).putBoolean("bold",bold).putBoolean("protect",protect)
   .putString("keywords",raw).putLong("updated",System.nanoTime()).apply();
 }
}

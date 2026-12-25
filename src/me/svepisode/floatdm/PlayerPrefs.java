package me.svepisode.floatdm;
import android.content.*;
final class PlayerPrefs {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("player",0);}
 static String player(Context c){return prefs(c).getString("source","quark");}
 static String label(Context c,String player){
  switch(player){
   case "quark":return "夸克 / 夸克网盘";
   case "com.quark.browser":return "夸克";
   case "com.quark.clouddrive":return "夸克网盘";
   case "org.videolan.vlc":return "VLC";
   case "com.mxtech.videoplayer.ad":case "com.mxtech.videoplayer.pro":return "MX Player";
   case "is.xyz.mpv":return "mpv";
   case "tv.danmaku.bili":return "哔哩哔哩";
   case "com.baidu.netdisk":return "百度网盘";
   case "com.alicloud.databox":return "阿里云盘";
   case "com.ylmf.androidclient":return "115";
  }
  try{return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(player,0)).toString();}
  catch(Exception ex){return player;}
 }
}

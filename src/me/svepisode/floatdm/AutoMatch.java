package me.svepisode.floatdm;
import android.content.*;
import java.io.*;
import java.util.*;

final class AutoMatch {
 static final class Target {
  final Series series; final int s,e; final String id;
  Target(Series show,int season,int episode){
   series=show;s=season;e=episode;id=Timeline.id(season,episode);
  }
  void select(Context c){
   String key=series.uid.equals(Series.SV)?"":series.uid;
   c.getSharedPreferences("pick",0).edit().putString("current",series.uid).putInt(key+"s",s).putInt(key+"e",e).apply();
  }
 }
 static final class Loaded {
  final Target target;
  final List<DanmuParser.Entry> comments;
  final boolean downloaded;
  Loaded(Target t,List<DanmuParser.Entry> list,boolean online){target=t;comments=list;downloaded=online;}
 }
 static final class Problem extends IOException {Problem(String msg){super(msg);}}
 static final class Clue {
  final String title,normalized;
  final int season,episode;
  final long duration;
  Clue(String mediaTitle,String album,long duration){
   EpisodeName n=EpisodeName.parse(mediaTitle);
   EpisodeName parent=EpisodeName.parse(album);
   title=n.title.isEmpty()&&n.episode>0?parent.title:n.title;
   normalized=canonical(title);
   season=n.season==0&&n.title.isEmpty()?parent.season:n.season;
   episode=n.episode;this.duration=duration;
  }
 }
 static String canonical(String name){
  String k=EpisodeName.key(name);
  if(k.equals("siliconvalley")||k.equals("硅谷siliconvalley")||k.equals("siliconvalley硅谷"))return "硅谷";
  return k;
 }
 static String aliasKey(String player,Clue clue){return player+"|"+clue.normalized+"|"+clue.season;}
 static void remember(Context c,String player,Clue clue,Target match){
  if(clue.normalized.isEmpty()||clue.episode<1)return;
  c.getSharedPreferences("bindings",0).edit().putString(aliasKey(player,clue),match.series.uid+":"+match.s+":"+(match.e-clue.episode)).apply();
 }
 static int episodeIndex(Series show,int wanted){
  if(wanted<=0)return show.total()==1?1:0;
  // A PGC catalog may contain a special before the numbered episodes.
  if(show.counts.length==1 && show.uid.startsWith("b")){
   String label="第"+wanted+"集";
   for(int i=1;i<=show.counts[0];i++){
    String candidate=show.label(1,i);
    if(candidate.equals(label)||candidate.startsWith(label+" · "))return i;
   }
  }
  return wanted;
 }
 static Target valid(Series show,int s,int e){
  return s>0&&s<=show.counts.length&&e>0&&e<=show.counts[s-1]?new Target(show,s,e):null;
 }
 static Target local(Context c,String player,Clue clue,Target selected)throws Problem{
  if(clue.normalized.isEmpty()){
   // A bare 02.mkv is only meaningful within the selected library entry.
   if(clue.episode<=0)return null;
   int selectedSeason=selected.series.displaySeason(selected.s);
   if(clue.season>0&&selected.series.counts.length==1&&clue.season!=selectedSeason)return null;
   int s=clue.season>0&&selected.series.counts.length>1?clue.season:selected.s;
   return valid(selected.series,s,episodeIndex(selected.series,clue.episode));
  }
  String key=aliasKey(player,clue);
  String binding=c.getSharedPreferences("bindings",0).getString(key,"");
  ArrayList<String> ids=Series.ids(c);
  if(!binding.isEmpty()){
   String[] v=binding.split(":");
   if(v.length==3 && ids.contains(v[0]) && clue.episode>0){
    Target t=valid(Series.load(c,v[0]),Integer.parseInt(v[1]),clue.episode+Integer.parseInt(v[2]));
    if(t!=null)return t;
    throw new Problem("关联的集数超出范围，请重新选集");
   }
  }
  ArrayList<Target> found=new ArrayList<>();
  for(String uid:ids){
   String name=Series.title(c,uid);
   if(!canonical(name).equals(clue.normalized))continue;
   Series series=Series.load(c,uid);
   int s=1;
   if(series.counts.length>1){
    if(clue.season>0)s=clue.season;
    else if(selected.series.uid.equals(uid))s=selected.s;
    else continue;
   }else{
    int actual=EpisodeName.seasonOf(name);
    if(clue.season>0 && Math.max(1,actual)!=clue.season)continue;
   }
   int e=episodeIndex(series,clue.episode);
   Target item=valid(series,s,e);
   if(item!=null)found.add(item);
  }
  if(found.size()==1)return found.get(0);
  if(found.size()>1){
   for(Target f:found)if(f.series.uid.equals(selected.series.uid))return f;
   throw new Problem("存在多部同名剧，请选择弹幕来源");
  }
  return null;
 }
 static boolean canQuery(Clue clue){
  return clue.episode>0&&clue.title.length()>=2&&clue.title.length()<=64&&
    !clue.title.matches(".*[/:@?#=\\\\].*")&&!clue.normalized.isEmpty()&&
    !clue.normalized.matches("(?i)(movie|video|download|文件|未命名|未知|默认|视频|[0-9]+)");
 }
 static BiliSearch.Hit best(List<BiliSearch.Hit> hits,Clue clue)throws Problem{
  BiliSearch.Hit match=null;
  for(BiliSearch.Hit h:hits){
   if(!h.series||!canonical(h.title).equals(clue.normalized))continue;
   int s=EpisodeName.seasonOf(h.title);
   if(Math.max(1,clue.season)!=Math.max(1,s))continue;
   if(match!=null&&!match.ref.equals(h.ref))throw new Problem("有多个同名结果，请手动选择");
   match=h;
  }
  if(match==null)throw new Problem("未找到同名正片，请手动搜索");
  return match;
 }
 static Target remote(Clue clue)throws Exception{
  BiliSearch.Hit h=best(BiliSearch.search(clue.title),clue);
  check();
  Series show=Series.from(BiliCatalog.load(h.ref));
  if(!canonical(show.title).equals(clue.normalized) ||
     Math.max(1,EpisodeName.seasonOf(show.title))!=Math.max(1,clue.season))
     throw new Problem("目录与片名不一致，请手动确认");
  Target t=valid(show,1,episodeIndex(show,clue.episode));
  if(t==null)throw new Problem("该季没有这一集，请手动确认");
  long length=show.duration(t.s,t.e);
  if(clue.duration>0 && length>0 && Math.abs(length-clue.duration)>Math.max(240000L,length*.42))
   throw new Problem("两版时长相差较大，请手动确认");
  return t;
 }
 static void check()throws InterruptedIOException{
  if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
 }
 static Loaded resolve(Context c,String player,Clue clue,Target selected,boolean allow)throws Exception{
  Target t=local(c,player,clue,selected);
  if(t==null){
   if(!canQuery(clue))throw new Problem("缺少明确的剧名或集号，请手动选集");
   if(!allow)throw new Problem("本地未匹配，点此搜索或关联");
   check();t=remote(clue);
  }
  check();
  DmCache cache=t.series.cache(c);
  List<DanmuParser.Entry> entries=cache.read(t.id);
  boolean fresh=entries.isEmpty();
  if(fresh){
   long cid=t.series.cid(t.s,t.e);
   if(cid<=0)throw new Problem("这集还没有导入弹幕");
   check();entries=Online.get(cid);
  }
  check();return new Loaded(t,entries,fresh);
 }
}

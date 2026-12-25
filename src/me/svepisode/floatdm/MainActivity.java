package me.svepisode.floatdm;
import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static me.svepisode.floatdm.Ui.*;

public class MainActivity extends Activity {
 private int s,e;
 private TextView playerButton,trackingStatus,smartButton;
 private long lastChange;
 private String currentPlayer(){return PlayerPrefs.player(this);}
 private String playerName(){return PlayerPrefs.label(this,currentPlayer());}
 private String autoKey(){return "canSearch."+currentPlayer();}
 private boolean autoSearch(){return PlayerPrefs.prefs(this).getBoolean(autoKey(),false);}
 private boolean activeSmart(){return FloatService.visible&&FloatService.smartActive;}
 private void updateSelected(){
  long stamp=prefs.getLong("episodeChanged",0);
  if(lastChange!=stamp){
   lastChange=stamp;
   choose(prefs.getString("current",Series.SV),0);
   refresh();
  }
 }
 private final SharedPreferences.OnSharedPreferenceChangeListener tracker=(p,k)->{
  if("episodeChanged".equals(k))updateSelected();
 };

 private TextView action,summary,stop,mode,access,help,title,fetch,info,clear,subtitle,styleTitle;
 private boolean sync,busy,resumed;
 private LinearLayout seasons,episodes;
 private SharedPreferences prefs;
 private Series series;
 private DmCache cache;
 private String importedUid,importedEpisode;
 private final ExecutorService jobs=Executors.newSingleThreadExecutor();
 private static final int OPEN=42;
 private static final int GREY=0xffe3ebe2;
 private static final int WHITE=0xffffffff;
 private ScrollView scroll;
 private String ep(){return Timeline.id(s,e);}
 private String skey(){return Series.SV.equals(series.uid)?"":series.uid;}
 private void choose(String uid,int at){
  series=Series.load(this,uid);cache=series.cache(this);
  s=at>0?1:prefs.getInt(skey()+"s",1);
  if(s<1||s>series.counts.length)s=1;
  e=at>0?at:prefs.getInt(skey()+"e",1);
  if(e<1||e>series.counts[s-1])e=1;
 }
 private TextView chip(String name,boolean on,View.OnClickListener listener){
  TextView t=button(this,name,on?DARK:GREY,on?MINT:DARK,listener);
  t.setMinHeight(dp(this,41));t.setPadding(dp(this,4),dp(this,5),dp(this,4),dp(this,5));t.setTextSize(15);t.setSelected(on);return t;
 }
 private LinearLayout line(LinearLayout box,int gap){LinearLayout r=box(this,false,0);r.setGravity(Gravity.CENTER_VERTICAL);put(box,r,gap);return r;}
 private void shortKey(LinearLayout r,TextView k,int width){
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(this,width),-2);lp.leftMargin=dp(this,7);r.addView(k,lp);
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  prefs=getSharedPreferences("pick",0);sync=prefs.getBoolean("follow",false);
  choose(prefs.getString("current",Series.SV),0);
  lastChange=prefs.getLong("episodeChanged",0);
  if(state!=null){importedUid=state.getString("fileShow");importedEpisode=state.getString("fileId");}
  scroll=new ScrollView(this);scroll.setFillViewport(true);
  scroll.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
  LinearLayout box=box(this,true,19);scroll.addView(box,new ScrollView.LayoutParams(-1,-2));
  LinearLayout header=line(box,0);
  TextView cap=text(this,"随看弹幕",27,DARK,true);part(header,cap,0);
  shortKey(header,chip("＋ 添加剧集",true,v->add()),103);
  LinearLayout smartCard=box(this,true,14);smartCard.setBackground(bg(this,DARK,19));put(box,smartCard,14);
  LinearLayout smartHeader=line(smartCard,0);
  TextView heading=text(this,"智能跟播",18,WHITE,true);part(smartHeader,heading,0);
  playerButton=chip("",false,v->players());playerButton.setSingleLine(true);playerButton.setEllipsize(TextUtils.TruncateAt.END);
  playerButton.setTextSize(13);playerButton.setBackground(bg(this,0xff305248,11));playerButton.setTextColor(MINT);
  shortKey(smartHeader,playerButton,163);
  trackingStatus=text(this,"",13,0xffdce7e0,false);put(smartCard,trackingStatus,6);
  smartButton=button(this,"识别并跟播",MINT,DARK,v->beginSmart());put(smartCard,smartButton,10);
  LinearLayout choices=line(smartCard,8);
  TextView search=chip("搜索剧名",false,v->search(""));TextView more=chip("匹配设置",false,v->matchSettings());
  for(TextView key:new TextView[]{search,more}){key.setBackground(bg(this,0xff305248,11));key.setTextColor(WHITE);}
  part(choices,search,0);part(choices,more,7);
  stop=chip("关闭悬浮窗",false,v->{stopService(new Intent(this,FloatService.class));v.setVisibility(View.GONE);smartButton.setText("识别并跟播");});
  put(smartCard,stop,8);
  LinearLayout card=box(this,true,14);card.setBackground(bg(this,WHITE,19));put(box,card,15);
  LinearLayout top=line(card,0);
  title=text(this,"",21,DARK,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
  title.setOnClickListener(v->library());part(top,title,0);
  shortKey(top,chip("切换剧集",false,v->library()),82);
  subtitle=text(this,"",13,MUTED,false);put(card,subtitle,3);
  seasons=box(this,true,0);put(card,seasons,2);
  episodes=box(this,true,0);put(card,episodes,0);
  summary=text(this,"",14,GREEN,true);summary.setMaxLines(2);summary.setEllipsize(TextUtils.TruncateAt.END);put(card,summary,11);
  info=text(this,"",13,MUTED,false);put(card,info,5);
  LinearLayout methods=line(card,11);
  fetch=chip("",false,v->online(false));part(methods,fetch,0);
  part(methods,chip("导入 XML / ZIP",false,v->pickFile()),6);
  clear=text(this,"移除本集缓存",13,MUTED,false);clear.setGravity(Gravity.CENTER);clear.setMinHeight(dp(this,34));
  clear.setOnClickListener(v->deleteCache());put(card,clear,2);
  LinearLayout control=box(this,true,14);control.setBackground(bg(this,DARK,19));put(box,control,12);
  mode=chip("",false,v->{sync=!sync;prefs.edit().putBoolean("follow",sync).apply();refresh();});
  mode.setBackground(bg(this,0xff305248,11));mode.setTextColor(WHITE);put(control,mode,0);
  help=text(this,"",13,0xffdce7e0,false);put(control,help,8);
  access=chip("通知使用权设置",false,v->ask());put(control,access,8);
  action=button(this,"",MINT,DARK,v->start());put(control,action,9);

  LinearLayout settings=line(box,12);
  part(settings,chip("弹幕设置",false,v->StylePanel.show(this)),0);
  part(settings,chip("使用说明",false,v->guide()),7);
  styleTitle=text(this,"",13,MUTED,false);put(box,styleTitle,9);
  put(box,text(this,"v3.0   ·   按需加载弹幕   ·   无需登录",12,GREEN,true),12);
  setContentView(scroll);refresh();
  if(state==null)handleShare(getIntent());
 }
 @Override protected void onSaveInstanceState(Bundle state){
  state.putString("fileShow",importedUid);state.putString("fileId",importedEpisode);super.onSaveInstanceState(state);
 }
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handleShare(i);}
 private void handleShare(Intent i){
  if(i==null||!Intent.ACTION_SEND.equals(i.getAction()))return;
  CharSequence x=i.getCharSequenceExtra(Intent.EXTRA_TEXT);
  if(x!=null&&x.length()<8192)scroll.post(()->{if(!isFinishing()&&!isDestroyed())link(x.toString());});
  setIntent(new Intent(this,MainActivity.class));
 }
 void refresh(){
  title.setText(series.title);
  playerButton.setText("播放器 · "+playerName()+" ▾");
  boolean configured=PlayerPrefs.prefs(this).contains(autoKey());
  smartButton.setText(activeSmart()?"重新识别并跟播":"识别并跟播");
  trackingStatus.setText(!configured?"自动识别剧名和集数。播放器切集时，弹幕跟着换。":(autoSearch()?"剧库优先 · 未匹配时联网搜剧 · 自动换集":"仅识别剧库中的剧 · 按集加载弹幕 · 自动换集"));
  subtitle.setText((series.cid(s,e)>0?"B 站":"本地导入")+"   ·   "+series.counts.length+" 季   "+series.total()+" 集");
  seasons.removeAllViews();episodes.removeAllViews();
  if(series.counts.length>1){
   LinearLayout row=null;
   for(int k=1;k<=series.counts.length;k++){final int n=k;
    if((k-1)%6==0)row=line(seasons,7);
    TextView t=chip("S"+k,k==s,v->{s=n;e=1;refresh();});
    t.setContentDescription("第"+k+"季");part(row,t,(k-1)%6==0?0:5);
   }
  }
  int count=series.counts[s-1],from=((e-1)/10)*10;
  if(count>10){
   LinearLayout page=line(episodes,8);
   TextView prev=chip("‹",false,v->{e=Math.max(1,from-9);refresh();});
   prev.setEnabled(from>0);prev.setAlpha(from>0?1f:.4f);prev.setContentDescription("上一页");shortKey(page,prev,42);
   TextView range=chip((from+1)+" – "+Math.min(from+10,count)+"  /  "+count+" 集 ▾",false,v->episodeList());
   part(page,range,5);
   TextView next=chip("›",false,v->{e=Math.min(from+11,count);refresh();});
   next.setEnabled(from+10<count);next.setAlpha(next.isEnabled()?1f:.4f);next.setContentDescription("下一页");shortKey(page,next,42);
  }
  for(int row=0;row<2&&from+5*row<count;row++){
   LinearLayout r=line(episodes,7);
   for(int k=1;k<=5;k++){
    final int n=from+row*5+k;boolean active=n==e;
    TextView t=chip(String.valueOf(n),active,v->{e=n;refresh();});
    t.setContentDescription("第"+n+"集");if(n>count)t.setVisibility(View.INVISIBLE);
    part(r,t,k==1?0:6);
   }
  }
  String name=series.label(s,e);
  summary.setText(series.displayId(s,e)+"   ·   "+(name.isEmpty()?"第 "+e+" 集":name));
  DmCache.Info entry=cache.info(ep());boolean linked=series.cid(s,e)>0;
  if(entry==null)info.setText(linked?"未缓存，首次开启会从 B 站获取本集弹幕。":"从手机选择本集 XML 或多集 ZIP。");
  else info.setText((entry.online?"B 站缓存":"本地导入")+"   ·   "+entry.count+" 条   ·   "+new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.CHINA).format(new Date(entry.updated)));
  fetch.setText(entry==null?"获取弹幕":"从 B 站刷新");fetch.setVisibility(linked?View.VISIBLE:View.GONE);
  clear.setVisibility(entry==null?View.GONE:View.VISIBLE);
  boolean ok=SessionAccess.enabled(this);
  mode.setText(sync?"已选自动跟随   ·   点此切为手动":"已选手动计时   ·   点此切为自动");
  help.setText(sync?(ok?"仅跟随所选播放器的时间，固定使用上面这一集。":"需要通知使用权来查询播放器进度。不会读取通知正文。"):"播放时点浮标开始计时。切换自动可跟随暂停与拖动。");
  access.setVisibility(sync&&!ok?View.VISIBLE:View.GONE);
  access.setText("前往授权通知使用权");
  action.setText(!Settings.canDrawOverlays(this)?"允许显示在其他应用上层":(sync&&!ok?"配置自动跟随":(sync?"开启自动跟随":"打开悬浮弹幕")));
  stop.setVisibility(FloatService.visible?View.VISIBLE:View.GONE);
  styleInfo();
  prefs.edit().putString("current",series.uid).putInt(skey()+"s",s).putInt(skey()+"e",e).apply();
 }
 private void styleInfo(){
  DanmuStyle d=DanmuStyle.load(this);
  styleTitle.setText("字号 "+d.size+" dp    区域 "+d.area+"%    密度 "+d.density+"%    不透明度 "+d.opacity+"%");
 }
 private final SharedPreferences.OnSharedPreferenceChangeListener changed=(p,k)->{if("updated".equals(k))styleInfo();};
 @Override protected void onResume(){super.onResume();resumed=true;updateSelected();prefs.registerOnSharedPreferenceChangeListener(tracker);DanmuStyle.prefs(this).registerOnSharedPreferenceChangeListener(changed);refresh();}
 @Override protected void onPause(){resumed=false;prefs.unregisterOnSharedPreferenceChangeListener(tracker);DanmuStyle.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);super.onPause();}
 @Override protected void onDestroy(){jobs.shutdown();super.onDestroy();}
 private void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
 private void guide(){
  new AlertDialog.Builder(this).setTitle("随看弹幕  3.0").setMessage(
   "智能跟播\n先选择播放器，再点「识别并跟播」。联网搜剧只发送识别出的候选剧名。遇到同名或外文名，可搜索剧名、选对一集，再点「匹配设置」关联。文件名只有集号时使用当前选择的剧集。\n\n"+
   "添加剧集\n从 B 站复制分享链接，或直接分享给随看弹幕。每个番剧链接对应一季，多 P 视频可选分 P。也可以手动建剧集，导入单集 XML 或按 S01E01、01、第1集 命名的 ZIP。\n\n"+
   "播放与设置\n选择和播放器相同的集数，再开启悬浮窗。自动模式建议先用 1 倍速。一直显示「等播放器」「等片名」或「缺进度」时，可切换手动计时。点浮标可隐藏、调整显示或校时。若弹幕太早点负数，太晚点正数。归零会清除本集校正。\n\n"+
   "数据与权限\n本机只读取选中播放器的状态。智能跟播还会读取片名、专辑和时长。手动搜索和开启联网搜剧后会向 B 站发送搜索词。分集目录和弹幕通过 B 站的公开接口获取。无需登录，不处理通知正文。点「关」或锁屏可退出。")
   .setPositiveButton("知道了",null).setNeutralButton("通知使用权", (d,w)->ask()).show();
 }
 private void ask(){
  new AlertDialog.Builder(this).setTitle("通知使用权").setMessage("Android 查询媒体会话需要这项授权。其权限范围较广，随看弹幕可列出活跃播放器，查询所选播放器的进度。智能跟播还会读取标题、专辑和时长。不采集通知正文。可随时在设置中关闭或改用手动模式。")
   .setPositiveButton("系统设置",(d,w)->{try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(Exception ex){toast("此系统没有提供该入口");}}).setNegativeButton("取消",null).show();
 }
 private void episodeList(){
  String[] labels=new String[series.counts[s-1]];
  for(int i=0;i<labels.length;i++)labels[i]="第 "+(i+1)+" 集  "+series.label(s,i+1);
  new AlertDialog.Builder(this).setTitle(series.title).setSingleChoiceItems(labels,e-1,(d,w)->{d.dismiss();e=w+1;refresh();}).show();
 }
 private void library(){
  ArrayList<String> keys=Series.ids(this);String[] names=new String[keys.size()];
  for(int i=0;i<keys.size();i++)names[i]=Series.title(this,keys.get(i));
  AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("我的剧集").setSingleChoiceItems(names,keys.indexOf(series.uid),(d,w)->{
   d.dismiss();choose(keys.get(w),0);refresh();
  }).setPositiveButton("添加剧集",(d,w)->add()).setNegativeButton("取消",null);
  if(!series.uid.equals(Series.SV))b.setNeutralButton("移除当前剧集",(d,w)->forget());b.show();
 }
 private void forget(){
  if(busy){toast("请等待当前任务完成");return;}
  new AlertDialog.Builder(this).setTitle("移除《"+series.title+"》？").setMessage("同时清除这部剧的本地弹幕和校正记录。网盘文件不受影响。")
   .setPositiveButton("移除",(d,w)->{series.forget(this);choose(Series.SV,0);refresh();}).setNegativeButton("取消",null).show();
 }
 private void add(){
  new AlertDialog.Builder(this).setTitle("添加剧集").setItems(new String[]{"搜索剧名","粘贴 B 站链接或编号","手动创建，导入本地弹幕"},(d,w)->{
   if(w==0)search("");else if(w==1)link("");else local();
  }).show();
 }
 private EditText field(LinearLayout b,String hint){
  EditText t=new EditText(this);t.setHint(hint);t.setTextColor(DARK);t.setHintTextColor(MUTED);t.setTextSize(15);t.setMaxLines(4);put(b,t,6);return t;
 }
 private void link(String initial){
  LinearLayout box=box(this,true,18);
  put(box,text(this,"支持番剧 ep、ss、视频 BV 和 b23.tv 分享链接。添加后可按集获取公开弹幕。",14,MUTED,false),0);
  EditText input=field(box,"粘贴 B 站分享内容或编号");input.setText(initial);
  new AlertDialog.Builder(this).setTitle("从 B 站添加").setView(box).setPositiveButton("读取剧集",(d,w)->{
   String url=input.getText().toString().trim();
   if(url.isEmpty()){toast("请先粘贴链接或输入编号");return;}
   readLink(url);
  }).setNegativeButton("取消",null).show();
 }
 private void readLink(String url){
  run("正在读取剧集",()->BiliCatalog.load(url),b->{
   Series added=Series.from(b);
   Series sv=Series.load(this,Series.SV);
   for(int k=1;k<=sv.counts.length;k++){
    if(sv.cid(k,1)==added.cid(1,1)&&sv.counts[k-1]==added.total()){
     choose(Series.SV,0);s=k;e=b.selected;refresh();toast("已切换到《硅谷》第 "+k+" 季");return;
    }
   }
   added.save(this);choose(added.uid,b.selected);refresh();toast("已加入《"+added.title+"》 · "+added.total()+" 集");
  });
 }
 private void search(String previous){
  LinearLayout b=box(this,true,18);
  EditText word=field(b,"输入剧名，例如 硅谷");word.setSingleLine(true);
  word.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});word.setText(previous);
  put(b,text(this,"搜索 B 站的影视、番剧和部分普通视频。选择结果后可查看分集。",13,MUTED,false),6);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("搜索剧名").setView(b)
   .setPositiveButton("搜索",null).setNegativeButton("取消",null).show();
  dialog.getButton(-1).setOnClickListener(v->{
   String name=word.getText().toString().trim();
   if(name.isEmpty()){word.setError("请输入剧名");return;}
   dialog.dismiss();
   run("正在搜索《"+name+"》",()->BiliSearch.search(name),hits->{
    AlertDialog.Builder result=new AlertDialog.Builder(this).setTitle("《"+name+"》 · 搜索结果")
      .setNegativeButton("取消",null).setNeutralButton("换个词",(d,w)->search(name));
    if(hits.isEmpty())result.setMessage("没有合适的结果。可以换中文剧名，或从添加剧集粘贴 B 站链接。");
    else{
     String[] rows=new String[hits.size()];
     for(int k=0;k<rows.length;k++){BiliSearch.Hit h=hits.get(k);rows[k]=h.title+"\n"+h.detail;}
     result.setItems(rows,(d,w)->readLink(hits.get(w).ref));
    }
    result.show();
   });
  });
  word.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
  word.setOnEditorActionListener((v,id,event)->{if(id==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){dialog.getButton(-1).performClick();return true;}return false;});
 }
 private boolean permissions(){
  if(!Settings.canDrawOverlays(this)){
   toast("在设置里找到「随看弹幕」，开启后返回这里");
   try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
   catch(Exception ex){toast("请在系统设置中手动开启悬浮窗权限");}return false;
  }
  if(!SessionAccess.enabled(this)){ask();return false;}
  return true;
 }
 private void players(){
  if(!SessionAccess.enabled(this)){ask();return;}
  ArrayList<String> ids=new ArrayList<>();ids.add("quark");
  List<String> active=QuarkClock.active(this);
  for(String k:active)if(!ids.contains(k))ids.add(k);
  if(!ids.contains(currentPlayer()))ids.add(currentPlayer());
  String[] labels=new String[ids.size()+1];
  for(int n=0;n<ids.size();n++){
   String k=ids.get(n);String app=PlayerPrefs.label(this,k);
   labels[n]=app+(active.contains(k)?"  ·  活跃":"")+(k.equals("quark")||app.equals(k)?"":"\n"+k);
  }
  labels[ids.size()]="找不到其他播放器？";
  new AlertDialog.Builder(this).setTitle("选择播放器").setSingleChoiceItems(labels,ids.indexOf(currentPlayer()),(d,w)->{
   d.dismiss();
   if(w==ids.size()){
    new AlertDialog.Builder(this).setTitle("使用其他播放器").setMessage("先在目标 App 播放视频，再回这里选择活跃播放器。如果仍看不到，或该 App 没有提供片名、集数或进度，智能跟播可能不可用。可手动选集或独立计时。")
      .setPositiveButton("重新查找",(dd,ww)->players()).setNegativeButton("关闭",null).show();return;
   }
   String player=ids.get(w);
   if(!player.equals(currentPlayer())){
    stopService(new Intent(this,FloatService.class));PlayerPrefs.prefs(this).edit().putString("source",player).apply();
    refresh();stop.setVisibility(View.GONE);smartButton.setText("识别并跟播");toast("已切换播放器，请重新开启跟播");
   }
  }).setNegativeButton("取消",null).show();
 }
 private void beginSmart(){
  if(!permissions())return;
  if(!PlayerPrefs.prefs(this).contains(autoKey())){privacy(true);return;}
  launchSmart();
 }
 private void privacy(boolean begin){
  String key=autoKey();
  new AlertDialog.Builder(this).setTitle("智能跟播 · "+playerName()).setMessage(
   "只读取所选播放器的片名、专辑、时长和播放进度。先在本地识别剧集。\n\n联网搜剧会在未匹配时把提取出的候选剧名发给 B 站。识别可能出错，私人视频建议选「仅剧库」。\n\n两种方式都会按需从 B 站加载已关联剧集的弹幕。可在匹配设置中更改。")
   .setPositiveButton("联网搜剧",(d,w)->setPolicy(key,true,begin)).setNeutralButton("仅剧库",(d,w)->setPolicy(key,false,begin)).setNegativeButton("取消",null).show();
 }
 private void setPolicy(String key,boolean online,boolean begin){
  PlayerPrefs.prefs(this).edit().putBoolean(key,online).apply();refresh();
  if(begin||activeSmart())launchSmart();
 }
 private void launchSmart(){
  if(!permissions())return;
  Intent i=new Intent(this,FloatService.class).putExtra("show",series.uid).putExtra("id",ep()).putExtra("sync",true)
    .putExtra("smart",true).putExtra("online",autoSearch());
  try{startForegroundService(i);stop.setVisibility(View.VISIBLE);smartButton.setText("重新识别并跟播");}
  catch(Exception ex){toast("系统未允许启动悬浮窗");}
 }
 private void matchSettings(){
  new AlertDialog.Builder(this).setTitle("匹配设置").setItems(new String[]{
    "选择播放器 · "+playerName(),"联网搜剧 · "+(PlayerPrefs.prefs(this).contains(autoKey())?(autoSearch()?"已开":"仅剧库"):"未设置"),
    "识别当前片名并搜索","将当前视频关联到所选集","清除手动关联"
   },(d,w)->{
    if(w==0)players();else if(w==1)privacy(false);else if(w==2||w==3)manualMatch(w==3);else{
     new AlertDialog.Builder(this).setTitle("清除所有手动关联？").setMessage("保留已添加的剧集、弹幕和校时记录。")
      .setPositiveButton("清除",(dd,ww)->{getSharedPreferences("bindings",0).edit().clear().apply();if(activeSmart())launchSmart();})
      .setNegativeButton("取消",null).show();
    }
   }).show();
 }
 private void manualMatch(boolean bind){
  if(!SessionAccess.enabled(this)){ask();return;}
  String player=currentPlayer();
  QuarkClock.Sample v=new QuarkClock(this,player,true).snapshot();
  if(v.title.isEmpty()){toast("暂时没有片名，请先在所选播放器中播放");return;}
  AutoMatch.Clue clue=new AutoMatch.Clue(v.title,v.album,v.duration);
  if(!bind){search(clue.title);return;}
  if(clue.normalized.isEmpty()||clue.episode<=0){toast("缺少剧名或集号，请手动选集。仅有集号时，智能跟播会沿用所选剧。");return;}
  AutoMatch.Target t=new AutoMatch.Target(series,s,e);
  new AlertDialog.Builder(this).setTitle("确认关联").setMessage(clue.title+"  第 "+clue.episode+" 集\n→  "+series.title+"  "+series.displayId(s,e)+"\n\n在此播放器中，同名同季的后续集数将按相同偏移匹配。")
   .setPositiveButton("关联并跟播",(d,w)->{AutoMatch.remember(this,player,clue,t);beginSmart();}).setNegativeButton("取消",null).show();
 }
 private void local(){
  LinearLayout box=box(this,true,18);
  EditText name=field(box,"剧名");name.setSingleLine();name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
  EditText count=field(box,"集数，例如 12 或 8,10,12");count.setSingleLine();
  put(box,text(this,"多季请按顺序填写每一季的集数，用逗号隔开。",13,MUTED,false),4);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("新建本地剧集").setView(box).setPositiveButton("创建",null).setNegativeButton("取消",null).show();
  dialog.getButton(-1).setOnClickListener(v->{
   String title=name.getText().toString().trim();if(title.isEmpty()){name.setError("请输入剧名");return;}
   try{
    String[] parts=count.getText().toString().trim().split("[，,、\\s]+");
    if(parts.length>99)throw new IllegalArgumentException();
    int[] numbers=new int[parts.length];for(int i=0;i<parts.length;i++)numbers[i]=Integer.parseInt(parts[i]);
    Series show=Series.manual(title,numbers);show.save(this);choose(show.uid,1);dialog.dismiss();refresh();
   }catch(Exception ex){count.setError("请填写正整数，最多 99 季、共 9999 集");}
  });
 }
 interface Result<T>{void done(T result)throws Exception;}
 private <T> void run(String label,Callable<T> task,Result<T> done){
  if(busy){toast("请稍候，正在处理上一项");return;}
  busy=true;
  LinearLayout row=box(this,false,20);row.setGravity(Gravity.CENTER_VERTICAL);
  row.addView(new ProgressBar(this),new LinearLayout.LayoutParams(dp(this,28),dp(this,28)));
  part(row,text(this,label,16,DARK,true),12);
  AlertDialog progress=new AlertDialog.Builder(this).setView(row).setCancelable(false).show();
  jobs.execute(()->{
   try{
    T value=task.call();
    runOnUiThread(()->{
     busy=false;if(isDestroyed()||isFinishing())return;progress.dismiss();
     try{done.done(value);}catch(Exception err){failed(err);}
    });
   }catch(Exception err){
    runOnUiThread(()->{busy=false;if(isDestroyed()||isFinishing())return;progress.dismiss();failed(err);});
   }
  });
 }
 private void failed(Exception err){
  String msg=err.getMessage();
  if(msg==null||!msg.matches(".*[一-龥].*"))msg="请检查网络或文件格式，再试一次。也可以导入 B 站 XML 文件。";
  toast(msg);refresh();
 }
 private void deleteCache(){
  final String id=ep();
  new AlertDialog.Builder(this).setTitle("移除 "+series.displayId(s,e)+" 的弹幕？").setMessage("仅删除工具内的这份弹幕，保留校时记录和原文件。")
   .setNegativeButton("取消",null).setPositiveButton("移除",(d,w)->{try{cache.remove(id);refresh();}catch(Exception ex){failed(ex);}}).show();
 }
 private void pickFile(){
  importedUid=series.uid;importedEpisode=ep();
  Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
  try{startActivityForResult(i,OPEN);}catch(Exception ex){toast("找不到系统文件选择器");}
 }
 @Override public void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request!=OPEN||result!=RESULT_OK||data==null||data.getData()==null||importedUid==null)return;
  final Uri u=data.getData();final String id=importedEpisode;final Series target=Series.load(this,importedUid);
  if(!"content".equals(u.getScheme())||!target.uid.equals(importedUid))return;
  Runnable task=()->run("正在导入弹幕",()->{
   try(InputStream in=getContentResolver().openInputStream(u)){
    if(in==null)throw new IOException("文件不可读取");return target.cache(this).importFile(id,in);
   }
  },n->{refresh();toast("已导入 "+n+" 集弹幕");});
  new AlertDialog.Builder(this).setTitle("导入到《"+target.title+"》").setMessage("单个 XML 对应 "+id+"。ZIP 按文件名匹配各集，重名集将替换之前的弹幕。")
   .setPositiveButton("导入",(d,w)->task.run()).setNegativeButton("取消",null).show();
 }
 private void online(boolean auto){
  final String id=ep();final String uid=series.uid;final DmCache target=cache;final long cid=series.cid(s,e);
  if(cid<=0){pickFile();return;}
  Runnable send=()->run("正在获取 "+series.displayId(s,e)+" 弹幕",()->{
   List<DanmuParser.Entry> list=Online.get(cid);target.put(id,list,true);return list.size();
  },n->{
   refresh();if(auto&&resumed&&id.equals(ep())&&uid.equals(series.uid))start();
   else toast("已缓存 "+n+" 条弹幕");
  });
  DmCache.Info data=target.info(id);
  if(data!=null&&!data.online)new AlertDialog.Builder(this).setTitle("改用 B 站弹幕？").setMessage("获取成功后将替换本集导入的弹幕，不影响原始文件。")
   .setPositiveButton("刷新",(d,w)->send.run()).setNegativeButton("取消",null).show();
  else send.run();
 }
 void start(){
  if(!Settings.canDrawOverlays(this)){
   toast("在设置里找到「随看弹幕」，开启后返回这里");
   try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
   catch(Exception ex){toast("请在系统设置中手动开启悬浮窗权限");}return;
  }
  if(sync&&!SessionAccess.enabled(this)){ask();return;}
  if(cache.info(ep())==null){online(true);return;}
  Intent i=new Intent(this,FloatService.class).putExtra("show",series.uid).putExtra("id",ep()).putExtra("sync",sync);
  try{startForegroundService(i);stop.setVisibility(View.VISIBLE);}
  catch(Exception ex){toast("系统未允许启动悬浮窗");}
 }
}

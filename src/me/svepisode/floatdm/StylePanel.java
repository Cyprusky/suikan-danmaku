package me.svepisode.floatdm;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;
import static me.svepisode.floatdm.Ui.*;

final class StylePanel {
 final Context c;
 final boolean overlay;
 final int ink,accent,sub;
 DanmuStyle st;
 final LinearLayout content;
 StylePanel(Context c,boolean overlay){
  this.c=c;this.overlay=overlay;
  st=DanmuStyle.load(c);
  ink=overlay?Color.WHITE:DARK;accent=overlay?MINT:GREEN;sub=overlay?0xffc5dbd2:MUTED;
  content=box(c,true,overlay?6:17);
  render();
 }
 void section(String name){
  TextView title=text(c,name,13,accent,true);title.setLetterSpacing(.045f);put(content,title,14);
 }
 String display(int value,int kind){
  return kind==1?value+" dp":kind==2?String.format(Locale.ROOT,"%.2f×",value/100f):value+"%";
 }
 void range(String name,int min,int max,int by,int value,int kind,IntConsumer save){
  LinearLayout line=box(c,false,0);line.setGravity(Gravity.CENTER_VERTICAL);
  TextView title=text(c,name,14,ink,true);line.addView(title,new LinearLayout.LayoutParams(dp(c,65),dp(c,39)));
  SeekBar bar=new SeekBar(c);bar.setMax((max-min)/by);bar.setProgress((value-min)/by);bar.setContentDescription(name);
  bar.setProgressTintList(ColorStateList.valueOf(accent));bar.setThumbTintList(ColorStateList.valueOf(accent));
  bar.setProgressBackgroundTintList(ColorStateList.valueOf(overlay?0xff55766a:0xffcbdcd1));
  line.addView(bar,new LinearLayout.LayoutParams(0,dp(c,41),1));
  TextView val=text(c,display(value,kind),13,ink,false);
  val.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
  line.addView(val,new LinearLayout.LayoutParams(dp(c,56),dp(c,39)));put(content,line,0);
  bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   boolean tracking;
   public void onProgressChanged(SeekBar bar,int progress,boolean user){
    int n=min+progress*by;val.setText(display(n,kind));
    if(user){save.accept(n);if(!tracking)st.save(c);}
   }
   public void onStartTrackingTouch(SeekBar b){tracking=true;}
   public void onStopTrackingTouch(SeekBar b){tracking=false;st.save(c);}
  });
 }
 void paintKey(TextView k,boolean on){
  k.setSelected(on);k.setTextColor(on?DARK:ink);
  k.setBackground(bg(c,on?MINT:(overlay?0xff34544a:0xffe8eee7),11));
 }
 void option(LinearLayout line,String name,boolean on,java.util.function.Consumer<Boolean> edit){
  TextView k=text(c,name,14,ink,true);paintKey(k,on);k.setMinHeight(dp(c,39));k.setGravity(Gravity.CENTER);
  k.setOnClickListener(v->{boolean enabled=!k.isSelected();paintKey(k,enabled);edit.accept(enabled);st.save(c);});
  part(line,k,line.getChildCount()==0?0:6);
 }
 LinearLayout row(){LinearLayout r=box(c,false,0);put(content,r,7);return r;}
 void render(){
  content.removeAllViews();
  range("字号",12,26,1,st.size,1,n->st.size=n);
  range("不透明度",20,100,5,st.opacity,0,n->st.opacity=n);
  range("滚动速度",50,180,5,st.speed,2,n->st.speed=n);
  range("显示区域",25,100,5,st.area,0,n->st.area=n);
  range("弹幕密度",20,100,5,st.density,0,n->st.density=n);
  section("显示类型  ·  点亮显示，点暗屏蔽");
  LinearLayout r=row();
  option(r,"滚动",st.scroll,x->st.scroll=x);option(r,"顶部",st.top,x->st.top=x);
  option(r,"底部",st.bottom,x->st.bottom=x);option(r,"彩色",st.color,x->st.color=x);
  section("排版");
  r=row();option(r,"加粗",st.bold,x->st.bold=x);option(r,"描边",st.outline,x->st.outline=x);
  r=row();option(r,"合并重复",st.merge,x->st.merge=x);option(r,"避开字幕",st.protect,x->st.protect=x);
  put(content,text(c,"避开字幕会为底部对白留出 22% 的高度。",12,sub,false),8);
  if(overlay)put(content,text(c,"在主界面的「弹幕设置」中编辑屏蔽词。",12,sub,false),4);
  else{
   section("屏蔽词");
   EditText words=new EditText(c);words.setHint("例如 剧透，打卡，结局");words.setText(st.raw);
   words.setTextSize(15);words.setTextColor(ink);words.setHintTextColor(sub);words.setMaxLines(4);
   words.setFilters(new InputFilter[]{new InputFilter.LengthFilter(600)});
   words.setContentDescription("屏蔽词");
   words.addTextChangedListener(new android.text.TextWatcher(){
    public void beforeTextChanged(CharSequence s,int a,int b,int d){}
    public void onTextChanged(CharSequence s,int a,int b,int d){}
    public void afterTextChanged(android.text.Editable e){st.keywords(e.toString());st.save(c);}
   });
   put(content,words,2);
   put(content,text(c,"用逗号或换行分隔，包含任意一个词的弹幕都会隐藏。",12,sub,false),4);
  }
  TextView reset=button(c,"恢复显示默认值",overlay?0xff31574d:0xffe5eee6,ink,v->{
   String words=st.raw;st=new DanmuStyle();st.keywords(words);st.save(c);render();
  });put(content,reset,12);
 }
 static void show(Activity activity){
  ScrollView scroll=new ScrollView(activity);scroll.addView(new StylePanel(activity,false).content);
  new AlertDialog.Builder(activity).setTitle("弹幕设置").setView(scroll).setPositiveButton("完成",null).show();
 }
}

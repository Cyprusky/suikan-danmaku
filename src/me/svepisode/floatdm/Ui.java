package me.svepisode.floatdm;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
final class Ui {
 static final int DARK=0xff123830, GREEN=0xff166e55, MINT=0xffd3f58b, PAPER=0xfff5f6ee, INK=0xff1a302c, MUTED=0xff4e6961;
 static int dp(Context c,float v){return Math.round(c.getResources().getDisplayMetrics().density*v);}
 static GradientDrawable bg(Context c,int color,int r){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,r));return d;}
 static TextView text(Context c,String t,int size,int color,boolean bold){
  TextView a=new TextView(c);a.setText(t);a.setTextSize(size);a.setTextColor(color);
  a.setGravity(Gravity.CENTER_VERTICAL);a.setIncludeFontPadding(true);
  if(bold)a.setTypeface(Typeface.DEFAULT_BOLD);return a;
 }
 static TextView button(Context c,String t,int col,int fg,View.OnClickListener fn){
  TextView a=text(c,t,16,fg,true);a.setGravity(Gravity.CENTER);a.setMinHeight(dp(c,50));a.setPadding(dp(c,10),dp(c,6),dp(c,10),dp(c,6));a.setBackground(bg(c,col,14));a.setOnClickListener(fn);a.setFocusable(true);return a;
 }
 static LinearLayout box(Context c,boolean v,int p){LinearLayout a=new LinearLayout(c);a.setOrientation(v?1:0);int i=dp(c,p);a.setPadding(i,i,i,i);return a;}
 static void put(LinearLayout box,View v,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(box.getContext(),top);box.addView(v,p);}
 static void part(LinearLayout box,View v,int left){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1f);p.leftMargin=dp(box.getContext(),left);box.addView(v,p);}
}

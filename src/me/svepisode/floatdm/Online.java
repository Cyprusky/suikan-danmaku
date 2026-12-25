package me.svepisode.floatdm;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.zip.*;
import javax.net.ssl.HttpsURLConnection;

// No account, media session data, local filenames or notification fields are inputs.
final class Online {
 static List<DanmuParser.Entry> get(long cid)throws IOException {
  if(cid<=0)throw new IOException("本集尚未关联 B 站，请导入 XML");
  HttpsURLConnection h=(HttpsURLConnection)new URL("https://api.bilibili.com/x/v1/dm/list.so?oid="+cid).openConnection();
  h.setConnectTimeout(8000);h.setReadTimeout(11000);h.setInstanceFollowRedirects(false);h.setUseCaches(false);
  h.setRequestProperty("Accept-Encoding","gzip, deflate");
  h.setRequestProperty("User-Agent","Suikan/2.0 (Android)");
  try{
   int status=h.getResponseCode();
   if(status!=200)throw new IOException("B 站暂时无法返回本集弹幕（"+status+"）");
   try(BufferedInputStream in=new BufferedInputStream(h.getInputStream())){
    in.mark(8);int a=in.read(),b=in.read();in.reset();
    List<DanmuParser.Entry> entries;
    if(a==31&&b==139){
     try(InputStream z=new GZIPInputStream(in)){entries=DanmuParser.xml(z);}
    }else if(a=='<'||a==239||a==32||a==10||a==13||a==9){
     entries=DanmuParser.xml(in);
    }else if(a=='{'||a=='['||a<0)throw new IOException("B 站暂未返回弹幕，请稍后重试或导入文件");
    else{
     boolean zlib=(a&15)==8 && ((a<<8)+b)%31==0;
     Inflater inflater=new Inflater(!zlib);
     try(InputStream z=new InflaterInputStream(in,inflater,8192)){entries=DanmuParser.xml(z);}
     finally{inflater.end();}
    }
    if(entries.isEmpty())throw new IOException("这集暂未获取到可显示的弹幕");
    return entries;
   }
  }finally{h.disconnect();}
 }
}

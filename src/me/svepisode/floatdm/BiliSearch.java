package me.svepisode.floatdm;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Worker-thread public metadata lookup. Only the confirmed search term goes to Bilibili. */
public final class BiliSearch {
    private BiliSearch() {}
    public static final class Hit {
        public final String title, ref, detail;
        // A catalog entry, never an uploader video. Still verify title, season and episode.
        public final boolean series;
        Hit(String title, String ref, String detail, boolean series) {
            this.title=title; this.ref=ref; this.detail=detail; this.series=series;
        }
    }

    private static final int MAX_SERIES=24, MAX_VIDEOS=5;
    private static final Pattern SEASON=Pattern.compile("第\\s*[零〇一二两三四五六七八九十百0-9]+\\s*季");
    private static final Pattern NUMBER=Pattern.compile(
            "(?i)(?:第\\s*([0-9]{1,2})\\s*季|(?<![a-z])S(?:eason)?\\s*([0-9]{1,2})(?:E[0-9]{1,4})?)$");
    private static final Pattern CLIP=Pattern.compile("混剪|剪辑|盘点|解说|预告|高光|片段|速看|看完|看懂|花絮|reaction", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG=Pattern.compile("<[^<>]{1,160}>");
    private static final Pattern SPACE=Pattern.compile("[\\p{C}\\p{Z}\\s]+");
    private static String clean(String input) {
        return SPACE.matcher(input).replaceAll(" ").trim();
    }
    private static String field(JSONObject object, String name) {
        if (object==null || object.isNull(name)) return "";
        String s=object.optString(name,"");
        if (s.length()>2048) return "";
        s=clean(TAG.matcher(s).replaceAll("").replace("&quot;","\"").replace("&#39;","'")
                .replace("&lt;","<").replace("&gt;",">").replace("&nbsp;"," ").replace("&amp;","&"));
        return s.codePointCount(0,s.length())>120 ? s.substring(0,s.offsetByCodePoints(0,120))+"…" : s;
    }
    private static String key(String title) {
        return title.replaceAll("[^\\p{L}\\p{N}]","").toLowerCase(Locale.ROOT);
    }
    private static String base(String title) {
        return SEASON.split(title,2)[0].trim();
    }
    private static String chinese(int n) {
        String digits="零一二三四五六七八九";
        String tens=n<10?"":n<20?"十":digits.charAt(n/10)+"十";
        return n%10==0?tens:tens+digits.charAt(n%10);
    }
    private static int rank(String title,String original,String term) {
        if (key(title).equals(term)) return 4;
        if (key(base(title)).equals(term)) return 3;
        if (original.startsWith(title)) original=original.substring(title.length()).trim();
        original=original.replaceFirst("(?i)\\s+s(?:eason)?\\s*[0-9]+.*$","");
        if (key(original).equals(term)) return 2;
        return key(title).contains(term)?1:0;
    }
    private static String ref(JSONObject row) {
        long id=row.optLong("season_id",0);
        return id>0 && id<100000000000000000L ? "ss"+id : "";
    }
    private static String detail(String kind, String extra) {
        return extra.isEmpty() ? kind : kind+" · "+extra;
    }

    public static List<Hit> search(String query) throws IOException {
        if (query==null || query.length()>256) throw new IOException("请输入剧名");
        String name=clean(query);
        String requested="";
        Matcher number=NUMBER.matcher(name);
        if (number.find() && number.start()>0) {
            int n=Integer.parseInt(number.group(1)!=null?number.group(1):number.group(2));
            if (n>0) {
                name=name.substring(0,number.start()).trim();
                requested="第"+chinese(n)+"季";
            }
        }
        String term=key(name);
        if (term.isEmpty() || name.codePointCount(0,name.length())>64 || name.contains("://"))
            throw new IOException("请输入不超过 64 字的剧名");
        String q=URLEncoder.encode(name,"UTF-8").replace("+","%20");
        JSONObject data=request("x/web-interface/search/all/v2?keyword="+q,false);
        JSONArray groups=data.optJSONArray("result");
        if (groups==null) throw new IOException("B 站没有返回可用的搜索结果，请稍后重试");
        Map<String,Hit> official=new LinkedHashMap<>(), videos=new LinkedHashMap<>();
        Hit first=null;
        int best=-1;
        for (int i=0; i<Math.min(64,groups.length()); i++) {
            JSONObject group=groups.optJSONObject(i);
            if (group==null) continue;
            String type=group.optString("result_type","");
            boolean pgc=type.equals("media_ft") || type.equals("media_bangumi");
            if (!pgc && !type.equals("video")) continue;
            JSONArray rows=group.optJSONArray("data");
            if (rows==null) continue;
            for (int j=0;j<Math.min(40,rows.length());j++) {
                JSONObject row=rows.optJSONObject(j);
                if (row==null) continue;
                String title=field(row,"title");
                if (title.isEmpty()) continue;
                if (pgc) {
                    String id=ref(row);
                    if (id.isEmpty() || official.size()>=MAX_SERIES) continue;
                    String kind=field(row,"season_type_name");
                    String info=detail(kind.isEmpty()?"影视":kind,field(row,"areas"));
                    Hit h=new Hit(title,id,detail(info,field(row,"index_show")),true);
                    official.put(id,h);
                    int score=rank(title,field(row,"org_title"),term);
                    if (score>best) { first=h; best=score; }
                } else if (videos.size()<MAX_VIDEOS) {
                    String id=row.optString("bvid","");
                    String length=field(row,"duration");
                    if (!id.matches("BV[0-9A-Za-z]{10}") || !key(title).contains(term) ||
                            CLIP.matcher(title).find() || !length.matches("[0-9]{1,7}:[0-5]?[0-9]")) continue;
                    int minutes=Integer.parseInt(length.substring(0,length.indexOf(':')));
                    if (minutes<5) continue;
                    videos.put(id,new Hit(title,id,"普通视频 · "+minutes+" 分钟",false));
                }
            }
        }
        // The all-search page normally lists only the three newest seasons.
        Map<String,Hit> results=new LinkedHashMap<>();
        if (first!=null) {
            if (best==4) results.put(first.ref,first);
            try { if (best>=2) addSeasons(results,first,official); }
            catch (IOException e) {
                if (Thread.currentThread().isInterrupted()) throw e;
                // The primary results are still useful if the optional catalog is unavailable.
            }
            results.put(first.ref,first);
            results.putAll(official);
        }
        List<Hit> hits=new ArrayList<>(results.values());
        if (!requested.isEmpty()) {
            final String season=requested;
            hits.sort((a,b)->Boolean.compare(b.title.contains(season),a.title.contains(season)));
        }
        if (hits.size()>MAX_SERIES) hits.subList(MAX_SERIES,hits.size()).clear();
        hits.addAll(videos.values());
        return Collections.unmodifiableList(hits);
    }

    private static void addSeasons(Map<String,Hit> results,Hit hit,Map<String,Hit> official) throws IOException {
        String root=base(hit.title);
        if (root.isEmpty()) return;
        JSONObject info=request("pgc/view/web/season?season_id="+hit.ref.substring(2),true);
        if (!hit.ref.equals(ref(info))) return;
        JSONArray seasons=info.optJSONArray("seasons");
        if (seasons==null || seasons.length()<2) return;
        for (int i=0;i<Math.min(128,seasons.length()) && results.size()<MAX_SERIES-1;i++) {
            JSONObject row=seasons.optJSONObject(i);
            if (row==null) continue;
            String id=ref(row), suffix=field(row,"season_title");
            if (id.isEmpty() || !SEASON.matcher(suffix).lookingAt()) continue;
            Hit known=official.get(id);
            String label=known!=null ? known.title : root+" "+suffix;
            String text=detail("系列分季",field(row.optJSONObject("new_ep"),"index_show"));
            results.put(id,known!=null ? known : new Hit(label,id,text,true));
        }
    }

    private static JSONObject request(String route,boolean related) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("搜索已取消");
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.bilibili.com/"+route).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(related?3000:5000);
        c.setReadTimeout(related?3500:6500);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent","Suikan/2.0 (Android)");
        c.setRequestProperty("Referer","https://www.bilibili.com/");
        c.setRequestProperty("Accept-Encoding","gzip");
        try {
            int status=c.getResponseCode();
            if (status!=200) throw new IOException("B 站搜索暂不可用（HTTP "+status+"），可粘贴 B 站链接");
            try (InputStream raw=c.getInputStream();
                 InputStream in="gzip".equalsIgnoreCase(c.getContentEncoding()) ? new GZIPInputStream(raw) : raw) {
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] buf=new byte[8192];
                for (int n;(n=in.read(buf))!=-1;) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("搜索已取消");
                    if (out.size()+n>2*1024*1024) throw new IOException("搜索结果过大");
                    out.write(buf,0,n);
                }
                JSONObject json=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
                int code=json.optInt("code",-1);
                JSONObject result=json.optJSONObject(related?"result":"data");
                if (code!=0 || result==null) throw new IOException("B 站搜索暂不可用（"+code+"），可粘贴 B 站链接");
                return result;
            } catch (JSONException e) { throw new IOException("B 站未返回可用的搜索数据"); }
        } finally { c.disconnect(); }
    }
}

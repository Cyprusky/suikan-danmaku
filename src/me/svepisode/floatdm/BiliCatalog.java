package me.svepisode.floatdm;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Public catalog metadata only. Invoke load on a worker thread. */
public final class BiliCatalog {
    public final String title;
    public final int selected; // index in episodes, starting at 1
    public final List<Episode> episodes;

    public static final class Episode {
        public final String label;
        public final long cid, duration;
        private Episode(String label, long cid, long duration) {
            this.label = label;
            this.cid = cid;
            this.duration = duration;
        }
    }

    private BiliCatalog(String title, int selected, List<Episode> episodes) {
        this.title = title;
        this.selected = selected;
        this.episodes = Collections.unmodifiableList(episodes);
    }

    private static final Pattern LINK = Pattern.compile(
            "(?i)https://(?:b23\\.tv|(?:(?:www|m)\\.)?bilibili\\.com)(?::443)?/[a-z0-9._~:/?#%&+@=;!$'()*,-]+");
    private static final Pattern PGC = Pattern.compile("(?i)(?:/bangumi/play/)?(ep|ss)([1-9][0-9]{0,16})/?");
    private static final Pattern VIDEO = Pattern.compile("(?i)(?:/video/)?bv([0-9a-z]{10})/?");
    private static final Pattern SHORT = Pattern.compile("/[A-Za-z0-9_-]{1,64}/?");
    private static final Pattern PAGE = Pattern.compile("(?:^|&)p=([1-9][0-9]{0,5})(?:&|$)");
    private static final String API = "https://api.bilibili.com/";

    public static BiliCatalog load(String input) throws IOException {
        if (input == null || input.length()>8192) throw invalid();
        String text = input.trim();
        Matcher match = LINK.matcher(text);
        String path = text;
        int page = 1;
        if (match.find()) {
            String link = match.group().replaceFirst("[.,!;')]+$", "");
            for (int hops=0;;hops++) {
                URI uri;
                try { uri = new URI(link); }
                catch (URISyntaxException ex) { throw invalid(); }
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo()!=null ||
                        (uri.getPort()!=-1 && uri.getPort()!=443)) throw invalid();
                String host = uri.getHost();
                path = uri.getRawPath();
                if (path==null || path.length()>128) throw invalid();
                Matcher p = PAGE.matcher(uri.getRawQuery()==null ? "" : uri.getRawQuery());
                if (p.find()) page = Integer.parseInt(p.group(1));
                if ("b23.tv".equalsIgnoreCase(host)) {
                    if (hops>=2 || !SHORT.matcher(path).matches()) throw invalid();
                    // Never pass the pasted URL, query or redirect target to the network layer.
                    link = expand(path);
                } else {
                    if (!("www.bilibili.com".equalsIgnoreCase(host) || "m.bilibili.com".equalsIgnoreCase(host)
                            || "bilibili.com".equalsIgnoreCase(host))) throw invalid();
                    break;
                }
            }
        }
        Matcher pgc = PGC.matcher(path);
        Matcher video = VIDEO.matcher(path);
        if (pgc.matches()) {
            boolean ep = "ep".equalsIgnoreCase(pgc.group(1));
            long id = Long.parseLong(pgc.group(2));
            return catalog(read("pgc/view/web/season?"+(ep ? "ep_id=" : "season_id=")+id),true,ep?id:0);
        }
        if (video.matches()) {
            return catalog(read("x/web-interface/view?bvid=BV"+video.group(1)),false,page);
        }
        throw invalid();
    }

    private static IOException invalid() {
        return new IOException("请粘贴 B 站 HTTPS 剧集、BV 视频或 b23.tv 分享链接");
    }

    private static HttpsURLConnection connection(String fixedUrl) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection)new URL(fixedUrl).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setConnectTimeout(9000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36");
        c.setRequestProperty("Accept-Encoding", "gzip");
        c.setRequestProperty("Referer", "https://www.bilibili.com/");
        return c;
    }

    private static String expand(String path) throws IOException {
        HttpsURLConnection c = connection("https://b23.tv"+path);
        try {
            int status = c.getResponseCode();
            String dest = c.getHeaderField("Location");
            if (status<300 || status>=400 || dest==null || dest.length()>8192)
                throw new IOException("短链接解析失败，请使用 B 站完整网址");
            return dest;
        } finally { c.disconnect(); }
    }

    private static JSONObject read(String route) throws IOException {
        HttpsURLConnection c = connection(API+route);
        try {
            int status = c.getResponseCode();
            if (status!=200) throw new IOException("B 站目录请求失败（HTTP "+status+"）");
            try (InputStream stream = c.getInputStream();
                 InputStream decoded = "gzip".equalsIgnoreCase(c.getContentEncoding()) ?
                         new GZIPInputStream(stream) : stream) {
                byte[] buffer = new byte[16384];
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                int n;
                while ((n=decoded.read(buffer))!=-1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("目录读取已取消");
                    if (out.size()+n>8*1024*1024) throw new IOException("目录数据过大");
                    out.write(buffer,0,n);
                }
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            } catch (JSONException e) { throw new IOException("未收到可用的 B 站目录"); }
        } finally { c.disconnect(); }
    }

    private static String label(String s) {
        String clean=s.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+"," ").trim();
        return clean.codePointCount(0,clean.length())<=120 ? clean :
                clean.substring(0,clean.offsetByCodePoints(0,120))+"…";
    }

    private static BiliCatalog catalog(JSONObject json, boolean pgc, long target) throws IOException {
        int code=json.optInt("code",-1);
        if (code!=0) throw new IOException("B 站未提供公开目录（"+code+"）");
        JSONObject data=json.optJSONObject(pgc?"result":"data");
        JSONArray rows=data==null ? null : data.optJSONArray(pgc?"episodes":"pages");
        if (rows==null || rows.length()==0) throw new IOException("未找到可用分集");
        if (rows.length()>5000) throw new IOException("目录分集过多");
        String title=label(data.optString("title",""));
        List<Episode> episodes=new ArrayList<>();
        int selected=0;
        for (int i=0;i<rows.length();i++) {
            JSONObject item=rows.optJSONObject(i);
            if (item==null) continue;
            long cid=item.optLong("cid",0), duration=item.optLong("duration",0);
            if (cid<=0 || duration<=0 || duration>(pgc?Integer.MAX_VALUE:Integer.MAX_VALUE/1000)) continue;
            int page=item.optInt("page",i+1);
            String shortName=pgc?label(item.optString("title","")):"P"+page;
            if (shortName.isEmpty()) shortName=String.valueOf(i+1);
            if (pgc && shortName.matches("[0-9]+")) shortName="第"+shortName+"集";
            String extra=label(item.optString(pgc?"long_title":"part",""));
            if (!extra.isEmpty() && !extra.equals(shortName)) shortName+=" · "+extra;
            episodes.add(new Episode(shortName,cid,pgc?duration:duration*1000L));
            if (pgc ? (target==0 && selected==0 || target==item.optLong("id",-1)) : target==page)
                selected=episodes.size();
        }
        if (selected==0) throw new IOException("该分集没有可用的公开弹幕标识或时长");
        return new BiliCatalog(title.isEmpty()?"B 站视频":title,selected,episodes);
    }
}

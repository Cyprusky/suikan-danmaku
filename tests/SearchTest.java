package me.svepisode.floatdm;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Live public-metadata integration smoke test. No cookies, account, video, or audio. */
public final class SearchTest {
    private static List<BiliSearch.Hit> lookup(String query) throws IOException {
        List<BiliSearch.Hit> hits=BiliSearch.search(query);
        Set<String> refs=new HashSet<>();
        int series=0, videos=0;
        for (BiliSearch.Hit hit:hits) {
            if (!refs.add(hit.ref) || hit.title.isEmpty() || hit.title.contains("<em") ||
                    hit.detail.isEmpty()) throw new AssertionError("invalid result "+hit.ref);
            if (hit.series) {
                if (!hit.ref.matches("ss[1-9][0-9]{0,16}") || videos!=0 || ++series>24)
                    throw new AssertionError("invalid season "+hit.ref);
            } else if (!hit.ref.matches("BV[0-9A-Za-z]{10}") || ++videos>5)
                throw new AssertionError("invalid video "+hit.ref);
        }
        System.out.println(query+" · "+series+" 正式条目 · "+videos+" 视频");
        return hits;
    }
    private static void catalog(String query,String ref,int size) throws IOException {
        List<BiliSearch.Hit> hits=lookup(query);
        if (hits.isEmpty()) throw new AssertionError("no matches for "+query);
        BiliSearch.Hit first=hits.get(0);
        if (!first.series || !first.ref.equals(ref)) throw new AssertionError(first.title+" "+first.ref);
        BiliCatalog c=BiliCatalog.load(first.ref);
        if (c.episodes.size()!=size || c.episodes.get(0).cid<=0) throw new AssertionError(c.title);
        System.out.println(c.title+" · "+first.ref+" · "+c.episodes.size()+" 集");
    }
    public static void main(String[] args) throws IOException {
        for (String bad:new String[]{null," ","https://example.org/","<>&","\u200b"}) {
            try { BiliSearch.search(bad); throw new AssertionError("invalid query accepted"); }
            catch (IOException expected) {
                if (!expected.getMessage().startsWith("请输入")) throw expected;
            }
        }
        List<BiliSearch.Hit> seasons=lookup("硅谷");
        for (int i=0;i<6;i++) if (!seasons.get(i).ref.equals("ss"+(47471+i)))
            throw new AssertionError("硅谷 season "+(i+1));
        catalog("硅谷 第3季","ss47473",10);
        catalog("老友记","ss38729",24);
        catalog("工作细胞","ss24588",14);
        boolean manual=false;
        for (BiliSearch.Hit h:lookup("黑马程序员")) if (!h.series) { manual=true; break; }
        if (!manual) throw new AssertionError("no manual BV result");
    }
}

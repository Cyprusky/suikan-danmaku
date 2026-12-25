package me.svepisode.floatdm;

import java.io.IOException;

/** Live public metadata smoke test, requires network and org.json. */
public final class CatalogTest {
    private static void check(String input, int selected, int count, long cid, long ms) throws IOException {
        BiliCatalog catalog = BiliCatalog.load(input);
        BiliCatalog.Episode ep = catalog.episodes.get(catalog.selected - 1);
        if (catalog.selected != selected || catalog.episodes.size() != count ||
                ep.cid != cid || ep.duration != ms || ep.label.isEmpty() || catalog.title.isEmpty())
            throw new AssertionError(input);
        System.out.println(catalog.title + " " + selected + "/" + count + " " + ep.label);
    }

    public static void main(String[] args) throws IOException {
        for (String bad : new String[] {
                "http://www.bilibili.com/bangumi/play/ep817870",
                "https://www.bilibili.com.example.org/bangumi/play/ep817870",
                "https://b23.tv@example.org/abc",
                "https://www.bilibili.com:8443/video/BV1et411b73Z",
                "https://b23.tv/../../bad", "https://b23.tv/%2e%2e", "https://b23.tv//example.org",
                "https://www.bilibili.com/bangumi/play/ep817870/other",
                "ep000", "ss999999999999999999999999", "BV1et411b73Z/extra", null }) {
            try {
                BiliCatalog.load(bad);
                throw new AssertionError(bad);
            } catch (IOException expected) {
                if (!expected.getMessage().startsWith("请粘贴")) throw expected;
            }
        }
        check("分享 https://www.bilibili.com/bangumi/play/ep817870", 1, 8, 1473592724L, 1637000L);
        check("ep817871", 2, 8, 1473595539L, 1438000L);
        check("https://m.bilibili.com/bangumi/play/ss24588", 1, 14, 49053680L, 1421000L);
        // Build both routes from a public video ID without a generated share token or referral data.
        String videoId = "BV1et411b73Z";
        check("【教程】https://www.bilibili.com/video/" + videoId + "/?p=2&test=1。",
                2, 314, 1572020742L, 566000L);
        check("【分享】https://b23.tv/" + videoId + "?p=2", 2, 314, 1572020742L, 566000L);
    }
}

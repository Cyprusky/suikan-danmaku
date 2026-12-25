package me.svepisode.floatdm;

import java.util.Locale;

public final class EpisodeNameTest {
    private static int checks, failures;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) { failures++; System.err.println(message); }
    }
    private static void name(String input, String title, int season, int episode) {
        EpisodeName e = EpisodeName.parse(input);
        check(e != null && e.title.equals(title) && e.season == season && e.episode == episode,
                input + " -> [" + e.title + "], " + e.season + ", " + e.episode);
    }
    public static void main(String[] args) {
        name("样例剧S01E02.mkv","样例剧",1,2);
        name("样例剧 - S01E01 - 第1集.mkv","样例剧",1,1);
        name("《硅谷 第一季》","硅谷",1,0);
        name("硅谷\u00a0第六季\u2009第七集","硅谷",6,7);
        name("硅谷　第２季　第１０集.mp4","硅谷",2,10);
        name("硅谷 第二季 第十集 绝地反击","硅谷",2,10);
        name("硅谷（第三季）","硅谷",3,0);
        name("【硅谷】第一季 第1集：最小可行产品","硅谷",1,1);
        name("硅谷 第1季 第2集：股份分配","硅谷",1,2);
        name("Silicon Valley S01E02: The Cap Table","Silicon Valley",1,2);
        name("【字幕组】S01E02.mkv","",1,2);
        name("硅谷 第四季（中字） - 哔哩哔哩","硅谷",4,0);
        name("硅谷 - 第三季 - 02.mkv","硅谷",3,2);
        name("劇名第兩季第十一話","劇名",2,11);
        name("名侦探柯南 第一季 第一千零二十三集","名侦探柯南",1,1023);
        name("动画 第九十九季 第九千九百九十九话","动画",99,9999);
        name("《我的三体》 第三季 03集","我的三体",3,3);
        name("第十二集","",0,12);
        name("硅谷 EP02.mkv","硅谷",0,2);
        name("硅谷02.mkv","硅谷",0,2);
        name("EP02","",0,2);
        name("02.mkv","",0,2);
        name("002.mp4","",0,2);
        name("S01E02.mkv","",1,2);
        name("Silicon Valley S1E2 - Runaway Devaluation.mp4","Silicon Valley",1,2);
        name("Silicon.Valley.S01E02.1080p.WEB-DL.DDP5.1.H.264-GROUP.mkv","Silicon Valley",1,2);
        name("Silicon.Valley.2014.1080p.WEB-DL.mkv","Silicon Valley",0,0);
        name("Silicon Valley S01 E02","Silicon Valley",1,2);
        name("Silicon Valley Season 02 Episode 10 - 720p","Silicon Valley",2,10);
        name("Silicon Valley - 2x03 - Business","Silicon Valley",2,3);
        name("Silicon.Valley.2014.s06e07.2160p.WEBRip.x265.AAC.mkv","Silicon Valley",6,7);
        name("Silicon Valley (2014) S01E01.mkv","Silicon Valley",1,1);
        name("Silicon Valley Season 5","Silicon Valley",5,0);
        name("Silicon Valley - 02 [WEB-DL 1080p].mkv","Silicon Valley",0,2);
        name("【字幕组】硅谷 [S01E02] [1080p] [中英双语].mkv","硅谷",1,2);
        name("[样例字幕组]硅谷.S01E02.1080p.BluRay.x264.mkv","硅谷",1,2);
        name("硅谷.2014.S01E02.中英双字.蓝光.mkv","硅谷",1,2);
        name("硅谷 (2014) 1080p 蓝光","硅谷",0,0);
        name("硅谷 全8集","硅谷",0,0);
        name("硅谷.1080p.WEB-DL.H.264.AAC.mkv","硅谷",0,0);
        name("Silicon Valley 1920x1080","Silicon Valley",0,0);
        name("Silicon Valley 4K","Silicon Valley",0,0);
        name("硅谷 2014","硅谷",0,0);
        name("硅谷 - 720.mkv","硅谷",0,0);
        name("2014.mkv","",0,0);
        name("1080p.mkv","",0,0);
        name("/fixtures/样例目录/样例剧S01E02.mkv","样例剧",1,2);
        name("X:\\fixtures\\sample\\Silicon.Valley.S01E02.webm","Silicon Valley",1,2);
        for (String invalid : new String[]{null, "", "\u3000", "https://host.example/secret/S01E02.mkv",
                "content://media.example/external/0", "file:///fixtures/private/样例剧S01E02.mkv",
                "https%3A%2F%2Fhost.example%2F0", "www.example.invalid", "sample@example.invalid S01E02",
                "private_00000000000.mkv", "000 0000 0000 S01E02.mkv", "昵称 微信 sample EP01",
                "tel:000-00000000", "公司会议录像 EP02.mp4", "https://example.invalid/?test=1",
                "/fixtures/example","/fixtures/DCIM/","家庭录像 S01E02.mp4","密码样例.mkv",
                "会议录制.S01E01.mp4", "192.0.2.1", "Sample\nS01E01", "机密文档.pdf",
                "IMG_00000000_000000.mp4", "abcdefabcdefabcdefabcdef.mkv", new String(new char[1025])})
            name(invalid,"",0,0);
        check(EpisodeName.key("《硅谷 第一季》").equals("硅谷"), "book title key");
        check(EpisodeName.seasonOf("硅谷（第六季）") == 6, "season in brackets");
        check(EpisodeName.seasonOf("Silicon Valley Season 02") == 2, "English season");
        check(EpisodeName.key("Silicon Valley (2014) S03").equals("siliconvalley"), "English key");
        check(EpisodeName.key(null).isEmpty() && EpisodeName.seasonOf(null) == 0, "null key");
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            check(EpisodeName.key("SILICON VALLEY").equals("siliconvalley"),"locale-independent matching");
        } finally { Locale.setDefault(before); }
        if (failures > 0) throw new AssertionError(failures + " failed");
        System.out.println("PASS " + checks + " checks");
    }
}

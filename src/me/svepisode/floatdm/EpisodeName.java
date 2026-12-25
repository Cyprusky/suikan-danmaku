package me.svepisode.floatdm;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local filename hints only. A title is a search suggestion, never an authorization to send it. */
final class EpisodeName {
    final String title;
    final int season, episode;
    private EpisodeName(String title, int season, int episode) {
        this.title = title;
        this.season = season;
        this.episode = episode;
    }

    private static final EpisodeName UNKNOWN = new EpisodeName("", 0, 0);
    private static final Pattern VIDEO = Pattern.compile(
            "(?i)\\.(?:mkv|mp4|m4v|webm|avi|mov|rmvb?|flv|f4v|ts|m2ts|mpg|mpeg|wmv|3gp|ogv|vob|m3u8)$");
    private static final Pattern LINK = Pattern.compile(
            "(?i)://|^//|(?:^|\\s)(?:https?|file|content|ftp|magnet|mailto|tel|ed2k|data):|"
            + "www\\.|[?@#=%&]|\\.(?:com|cn|net|org|io|xyz|cc|me|tv|top|vip|info|app)(?=$|[^a-z0-9])|"
            + "(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?![0-9])");
    private static final Pattern PRIVATE = Pattern.compile(
            "(?i)\\d{7}|\\d(?:[ ._+()-]*\\d){9}|[a-f0-9]{12}|[a-z0-9]{28}|"
            + "密码|口令|验证码|提取码|链接|手机号?|联系方式|联系电话|电话|微信|邮箱|身份证|地址|住址|账号|帐号|"
            + "私人|隐私|私密|通讯录|聊天记录|会议纪要|会议录制|会议录像|会议录屏|家庭录像|屏幕录制|录屏|摄像头|"
            + "(?:^|[^a-z])(?:qq|wx|wechat|uid|user(?:id|name)?|token|secret|password|pwd|auth|cookie|"
            + "private|confidential|screencast|img|vid|dsc|pxl)(?![a-z])|"
            + "\\.(?:pdf|docx?|xlsx?|pptx?|txt|csv|zip|rar|7z|png|jpe?g|heic|apk|json|log)$");
    private static final String SEP = "[ ._\\-]*";
    private static final String EP = "e(?:p(?:isode)?)?" + SEP + "([0-9]{1,4})(?![0-9]|[pi](?![a-z]))";
    private static final Pattern PAIR = Pattern.compile(
            "(?i)s(?:eason)?" + SEP + "([0-9]{1,2})" + SEP + EP);
    private static final Pattern CROSS = Pattern.compile(
            "(?i)(?<![0-9])([0-9]{1,2})x([0-9]{1,3})(?![0-9])");
    private static final Pattern SEASON = Pattern.compile(
            "(?i)(?<![a-z])s(?:eason)?" + SEP + "([0-9]{1,2})(?![a-z0-9])");
    private static final Pattern EPISODE = Pattern.compile("(?i)(?<![a-z])" + EP);
    private static final Pattern CHINESE = Pattern.compile(
            "(?:第 *([零〇一二两兩三四五六七八九十百千0-9]{1,8})|([0-9]{1,4})) *(季|集|話|话|期|回)");
    private static final Pattern BRACKETS = Pattern.compile(
            "\\[[^\\]]*\\]|\\([^)]*\\)|【[^】]*】|\\{[^}]*\\}");
    private static final Pattern TAG = Pattern.compile(
            "(?i)(?<![a-z0-9])(?:[0-9]{3,4}[x×][0-9]{3,4}|(?:360|480|540|576|720|1080|1440|2160|4320)[pi]?|"
            + "[248]k|uhd|fhd|full[ ._-]?hd|hd(?:tv|rip)?|sd|web(?:[ ._-]?(?:dl|rip))?|blu[ ._-]?ray|"
            + "bdrip|remux|dvdrip|h[ ._-]?26[45]|x26[45]|hevc|avc|av1|hdr(?:10)?|sdr|dolby|atmos|"
            + "ddp?|dts|aac|ac3|flac|10bit|8bit|amzn|nf|hmax|dsnp|proper|repack|chs|cht|eng|"
            + "夸克(?:网盘)?|中英(?:双语|字幕|双字)?|双语(?:字幕)?|中文字幕|简体中文|繁体中文|简繁|中字|"
            + "高清|超清|蓝光|无删减|未删减|完整版|国语版|英语版|全集|全[0-9]{1,4}集)(?![a-z])");
    private static final Pattern YEAR = Pattern.compile("(?<![0-9])(?:19|20)[0-9]{2}年?(?![0-9])");
    private static final Pattern NUMBER = Pattern.compile(
            "(?:^|[ _.-]+|(?<=[\\u3400-\\u9fff]))([0-9]{1,3})$");
    private static final Pattern AFTER_SEASON = Pattern.compile("(?i)^[ ._\\-）)\\]]*([0-9]{1,3})(?![a-z0-9])");
    private static final Pattern EDGE = Pattern.compile("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$");

    static EpisodeName parse(String mediaTitle) {
        if (mediaTitle == null || mediaTitle.length() > 1024) return UNKNOWN;
        String text = Normalizer.normalize(mediaTitle, Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "").replaceAll("[\\p{Zs}\\t]+", " ").trim();
        if (text.isEmpty() || text.matches("(?s).*[\\p{Cc}\\p{Zl}\\p{Zp}].*") || LINK.matcher(text).find())
            return UNKNOWN;
        // A local directory is never part of a candidate. An arbitrary path component isn't a title.
        int slash = Math.max(text.lastIndexOf('/'), text.lastIndexOf('\\'));
        if (slash >= 0) {
            text = text.substring(slash + 1);
            if (!VIDEO.matcher(text).find()) return UNKNOWN;
        }
        text = VIDEO.matcher(text).replaceFirst("").trim();
        if (text.isEmpty() || PRIVATE.matcher(text).find()) return UNKNOWN;

        int season = 0, episode = 0, end = text.length(), seasonEnd = 0;
        Matcher m = PAIR.matcher(text);
        if (m.find()) {
            season = Integer.parseInt(m.group(1));
            episode = Integer.parseInt(m.group(2));
            end = m.start();
        } else {
            m = CROSS.matcher(text);
            if (m.find() && !resolution(Integer.parseInt(m.group(2)))) {
                season = Integer.parseInt(m.group(1));
                episode = Integer.parseInt(m.group(2));
                end = m.start();
            }
            m = SEASON.matcher(text);
            if (season == 0 && m.find()) {
                season = Integer.parseInt(m.group(1));
                seasonEnd = m.end();
                end = Math.min(end, m.start());
            }
            m = EPISODE.matcher(text);
            if (episode == 0 && m.find()) {
                episode = Integer.parseInt(m.group(1));
                end = Math.min(end, m.start());
            }
        }
        m = CHINESE.matcher(text);
        while (m.find()) {
            if (m.start() > 0 && text.charAt(m.start()-1) == '全') continue;
            int n = m.group(1) == null ? Integer.parseInt(m.group(2)) : chineseNumber(m.group(1));
            if ("季".equals(m.group(3))) {
                if (season == 0 && n <= 99) {
                    season = n;
                    seasonEnd = m.end();
                }
            } else if (episode == 0 && n <= 9999) episode = n;
            end = Math.min(end, m.start());
        }

        if (episode == 0 && seasonEnd > 0) {
            m = AFTER_SEASON.matcher(text.substring(seasonEnd));
            if (m.find() && !resolution(Integer.parseInt(m.group(1)))) episode = Integer.parseInt(m.group(1));
        }
        String candidate = text.substring(0, end).trim();
        if (candidate.indexOf(':') >= 0) return UNKNOWN;
        if (candidate.matches("【[^】]+】") && !candidate.matches(".*(?:字幕组|影视|美剧|动漫|电视剧|网盘|追剧).*"))
            candidate = candidate.substring(1, candidate.length()-1);
        candidate = BRACKETS.matcher(candidate).replaceAll(" ");
        candidate = candidate.replaceAll("[《》「」『』]", " ").trim();
        m = TAG.matcher(candidate);
        if (m.find()) candidate = candidate.substring(0, m.start()).trim();
        candidate = YEAR.matcher(candidate).replaceAll(" ").trim();
        candidate = EDGE.matcher(candidate).replaceAll("");
        m = NUMBER.matcher(candidate);
        if (episode == 0 && season == 0 && m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (!resolution(n) && (m.start() == 0 || m.group(1).startsWith("0") ||
                    candidate.charAt(m.start()) == '-' || candidate.charAt(m.start()) == '_')) {
                episode = n;
                candidate = candidate.substring(0, m.start());
            }
        }
        candidate = EDGE.matcher(candidate).replaceAll("").replaceAll("[._ ]+", " ").trim();
        if (candidate.length() > 64 || !candidate.matches("[\\p{L}\\p{M}\\p{N} '’·-]+")
                || candidate.matches("[0-9 ]+") || PRIVATE.matcher(candidate).find())
            candidate = "";
        return new EpisodeName(candidate, season, episode);
    }

    private static boolean resolution(int n) {
        return n == 360 || n == 480 || n == 540 || n == 576 || n == 720;
    }

    private static int chineseNumber(String text) {
        text = text.replace('〇','零').replace('两','二').replace('兩','二');
        int total = 0, digit = 0;
        for (int i=0; i<text.length(); i++) {
            char c = text.charAt(i);
            int unit = c == '千' ? 1000 : c == '百' ? 100 : c == '十' ? 10 : 0;
            if (unit != 0) {
                total += Math.max(digit, 1) * unit;
                digit = 0;
            } else digit = digit * 10 + (c <= '9' ? c - '0' : "零一二三四五六七八九".indexOf(c));
            if (digit > 9999 || total > 9999) return 0;
        }
        return total + digit;
    }

    static String key(String name) {
        return parse(name).title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    static int seasonOf(String name) { return parse(name).season; }
}

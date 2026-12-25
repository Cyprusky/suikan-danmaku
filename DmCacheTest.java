package me.svepisode.floatdm;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import me.svepisode.floatdm.DanmuParser.Entry;

/** Pass the six-season XML ZIP path to also verify all 53 episodes. */
public final class DmCacheTest {
    private static int checks;
    private static final String A = "S01E01", B = "S01E02";
    private static final String XML = "<i><d p='2.345,4,25,255'>底部</d><d p='1.003,1,25,0'>早😀</d></i>";
    private interface Task { void run() throws IOException; }
    private static void ok(boolean condition) {
        if (!condition) throw new AssertionError("Failed check " + (checks + 1));
        checks++;
    }
    private static void rejects(Task task) {
        try { task.run(); throw new AssertionError("Expected IOException at check " + (checks + 1)); }
        catch (IOException expected) { checks++; }
    }
    private static ByteArrayInputStream xml(String s) { return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)); }
    private static byte[] zip(String... pairs) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (int i=0; i<pairs.length; i+=2) {
                z.putNextEntry(new ZipEntry(pairs[i]));
                z.write(pairs[i+1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }
    private static int batch(DmCache cache, String selected, String... pairs) throws IOException {
        return cache.importFile(selected, new ByteArrayInputStream(zip(pairs)));
    }
    private static void clean(File dir) throws IOException {
        if (dir.isDirectory()) for (File file : dir.listFiles()) clean(file);
        Files.delete(dir.toPath());
    }
    private static void tests(File root, String[] args) throws IOException {
        File sv = new File(root, "sv");
        DmCache c = new DmCache(sv);
        ok(c.read(A).isEmpty() && c.info(A) == null);
        c.remove(A);
        rejects(() -> c.importFile("../bad", xml(XML)));
        rejects(() -> c.read("S01E09"));
        rejects(() -> c.read("S06E08"));
        ok(c.importFile(B, xml(XML)) == 1);
        List<Entry> list = c.read(B);
        ok(list.size() == 2 && list.get(0).ms == 1003 && list.get(0).text.equals("早😀"));
        ok(list.get(1).mode == 4 && list.get(1).color == 255 && list.get(1).ms == 2345);
        Collections.reverse(list);
        c.put(A, list, true);
        ok(c.read(A).get(0).ms == 1003 && list.get(0).ms == 2345);
        DmCache.Info old = new DmCache(sv).info(A);
        ok(old.online && old.count == 2 && old.updated > 0 && !c.info(B).online);
        rejects(() -> c.put(A, Collections.emptyList(), false));
        rejects(() -> c.put(A, Arrays.asList(new Entry(-1,1,0,"bad")), false));
        rejects(() -> c.importFile(A, xml("<i/>")));
        rejects(() -> c.importFile(A, xml("<i><d>")));
        rejects(() -> batch(c,A,"01.xml",XML,"dir/第1集.xml",XML));
        rejects(() -> batch(c,A,"01.xml",XML,"02.xml","<i/>"));
        rejects(() -> batch(c,A,"01.xml",XML,"02.xml","<i>"));
        rejects(() -> batch(c,A,"01.xml",XML,"../02.xml",XML));
        rejects(() -> batch(c,A,"S06E08.xml",XML));
        rejects(() -> batch(c,A,"S01E01-S02E01.xml",XML));
        rejects(() -> batch(c,A,"readme.txt","nothing"));
        rejects(() -> batch(c,A,"01.xml",XML,"02.xml",new String(new char[8*1024*1024+1])));
        String[] many = new String[513*2];
        for (int i=0; i<many.length; i+=2) { many[i] = i + ".txt"; many[i+1] = ""; }
        rejects(() -> batch(c,A,many));
        byte[] data = zip("01.xml", XML);
        rejects(() -> c.importFile(A, new ByteArrayInputStream(data,0,data.length-16)));
        for (int i=0; i<data.length-4; i++) {
            if (data[i]==80 && data[i+1]==75 && data[i+2]==1 && data[i+3]==2) {
                data[i+16] ^= 1;
                break;
            }
        }
        rejects(() -> c.importFile(A, new ByteArrayInputStream(data)));
        ok(new DmCache(sv).info(A).updated == old.updated && c.info(A).online && c.read(A).size() == 2);
        ok(sv.list().length == 3);
        c.remove(B);
        ok(c.info(B)==null && c.read(A).size()==2);

        DmCache other = new DmCache(new File(root, "other"), new int[]{12,120});
        ok(batch(other, "S02E01","01.xml", XML, "子目录/第2集.xml", XML,
                "foo S01E012.xml", XML, "s02e120.XML", XML, "readme.txt","ok") == 4);
        ok(other.info("S02E01") != null && other.info("S02E02") != null && other.info("S01E12") != null);
        ok(other.read("S02E120").size()==2 && other.info(A) == null);
        rejects(() -> batch(other,A,"13.xml",XML));
        rejects(() -> batch(other,A,"03.xml",XML,"第3集.xml",XML));
        ok(c.info(A).online && other.info(A) == null);
        int[] counts = new int[99]; counts[98] = 9999;
        DmCache high = new DmCache(new File(root,"high"),counts);
        ok(batch(high,"S99E9999","S99E9999.xml",XML) == 1 && high.read("S99E9999").size()==2);

        File saved = sv.listFiles((d,n)->n.endsWith(".bin"))[0];
        byte[] bytes = Files.readAllBytes(saved.toPath());
        bytes[bytes.length-1] ^= 1;
        Files.write(saved.toPath(), bytes);
        rejects(() -> c.read(A));
        Files.write(saved.toPath(), new byte[0]);
        ok(c.info(A) == null);
        rejects(() -> c.read(A));
        if (args.length != 0) {
            try (InputStream input = new FileInputStream(args[0])) { ok(c.importFile(A, input) == 53); }
            DmCache reopened = new DmCache(sv);
            int total = 0;
            for (int s=1; s<=Timeline.COUNT.length; s++) {
                for (int e=1; e<=Timeline.COUNT[s-1]; e++) {
                    String id = Timeline.id(s,e);
                    List<Entry> all = reopened.read(id);
                    ok(!all.isEmpty() && reopened.info(id).count == all.size() && !reopened.info(id).online);
                    for (int i=1; i<all.size(); i++) ok(all.get(i-1).ms <= all.get(i).ms);
                    total += all.size();
                }
            }
            ok(sv.list().length == 54);
            System.out.println("Verified 53 episodes and " + total + " entries");
        }
    }
    public static void main(String[] args) throws IOException {
        File root = Files.createTempDirectory("dm-tests").toFile();
        try { tests(root,args); System.out.println("PASS " + checks + " checks"); }
        finally { clean(root); }
    }
}

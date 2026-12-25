package me.svepisode.floatdm;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.*;
import me.svepisode.floatdm.DanmuParser.Entry;

/** One private directory per series. Readers see either the whole old batch or the whole new batch. */
final class DmCache {
    private static final Object LOCK = new Object(); // shared by activity and service instances
    private static final int MAGIC = 0x444d4301, MB = 1024 * 1024;
    private static final int MAX_ZIP = 24 * MB, MAX_FILES = 512, MAX_TOTAL = 64 * MB;
    private static final int MAX_XML = 8 * MB, MAX_ROWS = 100000, MAX_CACHE = 16 * MB;
    private static final Pattern ID = Pattern.compile("S([0-9]{2})E([0-9]{2,4})");
    private static final Pattern CODE = Pattern.compile("(?i)S([0-9]{1,2})E([0-9]{1,4})(?![0-9])");
    private static final Pattern NUMBER = Pattern.compile("第\\s*([0-9]{1,4})\\s*集|^([0-9]{1,4})$");
    private static final Pattern DATA = Pattern.compile("dm-[0-9a-zA-Z_-]+\\.bin");
    private final File dir, index;
    private final int[] counts;

    DmCache(File dir) { this(dir, Timeline.COUNT); }
    DmCache(File dir, int[] counts) {
        this.dir = dir;
        index = new File(dir, "index.dm");
        this.counts = counts.clone();
        if (counts.length < 1 || counts.length > 99) throw new IllegalArgumentException("季数应为 1–99");
        for (int n : this.counts)
            if (n < 0 || n > 9999) throw new IllegalArgumentException("每季最多 9999 集");
    }

    static final class Info {
        final int count;
        final boolean online;
        final long updated;
        private final File file;
        private final int bytes;
        private final long crc;
        private Info(File file, int count, boolean online, long updated, int bytes, long crc) {
            this.file = file; this.count = count; this.online = online;
            this.updated = updated; this.bytes = bytes; this.crc = crc;
        }
    }

    private void ensureDir() throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory())
            throw new IOException("无法创建弹幕目录");
    }

    private String episode(int s, int e) throws IOException {
        if (s < 1 || s > counts.length || e < 1 || e > counts[s-1])
            throw new IOException("集数超出当前剧集范围：" + Timeline.id(s, e));
        return Timeline.id(s, e);
    }

    private int season(String id) throws IOException {
        Matcher m = ID.matcher(id == null ? "" : id);
        if (!m.matches()) throw new IOException("无效的分集编号");
        int s = Integer.parseInt(m.group(1));
        if (!id.equals(episode(s, Integer.parseInt(m.group(2))))) throw new IOException("无效的分集编号");
        return s;
    }

    // Only random data file names created locally are ever resolved against the cache directory.
    private Map<String,Info> load() throws IOException {
        Map<String,Info> result = new LinkedHashMap<>();
        if (!index.exists()) return result;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(index)))) {
            if (in.readInt() != MAGIC) throw new IOException("弹幕索引版本错误");
            int size = in.readInt();
            if (size < 0 || size > 99 * 9999) throw new IOException("弹幕索引大小异常");
            for (int i=0; i<size; i++) {
                String id = in.readUTF(), name = in.readUTF();
                if (!ID.matcher(id).matches() || !DATA.matcher(name).matches() || result.containsKey(id))
                    throw new IOException("弹幕索引无效");
                Info item = new Info(new File(dir, name), in.readInt(), in.readBoolean(), in.readLong(),
                        in.readInt(), in.readLong());
                if (item.count < 1 || item.count > MAX_ROWS || item.bytes < item.count * 12 || item.bytes > MAX_CACHE)
                    throw new IOException("弹幕缓存大小异常");
                result.put(id, item);
            }
            if (in.read() != -1) throw new IOException("弹幕索引损坏");
        }
        return result;
    }

    // Publish a batch by replacing only the index. Nothing points to a staged file before this move.
    private void commit(Map<String,Info> changes, String removal) throws IOException {
        synchronized (LOCK) {
            Map<String,Info> next = load();
            List<File> obsolete = new ArrayList<>();
            if (removal != null) {
                Info old = next.remove(removal);
                if (old == null) return;
                obsolete.add(old.file);
            }
            for (Map.Entry<String,Info> change : changes.entrySet()) {
                Info old = next.put(change.getKey(), change.getValue());
                if (old != null) obsolete.add(old.file);
            }
            File tmp = File.createTempFile("index-", ".tmp", dir);
            try {
                try (FileOutputStream fos = new FileOutputStream(tmp);
                     DataOutputStream out = new DataOutputStream(new BufferedOutputStream(fos))) {
                    out.writeInt(MAGIC);
                    out.writeInt(next.size());
                    for (Map.Entry<String,Info> item : next.entrySet()) {
                        Info info = item.getValue();
                        out.writeUTF(item.getKey()); out.writeUTF(info.file.getName());
                        out.writeInt(info.count); out.writeBoolean(info.online); out.writeLong(info.updated);
                        out.writeInt(info.bytes); out.writeLong(info.crc);
                    }
                    out.flush();
                    fos.getFD().sync();
                }
                Files.move(tmp.toPath(), index.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                changes.clear(); // now owned by the live index
            } finally {
                tmp.delete();
            }
            for (File old : obsolete) old.delete();
        }
    }

    private static void validate(Entry e) throws IOException {
        if (e == null || e.ms < 0 || (e.mode != 1 && e.mode != 4 && e.mode != 5)
                || (e.color & ~0xffffff) != 0 || e.text == null || e.text.length() > 1024 || e.text.trim().isEmpty())
            throw new IOException("弹幕内容无效");
    }

    private Info stage(List<Entry> entries, boolean online) throws IOException {
        if (entries == null || entries.isEmpty() || entries.size() > MAX_ROWS)
            throw new IOException("没有可用弹幕，或弹幕条数过多");
        List<Entry> sorted = new ArrayList<>(entries);
        for (Entry e : sorted) validate(e);
        sorted.sort((a,b) -> Integer.compare(a.ms, b.ms));
        File file = File.createTempFile("dm-", ".bin", dir);
        CRC32 crc = new CRC32();
        boolean complete = false;
        try {
            try (FileOutputStream fos = new FileOutputStream(file);
                 DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new CheckedOutputStream(fos, crc)))) {
                for (Entry e : sorted) {
                    out.writeInt(e.ms); out.writeByte(e.mode); out.writeInt(e.color); out.writeUTF(e.text);
                    if (out.size() > MAX_CACHE) throw new IOException("单集弹幕过大");
                }
                out.flush();
                fos.getFD().sync();
            }
            complete = true;
            return new Info(file, sorted.size(), online, System.currentTimeMillis(), (int)file.length(), crc.getValue());
        } finally {
            if (!complete) file.delete();
        }
    }

    synchronized void put(String id, List<Entry> entries, boolean online) throws IOException {
        season(id);
        ensureDir();
        Map<String,Info> pending = new HashMap<>();
        try {
            pending.put(id, stage(entries, online));
            commit(pending, null);
        } finally {
            for (Info item : pending.values()) item.file.delete();
        }
    }

    synchronized List<Entry> read(String id) throws IOException {
        season(id);
        synchronized (LOCK) {
            Info item = load().get(id);
            if (item == null) return Collections.emptyList();
            if (item.file.length() != item.bytes) throw new IOException("弹幕缓存不完整");
            CRC32 crc = new CRC32();
            List<Entry> result = new ArrayList<>(item.count);
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                    new CheckedInputStream(new FileInputStream(item.file), crc)))) {
                int last = -1;
                for (int i=0; i<item.count; i++) {
                    Entry e = new Entry(in.readInt(), in.readUnsignedByte(), in.readInt(), in.readUTF());
                    validate(e);
                    if (e.ms < last) throw new IOException("弹幕时间顺序异常");
                    last = e.ms;
                    result.add(e);
                }
                if (in.read() != -1 || crc.getValue() != item.crc) throw new IOException("弹幕缓存校验失败");
            }
            return result;
        }
    }

    synchronized Info info(String id) {
        synchronized (LOCK) {
            try {
                season(id);
                Info item = load().get(id);
                return item != null && item.file.length() == item.bytes ? item : null;
            } catch (IOException e) { return null; }
        }
    }

    synchronized void remove(String id) throws IOException {
        season(id);
        commit(new HashMap<>(), id);
    }

    private String fromName(String name, int selectedSeason) throws IOException {
        if (name.startsWith("/") || name.contains("\\") || name.contains(":") ||
                name.indexOf(0) >= 0 || ("/" + name + "/").contains("/../"))
            throw new IOException("ZIP 文件名含无效路径");
        String base = name.substring(name.lastIndexOf('/') + 1);
        if (name.startsWith("__MACOSX/") || base.startsWith("._") ||
                !base.toLowerCase(Locale.ROOT).endsWith(".xml")) return null;
        base = base.substring(0, base.length() - 4).trim();
        Matcher m = CODE.matcher(base);
        if (m.find()) {
            String id = episode(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            if (m.find()) throw new IOException("同一文件含多个分集编号");
            return id;
        }
        m = NUMBER.matcher(base);
        if (!m.find()) return null;
        String id = episode(selectedSeason, Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2)));
        if (m.find()) throw new IOException("同一文件含多个集数");
        return id;
    }

    // Verify actual lengths as well as declared sizes. Never trust a compressed file's size metadata.
    private static final class Member extends CheckedInputStream {
        private long remaining;
        Member(InputStream input, long bytes) { super(input, new CRC32()); remaining = bytes; }
        @Override public int read(byte[] buf, int off, int len) throws IOException {
            int n = super.read(buf, off, (int)Math.min(len, remaining + 1));
            if (n > remaining || (n == -1 && remaining != 0)) throw new IOException("ZIP 文件长度不符");
            if (n > 0) remaining -= n;
            return n;
        }
        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
        }
    }

    /** The caller owns input. A ZipFile checks for a central directory even if the last XML ends cleanly. */
    synchronized int importFile(String selectedId, InputStream input) throws IOException {
        int s = season(selectedId);
        BufferedInputStream in = new BufferedInputStream(input);
        in.mark(2);
        boolean zip = in.read() == 'P' && in.read() == 'K';
        in.reset();
        if (!zip) {
            put(selectedId, DanmuParser.xml(in), false);
            return 1;
        }
        ensureDir();
        File archive = File.createTempFile("import-", ".zip", dir);
        Map<String,Info> pending = new LinkedHashMap<>();
        try {
            try (OutputStream out = new FileOutputStream(archive)) {
                byte[] buf = new byte[16384];
                int n, left = MAX_ZIP;
                while ((n = in.read(buf)) != -1) {
                    if (n == 0 || (left -= n) < 0) throw new IOException("ZIP 文件超过 24 MB");
                    out.write(buf, 0, n);
                }
            }
            try (ZipFile z = new ZipFile(archive)) {
                if (z.size() > MAX_FILES) throw new IOException("ZIP 文件数超过 512");
                long left = MAX_TOTAL;
                Enumeration<? extends ZipEntry> files = z.entries();
                while (files.hasMoreElements()) {
                    ZipEntry f = files.nextElement();
                    if (f.getSize() < 0 || f.getSize() > MAX_XML || (left -= f.getSize()) < 0)
                        throw new IOException("ZIP 解压大小超限，单个文件 8 MB，合计 64 MB");
                    String id = fromName(f.getName(), s);
                    if (id == null) continue;
                    if (pending.containsKey(id)) throw new IOException("ZIP 内有重复分集：" + id);
                    List<Entry> entries;
                    try (Member src = new Member(z.getInputStream(f), f.getSize())) {
                        entries = DanmuParser.xml(src);
                        if (src.getChecksum().getValue() != f.getCrc()) throw new IOException("ZIP 文件校验失败：" + id);
                    }
                    pending.put(id, stage(entries, false));
                }
            } catch (IllegalArgumentException ex) {
                throw new IOException("ZIP 文件名或格式无效", ex);
            }
            int count = pending.size();
            if (count == 0) throw new IOException("ZIP 中没有可识别的分集 XML");
            commit(pending, null);
            return count;
        } finally {
            archive.delete();
            for (Info item : pending.values()) item.file.delete();
        }
    }
}

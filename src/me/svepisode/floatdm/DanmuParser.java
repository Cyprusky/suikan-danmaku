package me.svepisode.floatdm;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Parses one already decompressed response. The caller retains ownership of the stream. */
public final class DanmuParser {
    private DanmuParser() {}
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_ENTRIES = 50000, MAX_TEXT = 1024;

    public static final class Entry {
        public final int ms, mode, color;
        public final String text;
        Entry(int ms, int mode, int color, String text) {
            this.ms = ms;
            this.mode = mode;
            this.color = color;
            this.text = text;
        }
    }

    private static byte[] bounded(InputStream input) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = input.read(buf, 0, Math.min(buf.length, MAX_BYTES + 1 - data.size()))) != -1) {
            if (n == 0 || n > MAX_BYTES - data.size()) throw new IOException("Invalid or oversized comment stream");
            data.write(buf, 0, n);
        }
        return data.toByteArray();
    }

    private static void add(List<Entry> out, long ms, long mode, long rgb, String raw) {
        if (ms < 0 || ms > Integer.MAX_VALUE || (mode != 1 && mode != 4 && mode != 5)
                || raw == null || raw.length() > MAX_TEXT) return;
        StringBuilder text = new StringBuilder(raw.length());
        boolean visible = false;
        for (int i = 0; i < raw.length();) {
            int cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            int type = Character.getType(cp);
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                if (text.length() > 0 && text.charAt(text.length()-1) != ' ') text.append(' ');
            } else if (type != Character.FORMAT && type != Character.CONTROL
                    && cp != 0x2800 && cp != 0x3164 && cp != 0xffa0) {
                text.appendCodePoint(cp);
                if (type != Character.NON_SPACING_MARK && type != Character.ENCLOSING_MARK
                        && type != Character.COMBINING_SPACING_MARK) visible = true;
            }
        }
        if (visible) out.add(new Entry((int)ms, (int)mode, (int)rgb & 0xffffff, text.toString().trim()));
    }

    public static List<Entry> xml(InputStream input) throws IOException {
        // Inspect precisely the same decoded characters the SAX reader will see, including
        // on Android XML implementations without the disallow-doctype-decl feature.
        String data = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bounded(input))).toString();
        if (data.contains("<!DOCTYPE") || data.contains("<!ENTITY") || data.indexOf(0) >= 0)
            throw new IOException("DTD and entity declarations are not allowed");
        Sax handler = new Sax();
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setValidating(false);
            factory.setNamespaceAware(false);
            StringReader chars = new StringReader(data);
            if (data.startsWith("\ufeff")) chars.skip(1);
            factory.newSAXParser().parse(new InputSource(chars), handler);
        } catch (SAXException | ParserConfigurationException e) {
            throw new IOException("Invalid comment XML", e);
        }
        handler.out.sort((a,b) -> Integer.compare(a.ms,b.ms));
        return handler.out;
    }

    private static final class Sax extends DefaultHandler {
        final List<Entry> out = new ArrayList<>();
        final StringBuilder raw = new StringBuilder();
        int depth, count;
        String p;
        @Override public InputSource resolveEntity(String publicId, String systemId) throws SAXException {
            throw new SAXException("External entity blocked");
        }
        @Override public void startElement(String uri, String local, String name, Attributes attrs) throws SAXException {
            if (++depth > 16 || (depth == 1 && !"i".equals(name))) throw new SAXException("Unexpected XML");
            p = null;
            if (depth == 2 && "d".equals(name)) {
                if (++count > MAX_ENTRIES) throw new SAXException("Too many comments");
                p = attrs.getValue("p");
                raw.setLength(0);
            }
        }
        @Override public void characters(char[] chars, int offset, int length) {
            if (p == null) return;
            if (length > MAX_TEXT - raw.length()) p = null;
            else raw.append(chars, offset, length);
        }
        @Override public void endElement(String uri, String local, String name) {
            if (depth-- != 2 || p == null || p.length() > 512) return;
            String[] fields = p.split(",", 5);
            p = null;
            if (fields.length < 4) return;
            try {
                double seconds = Double.parseDouble(fields[0].trim());
                if (!(seconds >= 0 && seconds <= Integer.MAX_VALUE / 1000.0)) return;
                add(out, Math.round(seconds * 1000.0), Integer.parseInt(fields[1].trim()),
                        Long.parseLong(fields[3].trim()), raw.toString());
            } catch (NumberFormatException ignored) { /* A malformed p only invalidates this row. */ }
        }
    }

    /** DmSegMobileReply.elems = 1. Skip every non-display field without decoding it. */
    public static List<Entry> segment(InputStream input) throws IOException {
        byte[] data = bounded(input);
        Cursor root = new Cursor(data, 0, data.length);
        List<Entry> out = new ArrayList<>();
        int count = 0;
        while (root.pos < root.end) {
            int tag = root.tag();
            if (tag != 10) { root.skip(tag); continue; }
            if (++count > MAX_ENTRIES) throw new IOException("Too many comments");
            int n = root.size();
            Cursor row = new Cursor(data, root.pos, root.pos+n);
            root.pos += n;
            long ms = 0, mode = 0, color = 0;
            String text = null;
            while (row.pos < row.end) {
                int key = row.tag();
                switch (key) {
                    case 16: ms = row.varint(); break;       // 2: progress (milliseconds)
                    case 24: mode = row.varint(); break;     // 3: mode
                    case 40: color = row.varint(); break;    // 5: RGB
                    case 58:                                 // 7: content
                        int len = row.size();
                        text = len > 4*MAX_TEXT ? null : StandardCharsets.UTF_8.newDecoder()
                                .decode(ByteBuffer.wrap(data, row.pos, len)).toString();
                        row.pos += len;
                        break;
                    default: row.skip(key);
                }
            }
            add(out, ms, mode, color, text);
        }
        out.sort((a,b) -> Integer.compare(a.ms,b.ms));
        return out;
    }

    private static final class Cursor {
        final byte[] bytes;
        final int end;
        int pos;
        Cursor(byte[] bytes, int pos, int end) { this.bytes=bytes; this.pos=pos; this.end=end; }
        long varint() throws IOException {
            long v = 0;
            for (int shift=0; shift<=63; shift+=7) {
                if (pos >= end) throw new EOFException("Truncated varint");
                int b = bytes[pos++] & 255;
                if (shift == 63 && b > 1) throw new IOException("Varint overflow");
                v |= ((long)(b & 127)) << shift;
                if (b < 128) return v;
            }
            throw new IOException("Invalid varint");
        }
        int tag() throws IOException {
            long v = varint();
            if (v < 8 || v > 0xffffffffL) throw new IOException("Invalid protobuf key");
            return (int)v;
        }
        int size() throws IOException {
            long len = varint();
            if (len < 0 || len > end-pos) throw new EOFException("Invalid protobuf length");
            return (int)len;
        }
        void skip(int key) throws IOException {
            int n;
            switch (key & 7) {
                case 0: varint(); return;
                case 1: n=8; break;
                case 2: n=size(); break;
                case 5: n=4; break;
                default: throw new IOException("Unsupported wire type");
            }
            if (n > end-pos) throw new EOFException("Truncated protobuf");
            pos += n;
        }
    }
}

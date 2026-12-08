package data;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * A small library-free PDF text extractor used before the AI summarises lecture slides.
 * It reads the PDF's objects (including compressed object streams), follows each page's
 * font resources to the font's ToUnicode map, and collects the text shown by Tj / TJ.
 * Works for normally exported slides (PowerPoint, Word, LibreOffice, Google Slides).
 * Scanned / image-only PDFs have no text, so extract() then returns an empty string.
 */
public class PdfText {
    private static final int MAX_CHARS = 8000;     // enough text for the AI prompt

    /** Text -> code table of one font (from its /ToUnicode stream). */
    private static class CMap {
        String[] map = new String[65536];
        int width = 2;                              // bytes per character code
    }

    private byte[] data;
    private String raw;
    private int max = 0;
    private String[] body;                          // object number -> dictionary / body text
    private String[] stream;                        // object number -> decoded stream text
    private CMap[] cmaps;
    private boolean[] cmapDone;

    /** Returns the readable text of the PDF (up to ~8000 characters), or "" if it has none. */
    public static String extract(File file) throws IOException {
        return new PdfText().run(file);
    }

    private String run(File file) throws IOException {
        data = Files.readAllBytes(file.toPath());
        if (data.length < 8 || data[0] != '%' || data[1] != 'P' || data[2] != 'D' || data[3] != 'F') {
            throw new IOException("This file is not a PDF.");
        }
        raw = new String(data, StandardCharsets.ISO_8859_1);
        readObjects();
        StringBuilder out = new StringBuilder();
        for (int n = 0; n <= max && out.length() < MAX_CHARS * 3; n++) {
            if (body[n] != null && isPage(body[n])) {
                try {
                    readPage(n, out);
                } catch (RuntimeException e) {
                    // skip a page we cannot read
                }
            }
        }
        if (tidy(out.toString()).isEmpty()) {              // fallback: any stream that contains text operators
            out.setLength(0);
            for (int n = 0; n <= max && out.length() < MAX_CHARS * 3; n++) {
                if (stream[n] != null && stream[n].contains("BT") && stream[n].contains("ET")) {
                    try {
                        parseContent(stream[n], new String[0], new int[0], out);
                    } catch (RuntimeException e) {
                        // ignore
                    }
                    out.append('\n');
                }
            }
        }
        return tidy(out.toString());
    }

    // ------------------------------------------------------------------ objects
    private static final Pattern OBJ = Pattern.compile("(\\d+)\\s+(\\d+)\\s+obj\\b");

    private void readObjects() throws IOException {
        Matcher m = OBJ.matcher(raw);
        while (m.find()) max = Math.max(max, Integer.parseInt(m.group(1)));
        if (max > 2_000_000) throw new IOException("This PDF is too large to read.");
        body = new String[max + 1];
        stream = new String[max + 1];
        cmaps = new CMap[max + 1];
        cmapDone = new boolean[max + 1];

        m = OBJ.matcher(raw);
        while (m.find()) {
            int num = Integer.parseInt(m.group(1));
            int bodyStart = m.end();
            int end = raw.indexOf("endobj", bodyStart);
            if (end < 0) end = raw.length();
            String b = raw.substring(bodyStart, end);
            int s = b.indexOf("stream");
            if (s < 0) {
                body[num] = b;
                continue;
            }
            String dict = b.substring(0, s);
            body[num] = dict;
            if (dict.contains("/Image")) continue;
            int from = s + 6;
            if (from < b.length() && b.charAt(from) == '\r') from++;
            if (from < b.length() && b.charAt(from) == '\n') from++;
            int to = b.indexOf("endstream", from);
            if (to < 0) to = b.length();
            if (to - from > 8_000_000 || to < from) continue;
            byte[] bytes = decodeStream(Arrays.copyOfRange(data, bodyStart + from, bodyStart + to), dict);
            if (bytes != null) stream[num] = new String(bytes, StandardCharsets.ISO_8859_1);
        }
        // objects stored inside object streams (PDF 1.5+)
        for (int n = 0; n <= max; n++) {
            if (body[n] != null && stream[n] != null && body[n].contains("/ObjStm")) expandObjStm(n);
        }
    }

    private void expandObjStm(int n) {
        Matcher mn = Pattern.compile("/N\\s+(\\d+)").matcher(body[n]);
        Matcher mf = Pattern.compile("/First\\s+(\\d+)").matcher(body[n]);
        if (!mn.find() || !mf.find()) return;
        int count = Integer.parseInt(mn.group(1)), first = Integer.parseInt(mf.group(1));
        String c = stream[n];
        if (first > c.length()) return;
        String[] head = c.substring(0, first).trim().split("\\s+");
        for (int k = 0; k < count && 2 * k + 1 < head.length; k++) {
            int num = Integer.parseInt(head[2 * k]);
            int off = first + Integer.parseInt(head[2 * k + 1]);
            int end = (k + 1 < count && 2 * k + 3 < head.length) ? first + Integer.parseInt(head[2 * k + 3]) : c.length();
            if (num <= max && off <= end && end <= c.length() && body[num] == null) body[num] = c.substring(off, end);
        }
    }

    // ------------------------------------------------------------------ stream filters
    private static byte[] decodeStream(byte[] in, String dict) {
        Matcher f = Pattern.compile("/Filter\\s*(\\[[^\\]]*\\]|/[A-Za-z0-9]+)").matcher(dict);
        if (!f.find()) return in;
        Matcher names = Pattern.compile("/([A-Za-z0-9]+)").matcher(f.group(1));
        byte[] cur = in;
        while (names.find() && cur != null) {
            String name = names.group(1);
            if (name.equals("FlateDecode") || name.equals("Fl")) cur = inflate(cur);
            else if (name.equals("ASCII85Decode") || name.equals("A85")) cur = ascii85(cur);
            else if (name.equals("ASCIIHexDecode") || name.equals("AHx")) cur = asciiHex(cur);
            else return null;                       // images / unsupported filters
        }
        return cur;
    }

    private static byte[] inflate(byte[] in) {
        Inflater inf = new Inflater();
        inf.setInput(in);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        try {
            while (!inf.finished()) {
                int k = inf.inflate(buf);
                if (k == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                bos.write(buf, 0, k);
            }
        } catch (DataFormatException e) {
            if (bos.size() == 0) return null;
        } finally {
            inf.end();
        }
        return bos.toByteArray();
    }

    private static byte[] ascii85(byte[] in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long tuple = 0;
        int count = 0;
        int i = 0;
        if (in.length > 1 && in[0] == '<' && in[1] == '~') i = 2;
        for (; i < in.length; i++) {
            int c = in[i] & 0xff;
            if (c == '~') break;
            if (Character.isWhitespace(c)) continue;
            if (c == 'z' && count == 0) { out.write(0); out.write(0); out.write(0); out.write(0); continue; }
            if (c < '!' || c > 'u') continue;
            tuple = tuple * 85 + (c - '!');
            if (++count == 5) {
                for (int s = 24; s >= 0; s -= 8) out.write((int) (tuple >> s) & 0xff);
                tuple = 0;
                count = 0;
            }
        }
        if (count > 1) {
            for (int k = count; k < 5; k++) tuple = tuple * 85 + 84;
            for (int k = 0, s = 24; k < count - 1; k++, s -= 8) out.write((int) (tuple >> s) & 0xff);
        }
        return out.toByteArray();
    }

    private static byte[] asciiHex(byte[] in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int hi = -1;
        for (int i = 0; i < in.length; i++) {
            if (in[i] == '>') break;
            int d = Character.digit((char) in[i], 16);
            if (d < 0) continue;
            if (hi < 0) hi = d; else { out.write(hi * 16 + d); hi = -1; }
        }
        if (hi >= 0) out.write(hi * 16);
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ pages & fonts
    private static final Pattern PAGE = Pattern.compile("/Type\\s*/Page(?![A-Za-z])");

    private boolean isPage(String b) { return PAGE.matcher(b).find(); }

    private void readPage(int pageObj, StringBuilder out) {
        String b = body[pageObj];
        // font name -> font object
        String res = dictAfter(b, "/Resources", 0);
        String fonts = res == null ? null : dictAfter(res, "/Font", 99);
        String[] names = new String[0];
        int[] objs = new int[0];
        if (fonts != null) {
            Matcher fm = Pattern.compile("/([^\\s/<>\\[\\]()]+)\\s+(\\d+)\\s+\\d+\\s+R").matcher(fonts);
            while (fm.find()) {
                names = Arrays.copyOf(names, names.length + 1);
                objs = Arrays.copyOf(objs, objs.length + 1);
                names[names.length - 1] = fm.group(1);
                objs[objs.length - 1] = Integer.parseInt(fm.group(2));
            }
        }
        // content streams of the page
        Matcher cm = Pattern.compile("/Contents\\s*(\\[[^\\]]*\\]|\\d+\\s+\\d+\\s+R)").matcher(b);
        if (!cm.find()) return;
        StringBuilder content = new StringBuilder();
        Matcher refs = Pattern.compile("(\\d+)\\s+\\d+\\s+R").matcher(cm.group(1));
        while (refs.find()) {
            int r = Integer.parseInt(refs.group(1));
            if (r <= max && stream[r] != null) content.append(stream[r]).append('\n');
        }
        parseContent(content.toString(), names, objs, out);
        out.append('\n');
    }

    /** Finds the dictionary text that follows a key (inline << >> or a reference); follows /Parent for inherited keys. */
    private String dictAfter(String b, String key, int depth) {
        int idx = b.indexOf(key);
        if (idx < 0) {
            if (depth < 8) {
                Matcher p = Pattern.compile("/Parent\\s+(\\d+)\\s+\\d+\\s+R").matcher(b);
                if (p.find()) {
                    int n = Integer.parseInt(p.group(1));
                    if (n <= max && body[n] != null) return dictAfter(body[n], key, depth + 1);
                }
            }
            return null;
        }
        int i = idx + key.length();
        while (i < b.length() && Character.isWhitespace(b.charAt(i))) i++;
        if (b.startsWith("<<", i)) {
            int d = 0, j = i;
            while (j < b.length() - 1) {
                if (b.startsWith("<<", j)) { d++; j += 2; }
                else if (b.startsWith(">>", j)) { d--; j += 2; if (d == 0) break; }
                else j++;
            }
            return b.substring(i, Math.min(j, b.length()));
        }
        Matcher r = Pattern.compile("(\\d+)\\s+\\d+\\s+R").matcher(b);
        if (r.find(i) && r.start() == i) {
            int n = Integer.parseInt(r.group(1));
            if (n <= max) return body[n];
        }
        return null;
    }

    private CMap cmapOf(int fontObj) {
        if (fontObj < 0 || fontObj > max) return null;
        if (cmapDone[fontObj]) return cmaps[fontObj];
        cmapDone[fontObj] = true;
        if (body[fontObj] != null) {
            Matcher m = Pattern.compile("/ToUnicode\\s+(\\d+)\\s+\\d+\\s+R").matcher(body[fontObj]);
            if (m.find()) {
                int r = Integer.parseInt(m.group(1));
                if (r <= max && stream[r] != null) {
                    CMap c = new CMap();
                    readCMap(stream[r], c);
                    cmaps[fontObj] = c;
                }
            }
        }
        return cmaps[fontObj];
    }

    // ------------------------------------------------------------------ ToUnicode
    private static final Pattern BF_CHAR = Pattern.compile("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>");
    private static final Pattern BF_RANGE = Pattern.compile(
            "<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*(<([0-9A-Fa-f]+)>|\\[([^\\]]*)\\])");

    private static void readCMap(String c, CMap cm) {
        Matcher cs = Pattern.compile("begincodespacerange\\s*<([0-9A-Fa-f]+)>").matcher(c);
        if (cs.find()) cm.width = Math.max(1, Math.min(2, cs.group(1).length() / 2));
        int p = 0;
        while ((p = c.indexOf("beginbfchar", p)) >= 0) {
            int e = c.indexOf("endbfchar", p);
            if (e < 0) break;
            Matcher m = BF_CHAR.matcher(c.substring(p, e));
            while (m.find()) put(cm, Integer.parseInt(m.group(1), 16), hexToText(m.group(2)));
            p = e;
        }
        p = 0;
        while ((p = c.indexOf("beginbfrange", p)) >= 0) {
            int e = c.indexOf("endbfrange", p);
            if (e < 0) break;
            Matcher m = BF_RANGE.matcher(c.substring(p, e));
            while (m.find()) {
                int lo = Integer.parseInt(m.group(1), 16), hi = Integer.parseInt(m.group(2), 16);
                if (m.group(4) != null) {
                    String first = hexToText(m.group(4));
                    for (int code = lo; code <= hi && code < 65536 && first.length() > 0; code++) {
                        put(cm, code, first.substring(0, first.length() - 1)
                                + (char) (first.charAt(first.length() - 1) + (code - lo)));
                    }
                } else {
                    Matcher items = Pattern.compile("<([0-9A-Fa-f]+)>").matcher(m.group(5));
                    int code = lo;
                    while (items.find() && code <= hi) put(cm, code++, hexToText(items.group(1)));
                }
            }
            p = e;
        }
    }

    private static void put(CMap cm, int code, String text) {
        if (code >= 0 && code < cm.map.length) cm.map[code] = text;
    }

    private static String hexToText(String hex) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 4 <= hex.length(); i += 4) sb.append((char) Integer.parseInt(hex.substring(i, i + 4), 16));
        return sb.toString();
    }

    // ------------------------------------------------------------------ content stream
    private void parseContent(String c, String[] fontNames, int[] fontObjs, StringBuilder out) {
        int i = 0, n = c.length();
        StringBuilder arr = null;       // inside [ ... ]
        String last = null;             // last string / array text seen
        String lastName = null;         // last /Name token
        CMap cm = null;                 // map of the current font
        while (i < n) {
            char ch = c.charAt(i);
            if (ch == '(') {
                int[] end = new int[1];
                String s = decode(readLiteral(c, i, end), cm);
                i = end[0];
                if (arr != null) arr.append(s); else last = s;
            } else if (ch == '<' && i + 1 < n && c.charAt(i + 1) != '<') {
                int e = c.indexOf('>', i);
                if (e < 0) break;
                String s = decode(hexBytes(c.substring(i + 1, e)), cm);
                i = e + 1;
                if (arr != null) arr.append(s); else last = s;
            } else if (ch == '<' || ch == '>' || ch == '{' || ch == '}' || ch == ')') {
                i++;
            } else if (ch == '[') {
                arr = new StringBuilder();
                i++;
            } else if (ch == ']') {
                if (arr != null) { last = arr.toString(); arr = null; }
                i++;
            } else if (ch == '%') {
                while (i < n && c.charAt(i) != '\n' && c.charAt(i) != '\r') i++;
            } else if (ch == '/') {
                int s = ++i;
                while (i < n && !isDelimiter(c.charAt(i))) i++;
                lastName = c.substring(s, i);
            } else if (Character.isWhitespace(ch)) {
                i++;
            } else {
                int s = i;
                while (i < n && !isDelimiter(c.charAt(i))) i++;
                String w = c.substring(s, i);
                if (arr != null) {
                    try {
                        if (Double.parseDouble(w) < -200) arr.append(' ');
                    } catch (NumberFormatException e) { /* not a number */ }
                } else if (w.equals("Tf")) {
                    cm = null;
                    for (int k = 0; k < fontNames.length; k++) {
                        if (fontNames[k].equals(lastName)) { cm = cmapOf(fontObjs[k]); break; }
                    }
                } else if ((w.equals("Tj") || w.equals("TJ")) && last != null) {
                    out.append(last);
                    last = null;
                } else if ((w.equals("'") || w.equals("\"")) && last != null) {
                    out.append('\n').append(last);
                    last = null;
                } else if (w.equals("T*") || w.equals("ET")) {
                    out.append('\n');
                } else if (w.equals("Td") || w.equals("TD") || w.equals("Tm")) {
                    int len = out.length();
                    if (len > 0 && out.charAt(len - 1) != ' ' && out.charAt(len - 1) != '\n') out.append(' ');
                }
            }
        }
    }

    private static boolean isDelimiter(char c) {
        return Character.isWhitespace(c) || "()<>[]{}/%".indexOf(c) >= 0;
    }

    /** Reads a (...) string with nesting and escapes; end[0] receives the index after it. Chars are raw bytes. */
    private static String readLiteral(String c, int start, int[] end) {
        StringBuilder sb = new StringBuilder();
        int depth = 1, i = start + 1, n = c.length();
        while (i < n && depth > 0) {
            char ch = c.charAt(i);
            if (ch == '\\' && i + 1 < n) {
                char nx = c.charAt(i + 1);
                if (nx == 'n') sb.append('\n');
                else if (nx == 'r') sb.append('\r');
                else if (nx == 't') sb.append('\t');
                else if (nx >= '0' && nx <= '7') {
                    int j = i + 1, v = 0, k = 0;
                    while (j < n && k < 3 && c.charAt(j) >= '0' && c.charAt(j) <= '7') { v = v * 8 + (c.charAt(j) - '0'); j++; k++; }
                    sb.append((char) (v & 0xff));
                    i = j;
                    continue;
                } else if (nx != '\n' && nx != '\r') sb.append(nx);
                i += 2;
                continue;
            }
            if (ch == '(') depth++;
            else if (ch == ')') { depth--; if (depth == 0) { i++; break; } }
            sb.append(ch);
            i++;
        }
        end[0] = i;
        return sb.toString();
    }

    private static String hexBytes(String hex) {
        StringBuilder h = new StringBuilder();
        for (int i = 0; i < hex.length(); i++) if (Character.digit(hex.charAt(i), 16) >= 0) h.append(hex.charAt(i));
        if (h.length() % 2 == 1) h.append('0');
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < h.length(); i += 2) sb.append((char) Integer.parseInt(h.substring(i, i + 2), 16));
        return sb.toString();
    }

    /** Turns raw string bytes into text using the current font's ToUnicode map (if it has one). */
    private static String decode(String bytes, CMap cm) {
        if (cm == null) return printable(bytes);
        StringBuilder sb = new StringBuilder();
        if (cm.width == 1) {
            for (int i = 0; i < bytes.length(); i++) {
                char c = bytes.charAt(i);
                String t = cm.map[c & 0xff];
                if (t != null) sb.append(t);
                else if (c >= 32 && c < 127) sb.append(c);
            }
        } else {
            for (int i = 0; i + 1 < bytes.length(); i += 2) {
                String t = cm.map[((bytes.charAt(i) & 0xff) << 8) | (bytes.charAt(i + 1) & 0xff)];
                if (t != null) sb.append(t);
            }
            if (sb.length() == 0) return printable(bytes);
        }
        return printable(sb.toString());
    }

    private static String printable(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' || c == '\t' || (c >= 32 && c != 127 && !(c >= 128 && c < 160))) sb.append(c);
        }
        return sb.toString();
    }

    /** Collapses blanks, rejects unreadable output and limits the length. */
    private static String tidy(String s) {
        String t = s.replaceAll("[ \\t]+", " ").replaceAll(" ?\\n ?", "\n").replaceAll("\\n{3,}", "\n\n").trim();
        int good = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetterOrDigit(c) || c == ' ' || c == '\n' || ".,;:-()%+=/'\"?!^".indexOf(c) >= 0) good++;
        }
        if (t.length() == 0 || good * 100 / t.length() < 70) return "";
        return t.length() > MAX_CHARS ? t.substring(0, MAX_CHARS) : t;
    }
}

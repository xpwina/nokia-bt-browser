package nokia.browser;

import java.util.Vector;

/**
 * 解析安卓端传来的 mini-HTML (仅 4 种标签):
 *   <title>标题</title>
 *   <a href="...">链接文字</a>
 *   <img src="...">
 *   <t>文本行</t>
 */
public class MiniHtmlParser {

    public static final int T_TITLE = 0;
    public static final int T_LINK  = 1;
    public static final int T_IMG   = 2;
    public static final int T_TEXT  = 3;

    public static final class Elem {
        public int type;
        public String text;  // LINK/TITLE/TEXT 文字
        public String url;   // LINK/IMG 网址
        Elem(int t) { type = t; }
    }

    public static Vector parse(String doc) {
        Vector v = new Vector();
        if (doc == null) return v;
        int i = 0, n = doc.length();
        while (i < n) {
            int lt = doc.indexOf('<', i);
            if (lt < 0) {
                addText(v, unescape(doc.substring(i)));
                break;
            }
            if (lt > i) addText(v, unescape(doc.substring(i, lt)));
            int gt = findTagEnd(doc, lt);
            if (gt < 0) break;
            String inner = doc.substring(lt + 1, gt);
            String name = tagName(inner);

            if (name.equals("a")) {
                String href = attr(inner, "href");
                int end = indexOfIC(doc, "</a", gt + 1);
                String txt = "";
                if (end > gt) txt = clean(unescape(stripTags(doc.substring(gt + 1, end))));
                if (txt.length() > 0 && href.length() > 0) {
                    Elem e = new Elem(T_LINK);
                    e.text = txt;
                    e.url = unescape(href);
                    v.addElement(e);
                }
                i = end >= 0 ? skipToTagEnd(doc, end) : gt + 1;
            } else if (name.equals("img")) {
                String src = attr(inner, "src");
                if (src.length() > 0) {
                    Elem e = new Elem(T_IMG);
                    e.url = unescape(src);
                    v.addElement(e);
                }
                i = gt + 1;
            } else if (name.equals("title")) {
                int end = indexOfIC(doc, "</title", gt + 1);
                String txt = "";
                if (end > gt) txt = clean(unescape(stripTags(doc.substring(gt + 1, end))));
                if (txt.length() > 0) {
                    Elem e = new Elem(T_TITLE);
                    e.text = txt;
                    v.addElement(e);
                }
                i = end >= 0 ? skipToTagEnd(doc, end) : gt + 1;
            } else if (name.equals("t") && !inner.startsWith("/")) {
                int end = indexOfIC(doc, "</t", gt + 1);
                String txt = "";
                if (end > gt) txt = unescape(doc.substring(gt + 1, end));
                txt = txt.trim();
                if (txt.length() > 0) {
                    Elem e = new Elem(T_TEXT);
                    e.text = txt;
                    v.addElement(e);
                }
                i = end >= 0 ? skipToTagEnd(doc, end) : gt + 1;
            } else {
                i = gt + 1;
            }
        }
        return v;
    }

    static void addText(Vector v, String s) {
        String t = s.trim();
        if (t.length() > 0) {
            Elem e = new Elem(T_TEXT);
            e.text = t;
            v.addElement(e);
        }
    }

    static String tagName(String inner) {
        String s = inner;
        int sp = -1;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == ' ' || c == '\t' || c == '\n') { sp = k; break; }
        }
        if (sp > 0) s = s.substring(0, sp);
        if (s.length() > 0 && s.charAt(0) == '/') s = s.substring(1);
        return s.toLowerCase();
    }

    /** 属性含引号时结束位置: 找到引号对称后的 '>' */
    static int findTagEnd(String doc, int lt) {
        int i = lt + 1;
        while (i < doc.length()) {
            char c = doc.charAt(i);
            if (c == '"' || c == '\'') {
                char q = c;
                i++;
                while (i < doc.length() && doc.charAt(i) != q) i++;
                if (i >= doc.length()) return -1;
                i++;
                continue;
            }
            if (c == '>') return i;
            i++;
        }
        return -1;
    }

    /** 从 "</a" 位置跳到 '>' 之后 */
    static int skipToTagEnd(String doc, int from) {
        int e = doc.indexOf('>', from);
        return e >= 0 ? e + 1 : doc.length();
    }

    static int indexOfIC(String s, String t, int from) {
        String ls = s.toLowerCase();
        int p = ls.indexOf(t.toLowerCase(), from);
        return p;
    }

    /** 与安卓端相同的属性提取逻辑 */
    static String attr(String tag, String attrName) {
        String tl = tag.toLowerCase();
        int p = tl.indexOf(attrName);
        while (p >= 0) {
            boolean beforeOk = true;
            if (p > 0) {
                char pc = tl.charAt(p - 1);
                if ((pc >= 'a' && pc <= 'z') || (pc >= '0' && pc <= '9') || pc == '-' || pc == ':') {
                    beforeOk = false;
                }
            }
            if (beforeOk) {
                int q = p + attrName.length();
                while (q < tag.length() && isWs(tag.charAt(q))) q++;
                if (q < tag.length() && tag.charAt(q) == '=') {
                    q++;
                    while (q < tag.length() && isWs(tag.charAt(q))) q++;
                    if (q < tag.length() && (tag.charAt(q) == '"' || tag.charAt(q) == '\'')) {
                        char quote = tag.charAt(q);
                        int e = tag.indexOf(quote, q + 1);
                        if (e < 0) e = tag.length();
                        return tag.substring(q + 1, e);
                    }
                    int e = q;
                    while (e < tag.length() && !isWs(tag.charAt(e)) && tag.charAt(e) != '>') e++;
                    return tag.substring(q, e);
                }
            }
            p = tl.indexOf(attrName, p + 1);
        }
        return "";
    }

    static String stripTags(String in) {
        StringBuffer out = new StringBuffer(in.length());
        int i = 0;
        while (i < in.length()) {
            int lt = in.indexOf('<', i);
            if (lt < 0) { out.append(in.substring(i)); break; }
            out.append(in.substring(i, lt));
            int gt = in.indexOf('>', lt + 1);
            i = (gt < 0) ? in.length() : gt + 1;
        }
        return out.toString();
    }

    static String clean(String in) {
        String s = in;
        StringBuffer out = new StringBuffer(s.length());
        boolean lastSpace = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == 160) {
                if (!lastSpace) out.append(' ');
                lastSpace = true;
            } else {
                out.append(c);
                lastSpace = false;
            }
        }
        return out.toString().trim();
    }

    static boolean isWs(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    /** 实体解码 (只处理常见几种) */
    static String unescape(String in) {
        if (in.indexOf('&') < 0) return in;
        StringBuffer out = new StringBuffer(in.length());
        int i = 0;
        while (i < in.length()) {
            char c = in.charAt(i);
            if (c != '&') { out.append(c); i++; continue; }
            int semi = in.indexOf(';', i + 1);
            if (semi < 0 || semi - i > 10) { out.append('&'); i++; continue; }
            String e = in.substring(i + 1, semi);
            String el = e.toLowerCase();
            if (el.equals("amp")) out.append('&');
            else if (el.equals("lt")) out.append('<');
            else if (el.equals("gt")) out.append('>');
            else if (el.equals("quot")) out.append('"');
            else if (el.equals("apos") || el.equals("#39")) out.append('\'');
            else out.append(in.substring(i, semi + 1));
            i = semi + 1;
        }
        return out.toString();
    }
}
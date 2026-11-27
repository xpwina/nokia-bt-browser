package com.nokrelay;

import java.io.UnsupportedEncodingException;
import java.net.URL;
import java.net.URLEncoder;

/**
 * 把抓取到的网页 HTML 转换成诺基亚端可解析的精简 HTML (mini-HTML):
 *
 *   <title>页面标题</title>
 *   <a href="绝对网址">链接文字</a>
 *   <img src="绝对图片网址">
 *   <t>一行文本</t>
 *
 * 只保留 a / img / 文本, 去掉 script / style / 注释等, 并做:
 *  - 相对链接转绝对链接
 *  - 实体解码 (&amp; &lt; &#数字; 等), 文本与属性双重转义保证诺基亚端可安全解析
 *  - 文本每行最长约 200 字符按空格折行, 避免诺基亚小内存设备出现过长字符串
 */
public class MiniHtml {

    public static final String DEFAULT_SEARCH = "https://www.baidu.com/s?wd=%s";

    static final int MAX_LINKS = 800;    // a 标签上限 (防单页畸形页撑爆诺基亚元素表)
    static final int MAX_IMGS  = 300;    // img 标签上限
    static final int MAX_LINES = 10000;  // 文本行上限
    static final int TEXT_CHUNK = 200;  // 单行文本最大长度
    /** 每页约 2400 字符 (≈诺基亚 240x320 屏 3~4 屏), 防止小内存设备单帧过大 */
    public static final int PAGE_CHARS = 2400;

    /**
     * 把 mini-HTML 按行切分成多页 (分页传输):
     * 只在行边界处断开, 每页不超过 maxChars (除非单行本身就超长)。
     * 空内容返回一个占位页, 保证诺基亚端至少有第 1 页可显示。
     */
    public static java.util.ArrayList<String> paginate(String doc, int maxChars) {
        java.util.ArrayList<String> pages = new java.util.ArrayList<String>();
        if (doc == null || doc.length() == 0) {
            pages.add("<t>(页面无内容)</t>");
            return pages;
        }
        StringBuilder cur = new StringBuilder();
        int i = 0, n = doc.length();
        while (i <= n) {
            int nl = doc.indexOf('\n', i);
            String line;
            if (nl < 0) {
                line = doc.substring(i);
                i = n + 1;
            } else {
                line = doc.substring(i, nl);
                i = nl + 1;
            }
            if (line.length() == 0) continue;
            if (cur.length() > 0 && cur.length() + line.length() + 1 > maxChars) {
                pages.add(cur.toString());
                cur = new StringBuilder();
            }
            cur.append(line).append('\n');
        }
        if (cur.length() > 0) pages.add(cur.toString());
        if (pages.isEmpty()) pages.add("<t>(页面无内容)</t>");
        return pages;
    }

    public static java.util.ArrayList<String> paginate(String doc) {
        return paginate(doc, PAGE_CHARS);
    }

    /** 用搜索模板生成搜索网址 (URLEncoder 处理中文关键词) */
    public static String buildSearchUrl(String template, String query) {
        if (template == null || template.trim().length() == 0) template = DEFAULT_SEARCH;
        String q;
        try {
            q = URLEncoder.encode(query, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            q = query;
        }
        String url = template.replace("%s", q);
        if (!url.toLowerCase().startsWith("http://")
                && !url.toLowerCase().startsWith("https://")) {
            url = "http://" + url;
        }
        return url;
    }

    /** 核心转换: html -> mini-html */
    public static String toMiniHtml(String baseUrl, String html, String finalUrl) {
        String base = (finalUrl != null && finalUrl.length() > 0) ? finalUrl : baseUrl;
        StringBuffer out = new StringBuffer(4096);

        // 1. 去掉大块无用内容
        String s = html == null ? "" : html;
        s = stripBlock2(s, "script");
        s = stripBlock2(s, "style");
        s = stripBlock2(s, "noscript");
        s = stripBlock2(s, "select");
        s = stripBlock2(s, "textarea");
        s = stripBlock2(s, "template");
        s = stripBlock2(s, "svg");
        s = stripBlock2(s, "iframe");
        s = s.replaceAll("(?is)<!--.*?-->", "");
        s = s.replace('\r', ' ');

        // 2. 标题
        String title = cleanText(extractBlock(s, "title"));
        if (title.length() > 0) {
            out.append("<title>").append(escapeText(title)).append("</title>\n");
        }

        // 3. 主解析循环
        int links = 0, imgs = 0, lines = 0;
        StringBuffer textBuf = new StringBuffer();
        boolean skipText = false;
        int i = 0, n = s.length();
        while (i < n) {
            int lt = s.indexOf('<', i);
            if (lt < 0) {
                if (!skipText) addRawText(textBuf, s.substring(i));
                break;
            }
            if (lt > i && !skipText) {
                addRawText(textBuf, s.substring(i, lt));
            }
            int gt = s.indexOf('>', lt + 1);
            if (gt < 0) break;
            String inner = s.substring(lt + 1, gt);
            String lower = inner.toLowerCase();
            // 标签名
            int gap = -1;
            char c;
            for (int k = 0; k < lower.length(); k++) {
                c = lower.charAt(k);
                if (c == ' ' || c == '\t' || c == '\n' || c == '/') { gap = k; break; }
            }
            String name = (gap > 0 ? lower.substring(0, gap) : lower).trim();
            if (name.length() == 0 || name.charAt(0) == '!' || name.charAt(0) == '?') {
                i = gt + 1;
                continue;
            }

            // 标题块: 已在开头提取过, 这里直接跳过, 避免标题文本重复输出
            if (name.equals("title") && !inner.startsWith("/")) {
                int close = findCloseTag(s, gt + 1, "title");
                int endGt = close >= 0 ? s.indexOf('>', close) : -1;
                i = endGt >= 0 ? endGt + 1 : s.length();
                continue;
            }

            if (name.equals("a") && !inner.startsWith("/")) {
                String href = attr(inner, "href");
                if (href.length() > 0 && links < MAX_LINKS) {
                    String abs = absUrl(base, href);
                    if (abs.startsWith("http://") || abs.startsWith("https://")) {
                        int close = findCloseTag(s, gt + 1, "a");
                        String txt = cleanText(stripTags(close >= 0 ? s.substring(gt + 1, close) : ""));
                        txt = cut(txt, 160);
                        if (txt.length() > 0) {
                            lines += flushText(out, textBuf);
                            if (lines > MAX_LINES) return cap(out);
                            out.append("<a href=\"").append(escapeAttr(abs)).append("\">")
                               .append(escapeText(txt)).append("</a>\n");
                            links++;
                        }
                        if (close >= 0) gt = s.indexOf('>', close) >= 0 ? s.indexOf('>', close) : gt;
                    }
                }
                i = gt + 1;
                continue;
            }

            if (name.equals("img") && !inner.startsWith("/")) {
                String src = attr(inner, "src");
                if (src.length() > 0 && imgs < MAX_IMGS) {
                    String abs = absUrl(base, src);
                    if (abs.startsWith("http://") || abs.startsWith("https://")) {
                        lines += flushText(out, textBuf);
                        if (lines > MAX_LINES) return cap(out);
                        out.append("<img src=\"").append(escapeAttr(abs)).append("\">\n");
                        imgs++;
                    }
                }
                i = gt + 1;
                continue;
            }

            // 换行类标签: 把当前文本缓冲切成一行
            if (isBlockTag(name)) {
                lines += flushText(out, textBuf);
                if (lines > MAX_LINES) return cap(out);
                i = gt + 1;
                continue;
            }

            // head 内的 meta 等不输出文本
            if (name.equals("meta") || name.equals("link") || name.equals("base")) {
                i = gt + 1;
                continue;
            }

            i = gt + 1;
        }

        flushText(out, textBuf);

        return cap(out);
    }

    /** 输出无字节截断: 分页传输已保证诺基亚端每帧只收一页 */
    private static String cap(StringBuffer out) {
        return out.toString();
    }

    /**
     * 把文本缓冲以 <t> 行输出到 out 并清空缓冲。
     * 超长文本按词边界折成多条 ≤TEXT_CHUNK 字符的行 (不丢内容)。
     * 返回输出的行数。
     */
    private static int flushText(StringBuffer out, StringBuffer buf) {
        if (buf.length() == 0) return 0;
        String t = buf.toString().trim();
        buf.setLength(0);
        int n = 0;
        while (t.length() > TEXT_CHUNK) {
            int cutAt = t.lastIndexOf(' ', TEXT_CHUNK);
            if (cutAt < TEXT_CHUNK / 2) cutAt = TEXT_CHUNK;
            out.append("<t>").append(escapeText(t.substring(0, cutAt))).append("</t>\n");
            n++;
            t = t.substring(cutAt).trim();
        }
        if (t.length() > 0) {
            out.append("<t>").append(escapeText(t)).append("</t>\n");
            n++;
        }
        return n;
    }

    private static void addRawText(StringBuffer buf, String raw) {
        // 折叠空白并解码实体; 缓冲不限长, 输出时由 flushText 折行
        String t = cleanText(raw);
        if (t.length() == 0) return;
        if (buf.length() > 0 && buf.charAt(buf.length() - 1) != ' ') buf.append(' ');
        buf.append(t);
    }

    // ---------------- 工具 ----------------

    static boolean isBlockTag(String name) {
        return name.equals("p") || name.equals("br") || name.equals("div")
                || name.equals("li") || name.equals("tr") || name.equals("h1")
                || name.equals("h2") || name.equals("h3") || name.equals("h4")
                || name.equals("h5") || name.equals("h6") || name.equals("ul")
                || name.equals("ol") || name.equals("table") || name.equals("hr");
    }

    static int findCloseTag(String s, int from, String name) {
        String ls = s.toLowerCase();
        int p = ls.indexOf("</" + name, from);
        if (p < 0) return -1;
        int e = ls.indexOf('>', p);
        return e >= 0 ? p : -1; // 返回 "</a" 位置
    }

    /** 去除 <script>...</script> 整块 */
    static String stripBlock(String s, String name) {
        String ls = s.toLowerCase();
        StringBuffer out = null;
        int i = 0;
        while (true) {
            int start = ls.indexOf("<" + name, i);
            if (start < 0) {
                if (out == null) return s;
                out.append(s.substring(i));
                return out.toString();
            }
            int gt = ls.indexOf('>', start);
            if (gt < 0) {
                if (out == null) return s;
                out.append(s.substring(i));
                return out.toString();
            }
            int end = ls.indexOf("</" + name, gt);
            if (end < 0) {
                // 没有闭合: 余下全部丢弃
                if (out == null) return s.substring(0, start);
                return out.toString();
            }
            int endGt = ls.indexOf('>', end);
            if (endGt < 0) endGt = s.length() - 1;
            if (out == null) out = new StringBuffer();
            out.append(s.substring(i, start));
            i = endGt + 1;
        }
    }

    static String stripBlock2(String s, String name) {
        if (s.toLowerCase().indexOf("<" + name) < 0) return s;
        return stripBlock(s, name);
    }

    static String extractBlock(String s, String name) {
        String ls = s.toLowerCase();
        int a = ls.indexOf("<" + name);
        if (a < 0) return "";
        int gt = ls.indexOf('>', a);
        if (gt < 0) return "";
        int b = ls.indexOf("</" + name, gt);
        if (b < 0) return "";
        return s.substring(gt + 1, b);
    }

    /** 提取标签内的属性值 (大小写不敏感, 支持引号与裸值) */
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

    static String absUrl(String base, String href) {
        try {
            return new URL(new URL(base), href).toString();
        } catch (Exception e) {
            return href;
        }
    }

    /** 去掉所有 <...> 标签 */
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

    /** 解码实体 + 折叠空白 + 去首尾空白 */
    static String cleanText(String in) {
        String s = decodeEntities(in);
        StringBuffer out = new StringBuffer(s.length());
        boolean lastSpace = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == 160 || c == 0x3000) {
                if (!lastSpace) out.append(' ');
                lastSpace = true;
            } else {
                out.append(c);
                lastSpace = false;
            }
        }
        return out.toString().trim();
    }

    static String cut(String s, int max) {
        if (s.length() <= max) return s;
        int cutAt = s.lastIndexOf(' ', max);
        if (cutAt < max / 2) cutAt = max;
        return s.substring(0, cutAt);
    }

    // ---------------- 实体解码 ----------------

    static String decodeEntities(String in) {
        if (in.indexOf('&') < 0) return in;
        StringBuffer out = new StringBuffer(in.length());
        int i = 0;
        while (i < in.length()) {
            char c = in.charAt(i);
            if (c != '&') { out.append(c); i++; continue; }
            int semi = in.indexOf(';', i + 1);
            if (semi < 0 || semi - i > 12) { out.append('&'); i++; continue; }
            String e = in.substring(i + 1, semi).toLowerCase();
            if (e.equals("amp")) out.append('&');
            else if (e.equals("lt")) out.append('<');
            else if (e.equals("gt")) out.append('>');
            else if (e.equals("quot")) out.append('"');
            else if (e.equals("apos") || e.equals("#39")) out.append('\'');
            else if (e.equals("nbsp")) out.append(' ');
            else if (e.startsWith("#x")) {
                try { out.append((char) Integer.parseInt(e.substring(2), 16)); }
                catch (Exception ex) { out.append(in.substring(i, semi + 1)); }
            } else if (e.startsWith("#")) {
                try { out.append((char) Integer.parseInt(e.substring(1))); }
                catch (Exception ex) { out.append(in.substring(i, semi + 1)); }
            } else {
                out.append(in.substring(i, semi + 1));
            }
            i = semi + 1;
        }
        return out.toString();
    }

    // ---------------- 转义 (保证诺基亚端小解析器安全) ----------------

    static String escapeText(String s) {
        StringBuffer out = new StringBuffer(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') out.append("&amp;");
            else if (c == '<') out.append("&lt;");
            else if (c == '>') out.append("&gt;");
            else if (c == '[') out.append("【");
            else out.append(c);
        }
        return out.toString();
    }

    static String escapeAttr(String s) {
        StringBuffer out = new StringBuffer(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') out.append("&amp;");
            else if (c == '<') out.append("&lt;");
            else if (c == '>') out.append("&gt;");
            else if (c == '"') out.append("&quot;");
            else out.append(c);
        }
        return out.toString();
    }

    static boolean isWs(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }
}
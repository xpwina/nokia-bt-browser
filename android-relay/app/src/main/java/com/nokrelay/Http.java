package com.nokrelay;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;

/**
 * HTTP 网络层: 抓取网页文本 + 抓取/缩放图片
 * 兼容 Android 5 ~ 最新版本 (全部使用标准 HttpURLConnection API)
 */
public class Http {

    public static final int CONNECT_MS = 15000;
    public static final int READ_MS = 20000;
    public static final String UA =
            "Mozilla/5.0 (Linux; Android 10; NokiaRelay) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/87.0.4280.141 Mobile Safari/537.36";

    static class FetchResult {
        String body;
        String finalUrl;
    }

    /** 抓取网页文本, 自动跟随重定向并探测字符集 (UTF-8 / GBK 等) */
    public static FetchResult fetchText(String url, int maxBytes) throws IOException {
        HttpURLConnection c = open(url);
        int code = c.getResponseCode();
        if (code >= 300 && code < 400) {
            String loc = c.getHeaderField("Location");
            c.disconnect();
            if (loc != null && loc.length() > 0) {
                return fetchText(resolve(url, loc), maxBytes);
            }
            throw new IOException("HTTP " + code + " 无跳转地址");
        }
        if (code != 200) throw new IOException("HTTP " + code);
        int len = c.getContentLength();
        if (len > maxBytes) throw new IOException("页面过大: " + len + " 字节");

        InputStream is = c.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream(len > 0 ? Math.min(len, 256 * 1024) : 64 * 1024);
        byte[] buf = new byte[8192];
        int n, total = 0;
        while ((n = is.read(buf)) > 0) {
            total += n;
            if (total > maxBytes) {
                is.close();
                c.disconnect();
                throw new IOException("页面超过 " + maxBytes + " 字节限制");
            }
            bos.write(buf, 0, n);
        }
        is.close();
        c.disconnect();

        byte[] raw = bos.toByteArray();
        String charset = charsetOf(c, raw);
        String body = decode(raw, charset);
        FetchResult r = new FetchResult();
        r.body = body;
        r.finalUrl = c.getURL() != null ? c.getURL().toString() : url;
        return r;
    }

    /**
     * 抓取并缩放图片, 输出 JPEG:
     * 宽 <= maxW, 高 <= maxH, 不放大原图, 适配诺基亚 240x320 小屏
     */
    public static byte[] fetchImageJpeg(String url, int maxW, int maxH) throws IOException {
        HttpURLConnection c = open(url);
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new IOException("HTTP " + code);
        }
        InputStream is = c.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream(64 * 1024);
        byte[] buf = new byte[8192];
        int n, total = 0;
        while ((n = is.read(buf)) > 0) {
            total += n;
            if (total > 3 * 1024 * 1024) {
                is.close();
                c.disconnect();
                throw new IOException("图片过大");
            }
            bos.write(buf, 0, n);
        }
        is.close();
        c.disconnect();
        byte[] raw = bos.toByteArray();

        // 第一遍: 只读尺寸
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, opt);
        if (opt.outWidth <= 0 || opt.outHeight <= 0) throw new IOException("无法解码图片");

        // 第二遍: 按需要缩小
        int sample = 1;
        while (opt.outWidth / sample > maxW * 2 || opt.outHeight / sample > maxH * 2) {
            sample *= 2;
        }
        BitmapFactory.Options opt2 = new BitmapFactory.Options();
        opt2.inSampleSize = sample;
        Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length, opt2);
        if (bmp == null) throw new IOException("解码失败");

        // 精确缩放到目标尺寸以内(不放大)
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (w > maxW) { h = h * maxW / w; w = maxW; }
        if (h > maxH) { w = w * maxH / h; h = maxH; }
        if (w != bmp.getWidth() || h != bmp.getHeight()) {
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.max(1, w), Math.max(1, h), true);
            if (scaled != bmp) bmp.recycle();
            bmp = scaled;
        }

        ByteArrayOutputStream jpg = new ByteArrayOutputStream(32 * 1024);
        bmp.compress(Bitmap.CompressFormat.JPEG, 65, jpg);
        bmp.recycle();
        byte[] result = jpg.toByteArray();
        if (result.length > 300 * 1024) throw new IOException("图片压缩后仍过大: " + result.length);
        return result;
    }

    // ---------------- 内部 ----------------

    static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(CONNECT_MS);
        c.setReadTimeout(READ_MS);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8");
        // 不声明 gzip: 避免收到压缩流还要手工解压
        return c;
    }

    static String resolve(String base, String loc) {
        try { return new URL(new URL(base), loc).toString(); }
        catch (Exception e) { return loc; }
    }

    /** 字符集优先级: HTTP头 > meta 标签 > UTF-8严格解码成败 > GBK */
    static String charsetOf(HttpURLConnection c, byte[] raw) {
        try {
            String ct = c.getContentType();
            if (ct != null) {
                String low = ct.toLowerCase();
                int p = low.indexOf("charset=");
                if (p >= 0) {
                    String cs = ct.substring(p + 8).trim();
                    int semi = cs.indexOf(';');
                    if (semi > 0) cs = cs.substring(0, semi);
                    cs = cs.replace("\"", "").trim();
                    if (cs.length() > 0) return cs;
                }
            }
        } catch (Exception ignored) {}
        // meta 嗅探 (前 4096 字节按 ASCII 看)
        int sniffLen = Math.min(raw.length, 4096);
        try {
            String head = new String(raw, 0, sniffLen, "ISO-8859-1");
            String low = head.toLowerCase();
            int p = low.indexOf("charset");
            if (p >= 0) {
                int eq = head.indexOf('=', p);
                if (eq >= 0) {
                    String cs = head.substring(eq + 1).trim();
                    int end = 0;
                    while (end < cs.length()) {
                        char ch = cs.charAt(end);
                        if (ch == '"' || ch == '\'' || ch == ';' || ch == '/' || ch == '>' || ch == ' ') break;
                        end++;
                    }
                    cs = cs.substring(0, end);
                    if (cs.length() > 0 && cs.length() < 30) return cs;
                }
            }
        } catch (Exception ignored) {}
        // 严格 UTF-8 解码成功则按 UTF-8
        try {
            Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(raw));
            return "UTF-8";
        } catch (Exception e) {
            return "GBK"; // 中文网页最常见备选
        }
    }

    static String decode(byte[] raw, String charset) {
        String cs = charset;
        try {
            return new String(raw, cs);
        } catch (Exception e) {
            try {
                return new String(raw, "UTF-8");
            } catch (Exception e2) {
                return new String(raw);
            }
        }
    }
}
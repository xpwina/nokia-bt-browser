package nokia.browser;

import java.util.Vector;

import javax.microedition.rms.RecordStore;

/**
 * 历史记录与书签的 RMS 持久化存储。
 * 格式: 每条记录一个字节数组 "url|title" (UTF-8), 最新条目在最前。
 * 重写式存储 (最多几十条, 性能足够), 免去增删后的空洞整理。
 */
public class Lists {

    public static final String HIST = "nb_hist";
    public static final String BKMK = "nb_bm";
    public static final int HIST_MAX = 40;
    public static final int BKMK_MAX = 50;

    public static final class Entry {
        public String url;
        public String title;
    }

    private static int maxOf(String storeName) {
        return HIST.equals(storeName) ? HIST_MAX : BKMK_MAX;
    }

    private static String cleanUrl(String u) {
        String s = u;
        StringBuffer out = new StringBuffer(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '|' || c == '\n' || c == '\r') out.append(' ');
            else out.append(c);
        }
        return out.toString();
    }

    private static String cleanTitle(String t) {
        if (t == null) return "";
        String s = t;
        StringBuffer out = new StringBuffer(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '|' || c == '\n' || c == '\r') out.append(' ');
            else out.append(c);
        }
        if (out.length() > 80) out.setLength(80);
        return out.toString();
    }

    /** 读取全部条目 (顺序: 新->旧) */
    public static Vector load(String storeName) {
        Vector v = new Vector();
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(storeName, true);
            int n = rs.getNumRecords();
            for (int i = 1; i <= n; i++) {
                try {
                    byte[] data = rs.getRecord(i);
                    if (data == null) continue;
                    String s = new String(data, 0, data.length, "UTF-8");
                    int p = s.indexOf('|');
                    if (p > 0) {
                        Entry e = new Entry();
                        e.url = s.substring(0, p);
                        e.title = s.substring(p + 1);
                        v.addElement(e);
                    }
                } catch (Throwable t) {
                    // 单条损坏不影响整体
                }
            }
        } catch (Throwable t) {
            Logx.w("lists", "读取失败: " + t);
        } finally {
            if (rs != null) {
                try { rs.closeRecordStore(); } catch (Throwable t2) {}
            }
        }
        return v;
    }

    /** 添加条目到最前; 同 URL 去重; 超过上限裁掉最旧 */
    public static void add(String storeName, String url, String title) {
        if (url == null || url.length() == 0) return;
        String u = cleanUrl(url);
        String t = cleanTitle(title);
        Vector old = load(storeName);
        Vector fresh = new Vector();
        fresh.addElement(u + "|" + t);
        for (int i = 0; i < old.size(); i++) {
            Entry e = (Entry) old.elementAt(i);
            if (!e.url.equals(u)) {
                fresh.addElement(e.url + "|" + e.title);
            }
        }
        while (fresh.size() > maxOf(storeName)) {
            fresh.removeElementAt(fresh.size() - 1);
        }
        save(storeName, fresh);
    }

    /** 按索引删除 (0 = 最新) */
    public static void remove(String storeName, int index) {
        Vector old = load(storeName);
        if (index < 0 || index >= old.size()) return;
        old.removeElementAt(index);
        save(storeName, old);
    }

    public static void clear(String storeName) {
        try {
            try { RecordStore.deleteRecordStore(storeName); } catch (Throwable t) {
                // 不存在时忽略
            }
        } catch (Throwable t) {
            Logx.w("lists", "清空失败: " + t);
        }
    }

    private static void save(String storeName, Vector list) {
        try {
            try { RecordStore.deleteRecordStore(storeName); } catch (Throwable t) {
                // 删除不存在或未关闭的存储, 继续尝试重建
            }
            RecordStore rs = RecordStore.openRecordStore(storeName, true);
            for (int i = 0; i < list.size(); i++) {
                byte[] data = ((String) list.elementAt(i)).getBytes("UTF-8");
                rs.addRecord(data, 0, data.length);
            }
            rs.closeRecordStore();
        } catch (Throwable t) {
            Logx.w("lists", "保存失败: " + t);
        }
    }
}
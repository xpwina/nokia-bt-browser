package nokia.browser;

import javax.microedition.rms.RecordStore;

/**
 * 设置持久化 (RMS): 上次连接的安卓设备地址、上次浏览的网址
 */
public class Settings {

    private static final String STORE = "nb_set";

    public static String load(String key) {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, true);
            int n = rs.getNumRecords();
            for (int i = n; i >= 1; i--) {
                byte[] data = rs.getRecord(i);
                if (data == null) continue;
                String s = new String(data, 0, data.length, "UTF-8");
                int pipe = s.indexOf('|');
                if (pipe > 0 && key.equals(s.substring(0, pipe))) {
                    return s.substring(pipe + 1);
                }
            }
        } catch (Throwable t) {
            Logx.w("settings", "读取失败: " + t);
        } finally {
            if (rs != null) {
                try { rs.closeRecordStore(); } catch (Throwable t2) {}
            }
        }
        return null;
    }

    public static void save(String key, String value) {
        if (value == null || value.length() == 0) return;
        try {
            byte[] data = (key + "|" + value).getBytes("UTF-8");
            RecordStore rs = RecordStore.openRecordStore(STORE, true);
            rs.addRecord(data, 0, data.length);
            // 每个 key 只保留最新一条
            int n = rs.getNumRecords();
            int kept = 0;
            for (int i = n; i >= 1; i--) {
                byte[] old = rs.getRecord(i);
                if (old == null) continue;
                String s = new String(old, 0, old.length, "UTF-8");
                int pipe = s.indexOf('|');
                String k = pipe > 0 ? s.substring(0, pipe) : "";
                if (key.equals(k)) {
                    if (kept == 0) kept++;
                    else rs.deleteRecord(i);
                }
            }
            rs.closeRecordStore();
        } catch (Throwable t) {
            Logx.w("settings", "保存失败: " + t);
        }
    }
}
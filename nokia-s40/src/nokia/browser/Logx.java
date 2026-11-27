package nokia.browser;

import javax.microedition.rms.RecordStore;

import java.util.Vector;

/**
 * 日志系统: 内存环形缓冲(最近100条) + RMS持久化(最近200条) + System.out
 * 诺基亚 S40 上可通过模拟器控制台或"日志"菜单查看
 */
public class Logx {

    private static final String STORE = "nb_log";
    private static final int MEM_MAX = 100;
    private static final int RMS_MAX = 200;
    private static Vector mem = new Vector();
    private static long started = System.currentTimeMillis();

    public static void i(String tag, String msg) { log("I", tag, msg); }
    public static void w(String tag, String msg) { log("W", tag, msg); }
    public static void e(String tag, String msg) { log("E", tag, msg); }

    public static void log(String lvl, String tag, String msg) {
        if (msg == null) msg = "null";
        long sec = (System.currentTimeMillis() - started) / 1000;
        String line = "+" + sec + "s " + lvl + "/" + tag + " " + msg;
        if (line.length() > 200) line = line.substring(0, 200);
        // 内存环形缓冲
        mem.addElement(line);
        if (mem.size() > MEM_MAX) mem.removeElementAt(0);
        // RMS 持久化 (失败不影响主流程)
        try {
            byte[] data = line.getBytes("UTF-8");
            RecordStore rs = RecordStore.openRecordStore(STORE, true);
            rs.addRecord(data, 0, data.length);
            while (rs.getNumRecords() > RMS_MAX) rs.deleteRecord(1);
            rs.closeRecordStore();
        } catch (Throwable t) {
            // RMS 不可用时静默忽略
        }
        System.out.println("[NokiaBrowser] " + line);
    }

    /** 最近 n 条日志 (新->旧 或 旧->新 均可, 这里按时间正序返回) */
    public static String[] last(int n) {
        int size = mem.size();
        int from = size > n ? size - n : 0;
        int count = size - from;
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            out[i] = (String) mem.elementAt(from + i);
        }
        return out;
    }

    public static void clear() {
        mem.removeAllElements();
        try {
            RecordStore.deleteRecordStore(STORE);
        } catch (Throwable t) {
            // 忽略
        }
    }
}
package com.nokrelay;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.RandomAccessFile;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 日志系统:
 * 1) 同步输出到 logcat (tag=NokiaRelay)
 * 2) 写入文件 <外部文件目录>/nokia-relay.log, 超过 512KB 自动截断
 * 3) 通过回调实时刷新界面上的日志 TextView
 */
public class Logx {

    public interface UiCallback {
        void onLog(String line);
    }

    private static final String TAG = "NokiaRelay";
    private static final long MAX_FILE = 512 * 1024;
    private static UiCallback callback;
    private static File file;

    public static void init(Context ctx) {
        try {
            File dir = ctx.getExternalFilesDir(null);
            if (dir == null) dir = ctx.getFilesDir();
            if (dir != null) file = new File(dir, "nokia-relay.log");
        } catch (Exception e) {
            file = null;
        }
    }

    public static String path() {
        return file != null ? file.getAbsolutePath() : "(仅内存/logcat)";
    }

    public static void setUiCallback(UiCallback cb) {
        callback = cb;
    }

    public static void i(String tag, String msg) { log("I", tag, msg); }
    public static void w(String tag, String msg) { log("W", tag, msg); }
    public static void e(String tag, String msg) { log("E", tag, msg); }
    public static void e(String tag, String msg, Throwable t) {
        log("E", tag, msg + (t != null ? " | " + t.toString() : ""));
    }

    private static synchronized void log(String lvl, String tag, String msg) {
        if (msg == null) msg = "null";
        String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date())
                + " " + lvl + "/" + tag + ": " + msg;
        if (line.length() > 400) line = line.substring(0, 400);
        Log.d(TAG, line);
        if (file != null) {
            try {
                if (file.length() > MAX_FILE) {
                    new RandomAccessFile(file, "rw").setLength(0);
                }
                FileWriter fw = new FileWriter(file, true);
                fw.write(line);
                fw.write('\n');
                fw.close();
            } catch (Exception ignored) {
                // 写文件失败不影响主流程
            }
        }
        if (callback != null) {
            try { callback.onLog(line); } catch (Exception ignored) {}
        }
    }
}
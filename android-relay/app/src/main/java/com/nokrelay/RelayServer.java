package com.nokrelay;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 蓝牙串口(SPP)服务端: 诺基亚端通过标准串口协议 (UUID 0x1101) 接入。
 *
 * 协议 (诺基亚 -> 安卓, UTF-8 行, \n 结尾):
 *   HELO|标识
 *   URL|<网址>
 *   SEARCH|<搜索词>     -> 用搜索模板生成网址
 *   IMG|<图片网址>      -> 返回 IMGD 帧
 *   PGN|<页码>          -> 返回指定页码的 PAGE 帧 (分页传输)
 *   BYE
 *
 * 协议 (安卓 -> 诺基亚):
 *   PAGE|<页码>|<总页数>|<字节数>\n<mini-html 字节>
 *   IMGD|<字节数>\n<JPEG 字节>
 *   ERR|<错误信息>\n
 */
public class RelayServer {

    public static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public interface Listener { void onState(String line); }
    public interface Setup { String getSearchTemplate(); }

    private static BluetoothServerSocket serverSocket;
    private static Thread listenThread;
    private static volatile boolean running = false;
    private static ClientThread client;
    private static Listener listener;
    private static Setup setup;

    public static synchronized boolean isRunning() { return running; }

    public static synchronized void start(Setup s, Listener l) {
        setup = s;
        listener = l;
        if (running) { state("服务已在运行"); return; }
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) { state("错误: 本机没有蓝牙模块"); return; }
        running = true;
        listenThread = new Thread(new Runnable() {
            public void run() {
                while (running) {
                    try {
                        if (serverSocket == null) {
                            serverSocket = a.listenUsingRfcommWithServiceRecord("NokiaRelay", SPP_UUID);
                        }
                        state("等待诺基亚连接 (SPP " + SPP_UUID + ") ... 本机名: " + localName(a));
                        BluetoothSocket s = serverSocket.accept();
                        if (client != null) { client.close(); client = null; }
                        client = new ClientThread(s);
                        client.start();
                    } catch (Exception e) {
                        if (running) {
                            if (isSecurity(e)) {
                                state("蓝牙权限不足, 请授权后重试");
                            } else {
                                state("监听异常: " + e.getMessage());
                            }
                        }
                        sleepMs(2500);
                    }
                }
            }
        }, "bt-listen");
        listenThread.setDaemon(true);
        listenThread.start();
        state("蓝牙 SPP 服务已启动: " + localName(a));
    }

    public static synchronized void stop() {
        running = false;
        closeQuiet(serverSocket);
        serverSocket = null;
        if (client != null) { client.close(); client = null; }
        if (listenThread != null) listenThread.interrupt();
        state("服务已停止");
    }

    // ---------------- 每个诺基亚连接一个线程 ----------------

    static class ClientThread extends Thread {
        final BluetoothSocket socket;
        BufferedReader in;
        OutputStream out;
        volatile boolean closed = false;

        ClientThread(BluetoothSocket s) {
            socket = s;
            setName("bt-client");
            setDaemon(true);
        }

        public void run() {
            try {
                in = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8), 2048);
                out = socket.getOutputStream();
                state("诺基亚已连接: " + peerName(socket) + " [" + socket.getRemoteDevice().getAddress() + "]");
                String line;
                while (!closed && (line = in.readLine()) != null) {
                    handle(line);
                }
            } catch (IOException e) {
                if (!closed) state("连接断开: " + e.getMessage());
            } finally {
                close();
                state("诺基亚已断开");
            }
        }

        private void handle(String line) {
            if (line == null) return;
            line = line.trim();
            if (line.length() == 0) return;
            try {
                if (line.startsWith("HELO")) {
                    state("收到握手: " + line);
                } else if (line.equals("BYE")) {
                    state("诺基亚请求断开");
                    close();
                } else if (line.startsWith("URL|")) {
                    String url = line.substring(4);
                    state("请求网页: " + url);
                    fetchPage(url);
                } else if (line.startsWith("SEARCH|")) {
                    String q = line.substring(7);
                    String tpl = setup != null ? setup.getSearchTemplate() : MiniHtml.DEFAULT_SEARCH;
                    String url = MiniHtml.buildSearchUrl(tpl, q);
                    state("搜索: " + q + " -> " + url);
                    fetchPage(url);
                } else if (line.startsWith("IMG|")) {
                    String url = line.substring(4);
                    state("请求图片: " + url);
                    sendImage(url);
                } else if (line.startsWith("PGN|")) {
                    String p = line.substring(4).trim();
                    try {
                        state("请求翻页: 第 " + p + " 页");
                        sendPage(Integer.parseInt(p));
                    } catch (NumberFormatException e) {
                        sendErr("页码无效: " + p);
                    }
                } else {
                    state("未知命令: " + cut(line, 80));
                }
            } catch (Exception e) {
                Logx.e("relay", "处理命令异常", e);
            }
        }

        private String[] pageCache;   // 最近一次抓取网页的分页缓存

        private void fetchPage(String url) {
            try {
                long t0 = System.currentTimeMillis();
                Http.FetchResult r = Http.fetchText(url, 4 * 1024 * 1024);
                String mini = MiniHtml.toMiniHtml(url, r.body, r.finalUrl);
                java.util.ArrayList<String> pages = MiniHtml.paginate(mini);
                pageCache = pages.toArray(new String[0]);
                state("网页精简完成: " + mini.length() + " 字符, 分 " + pages.size() + " 页, 耗时 "
                        + (System.currentTimeMillis() - t0) + "ms");
                sendPage(1);
            } catch (Exception e) {
                Logx.e("relay", "网页获取失败 " + url, e);
                sendErr("网页获取失败: " + e.getMessage());
            }
        }

        /** 发送第 p 页 (越界自动收敛到有效范围), 帧格式: PAGE|页码|总页数|字节数 */
        private synchronized void sendPage(int p) {
            try {
                if (closed) return;
                if (pageCache == null || pageCache.length == 0) {
                    sendErr("无缓存页面, 请先输入网址");
                    return;
                }
                int pages = pageCache.length;
                if (p < 1) p = 1;
                if (p > pages) p = pages;
                byte[] payload = pageCache[p - 1].getBytes(StandardCharsets.UTF_8);
                out.write(("PAGE|" + p + "|" + pages + "|" + payload.length + "\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write(payload);
                out.flush();
                state("已发送第 " + p + "/" + pages + " 页: " + payload.length + " 字节");
            } catch (Exception e) {
                sendErr("发送页面失败: " + e.getMessage());
            }
        }

        private void sendImage(String url) {
            try {
                long t0 = System.currentTimeMillis();
                byte[] jpeg = Http.fetchImageJpeg(url, 176, 480);
                sendFrame("IMGD", jpeg);
                long ms = System.currentTimeMillis() - t0;
                state("已发送图片: " + jpeg.length + " 字节, 耗时 " + ms + "ms");
            } catch (Exception e) {
                Logx.e("relay", "图片获取失败 " + url, e);
                sendErr("图片获取失败: " + e.getMessage());
            }
        }

        synchronized void sendFrame(String cmd, byte[] data) throws IOException {
            if (closed) throw new IOException("连接已关闭");
            out.write((cmd + "|" + data.length + "\n").getBytes(StandardCharsets.UTF_8));
            out.write(data);
            out.flush();
        }

        synchronized void sendErr(String msg) {
            try {
                if (closed) return;
                out.write(("ERR|" + cut(msg, 200).replace('\n', ' ') + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (Exception ignored) {}
        }

        synchronized void close() {
            closed = true;
            closeQuiet(socket);
            try { if (out != null) out.close(); } catch (Exception ignored) {}
        }
    }

    // ---------------- 工具 ----------------

    static void state(String s) {
        Logx.i("relay", s);
        if (listener != null) {
            try { listener.onState(s); } catch (Exception ignored) {}
        }
    }

    static String localName(BluetoothAdapter a) {
        try { return a.getName(); } catch (Exception e) { return "?"; }
    }

    static String peerName(BluetoothSocket s) {
        try { return s.getRemoteDevice().getName(); } catch (Exception e) { return "?"; }
    }

    static boolean isSecurity(Exception e) {
        return e instanceof SecurityException;
    }

    static String cut(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "...";
    }

    static void closeQuiet(Object o) {
        try {
            if (o instanceof BluetoothServerSocket) ((BluetoothServerSocket) o).close();
            else if (o instanceof BluetoothSocket) ((BluetoothSocket) o).close();
        } catch (Exception ignored) {}
    }

    static void sleepMs(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
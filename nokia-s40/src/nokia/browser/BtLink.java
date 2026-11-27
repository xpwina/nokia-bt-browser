package nokia.browser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Vector;

import javax.bluetooth.DeviceClass;
import javax.bluetooth.DiscoveryAgent;
import javax.bluetooth.DiscoveryListener;
import javax.bluetooth.LocalDevice;
import javax.bluetooth.RemoteDevice;
import javax.bluetooth.ServiceRecord;
import javax.bluetooth.UUID;
import javax.microedition.io.Connector;
import javax.microedition.io.StreamConnection;

/**
 * 蓝牙串口(SPP)客户端:
 *  - discover(): 搜索周围设备 (startInquiry)
 *  - connectTo(): 服务搜索 (UUID 0x1101) 拿连接URL, 失败则回退 btspp://addr:1
 *  - 后台读线程解析安卓端发来的 PAGE / IMGD / ERR 帧
 */
public class BtLink {

    public static class RemoteInfo {
        public RemoteDevice dev;
        public String addr;
        public String name;
    }

    private static final UUID[] SPP_UUIDS = { new UUID(0x1101L) };

    private NokiaBrowser app;
    private StreamConnection con;
    private InputStream in;
    private OutputStream out;
    private volatile boolean closed = false;
    private boolean userClosed = false;
    private LocalDevice local;
    private DiscoveryAgent da;
    private Vector devices = new Vector();

    BtLink(NokiaBrowser app) {
        this.app = app;
    }

    public boolean isConnected() {
        return con != null && !closed;
    }

    // ---------------- 设备搜索 ----------------

    public void discover() {
        new Thread(new Runnable() {
            public void run() { doDiscover(); }
        }, "bt-discover").start();
    }

    private void doDiscover() {
        devices = new Vector();
        try {
            local = LocalDevice.getLocalDevice();
            da = local.getDiscoveryAgent();
            boolean ok = da.startInquiry(DiscoveryAgent.GIAC, new DiscoveryListener() {
                public void deviceDiscovered(RemoteDevice d, DeviceClass cod) {
                    RemoteInfo ri = new RemoteInfo();
                    ri.dev = d;
                    ri.addr = d.getBluetoothAddress();
                    ri.name = safeName(d);
                    devices.addElement(ri);
                    Logx.i("bt", "发现设备: " + ri.name + " " + ri.addr);
                }
                public void inquiryCompleted(int discType) {
                    Logx.i("bt", "搜索完成, 共 " + devices.size() + " 台");
                    app.callSerially(new Runnable() {
                        public void run() { app.onDiscoverDone(devices); }
                    });
                }
                public void servicesDiscovered(int transID, ServiceRecord[] recs) {}
                public void serviceSearchCompleted(int transID, int respCode) {}
            });
            if (!ok) {
                Logx.w("bt", "startInquiry 返回 false");
                final Vector none = new Vector();
                app.callSerially(new Runnable() {
                    public void run() { app.onDiscoverDone(none); }
                });
            }
        } catch (Throwable t) {
            Logx.e("bt", "搜索异常: " + t);
            final Vector none = new Vector();
            app.callSerially(new Runnable() {
                public void run() { app.onDiscoverDone(none); }
            });
        }
    }

    static String safeName(RemoteDevice d) {
        try {
            String n = d.getFriendlyName(false);
            if (n != null && n.length() > 0) return n;
        } catch (Throwable t) {
            // 某些实现不支持, 用地址
        }
        try { return d.getBluetoothAddress(); } catch (Throwable t2) { return "?"; }
    }

    // ---------------- 连接 ----------------

    public void connectTo(final RemoteInfo ri) {
        new Thread(new Runnable() {
            public void run() { doConnect(ri); }
        }, "bt-connect").start();
    }

    private void doConnect(final RemoteInfo ri) {
        String url = null;
        try {
            url = findSppUrl(ri);
        } catch (Throwable t) {
            Logx.w("bt", "服务搜索失败, 使用固定信道1: " + t);
        }
        if (url == null || url.length() == 0) {
            url = "btspp://" + ri.addr + ":1;master=false;encrypt=false;authenticate=false";
        }
        Logx.i("bt", "连接: " + url);
        try {
            StreamConnection c = (StreamConnection) Connector.open(url, Connector.READ_WRITE);
            con = c;
            closed = false;
            userClosed = false;
            in = c.openInputStream();
            out = c.openOutputStream();
            send("HELO|NokiaBrowser/1.1");
            Settings.save("lastdev", ri.addr);
            new Thread(new Runnable() {
                public void run() { readerLoop(); }
            }, "bt-reader").start();
            app.callSerially(new Runnable() {
                public void run() { app.onConnected(ri); }
            });
        } catch (Throwable t) {
            Logx.e("bt", "连接失败: " + t);
            final String msg = (t.getMessage() != null ? t.getMessage() : t.toString());
            app.callSerially(new Runnable() {
                public void run() { app.onConnectFailed(msg); }
            });
            closeQuiet();
        }
    }

    /** 通过服务搜索获取 SPP 服务连接URL, 最长等 15 秒 */
    private String findSppUrl(RemoteInfo ri) throws Exception {
        final Object lock = new Object();
        final String[] url = new String[1];
        final boolean[] done = new boolean[1];
        final DiscoveryListener dl = new DiscoveryListener() {
            public void deviceDiscovered(RemoteDevice d, DeviceClass cod) {}
            public void servicesDiscovered(int transID, ServiceRecord[] recs) {
                for (int i = 0; i < recs.length && url[0] == null; i++) {
                    try {
                        url[0] = recs[i].getConnectionURL(
                                ServiceRecord.NOAUTHENTICATE_NOENCRYPT, false);
                    } catch (Throwable t) {
                        Logx.w("bt", "获取服务URL失败: " + t);
                    }
                }
            }
            public void serviceSearchCompleted(int transID, int respCode) {
                synchronized (lock) { done[0] = true; lock.notifyAll(); }
            }
            public void inquiryCompleted(int discType) {}
        };
        // 注意: searchServices 必须与 startInquiry 不在同一时间轴, 这里连接时已搜索完毕
        synchronized (lock) {
            int tid = LocalDevice.getLocalDevice().getDiscoveryAgent()
                    .searchServices(null, SPP_UUIDS, ri.dev, dl);
            long deadline = System.currentTimeMillis() + 15000;
            while (!done[0] && url[0] == null && System.currentTimeMillis() < deadline) {
                try { lock.wait(500); } catch (InterruptedException e) { break; }
            }
            if (url[0] == null) {
                try { LocalDevice.getLocalDevice().getDiscoveryAgent().cancelServiceSearch(tid); }
                catch (Throwable t) {}
            }
        }
        return url[0];
    }

    // ---------------- 读线程 ----------------

    private void readerLoop() {
        try {
            while (!closed) {
                String line = readHeaderLine();
                if (line == null) break; // EOF
                if (line.startsWith("PAGE|")) {
                    // 帧格式: PAGE|页码|总页数|字节数
                    int a = line.indexOf('|');
                    int b = line.indexOf('|', a + 1);
                    int c = line.indexOf('|', b + 1);
                    if (b > a && c > b) {
                        try {
                            final int pageNo = Integer.parseInt(line.substring(a + 1, b).trim());
                            final int total = Integer.parseInt(line.substring(b + 1, c).trim());
                            int len = Integer.parseInt(line.substring(c + 1).trim());
                            if (len >= 0) {
                                byte[] payload = readFully(len);
                                if (payload != null) {
                                    final String doc = new String(payload, 0, payload.length, "UTF-8");
                                    app.callSerially(new Runnable() {
                                        public void run() { app.onPage(pageNo, total, doc); }
                                    });
                                }
                            }
                        } catch (NumberFormatException e) {
                            Logx.e("bt", "PAGE 帧头解析失败: " + line);
                        }
                    }
                } else if (line.startsWith("IMGD|")) {
                    int len = parseLen(line, 5);
                    if (len >= 0) {
                        final byte[] data = readFully(len);
                        if (data != null) {
                            app.callSerially(new Runnable() {
                                public void run() { app.onImage(data); }
                            });
                        }
                    }
                } else if (line.startsWith("ERR|")) {
                    final String msg = line.substring(4);
                    app.callSerially(new Runnable() {
                        public void run() { app.onRelayError(msg); }
                    });
                } else {
                    Logx.w("bt", "未知帧(前40字): " + line.substring(0, Math.min(40, line.length())));
                }
            }
            Logx.i("bt", "读线程结束 (closed=" + closed + ")");
        } catch (Throwable t) {
            Logx.e("bt", "读线程异常: " + t);
        } finally {
            if (!closed && !userClosed) {
                closeQuiet();
                app.callSerially(new Runnable() {
                    public void run() { app.onDisconnected(); }
                });
            }
        }
    }

    /** 读一行 (帧头), 最长 512 字节 */
    private String readHeaderLine() throws IOException {
        byte[] buf = new byte[512];
        int len = 0;
        while (len < buf.length) {
            int b = in.read();
            if (b < 0) {
                return len == 0 ? null : new String(buf, 0, len, "UTF-8");
            }
            if (b == '\n') break;
            if (b == '\r') continue;
            buf[len++] = (byte) b;
        }
        return new String(buf, 0, len, "UTF-8");
    }

    private int parseLen(String line, int from) {
        try {
            return Integer.parseInt(line.substring(from).trim());
        } catch (Throwable t) {
            Logx.e("bt", "帧长度解析失败: " + line);
            return -1;
        }
    }

    private byte[] readFully(int len) throws IOException {
        if (len <= 0 || len > 512 * 1024) {
            Logx.e("bt", "帧长度非法: " + len);
            return null;
        }
        byte[] data = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(data, off, len - off);
            if (n < 0) throw new IOException("连接中断, 已读 " + off + "/" + len);
            off += n;
        }
        return data;
    }

    // ---------------- 发送 ----------------

    public synchronized void send(String s) {
        if (closed || out == null) return;
        try {
            byte[] data = s.getBytes("UTF-8");
            out.write(data);
            out.write('\n');
            out.flush();
        } catch (Throwable t) {
            Logx.e("bt", "发送失败: " + t);
        }
    }

    public void sendUrl(String url) { send("URL|" + url); }
    public void sendSearch(String q) { send("SEARCH|" + q); }
    public void sendImageRequest(String url) { send("IMG|" + url); }
    public void sendBye() { send("BYE"); }

    // ---------------- 关闭 ----------------

    public void close() {
        userClosed = true;
        closeQuiet();
    }

    private void closeQuiet() {
        closed = true;
        try { if (in != null) in.close(); } catch (Throwable t) {}
        try { if (out != null) out.close(); } catch (Throwable t) {}
        try { if (con != null) con.close(); } catch (Throwable t) {}
        in = null;
        out = null;
        con = null;
    }
}
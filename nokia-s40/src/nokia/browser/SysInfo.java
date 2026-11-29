package nokia.browser;

import java.util.Vector;

/**
 * 设备能力自检 (诊断用)。
 *
 * 只通过字符串类名 + System.getProperty 探测, 避免在类加载期直接引用
 * 本机不存在的 API 包 (否则静态验证阶段就会抛 NoClassDefFoundError)。
 */
public class SysInfo {

    /** JSR 规范里定义的标准系统属性, 有值即表示该可选包存在 */
    private static final String[][] PROPS = {
        {"蓝牙 JSR-82",     "bluetooth.api.version"},
        {"蓝牙 OBEX",       "obex.api.version"},
        {"文件 JSR-75",     "microedition.io.file.FileConnection.version"},
        {"PIM JSR-75",      "microedition.pim.version"},
        {"媒体 JSR-135",    "microedition.media.version"},
        {"定位 JSR-179",    "microedition.location.version"},
        {"消息 JSR-205",    "wireless.messaging.version"},
        {"3D JSR-184",      "microedition.m3g.version"},
        {"内容 JSR-211",    "microedition.content.version"},
        {"传感器 JSR-256",  "microedition.sensor.version"},
        {"支付 JSR-229",    "microedition.payment.version"},
    };

    /** 直接探测类是否可加载 */
    private static final String[][] CLASSES = {
        // 蓝牙 (JSR-82) —— 逐个探, 方便看清到底缺哪一层
        {"BT LocalDevice",       "javax.bluetooth.LocalDevice"},
        {"BT DiscoveryAgent",    "javax.bluetooth.DiscoveryAgent"},
        {"BT DiscoveryListener", "javax.bluetooth.DiscoveryListener"},
        {"BT RemoteDevice",      "javax.bluetooth.RemoteDevice"},
        {"BT ServiceRecord",     "javax.bluetooth.ServiceRecord"},
        // 通用连接
        {"StreamConnection",     "javax.microedition.io.StreamConnection"},
        {"HttpConnection",       "javax.microedition.io.HttpConnection"},
        {"SocketConnection",     "javax.microedition.io.SocketConnection"},
        {"CommConnection",       "javax.microedition.io.CommConnection"},
        {"UDPDatagram",          "javax.microedition.io.UDPDatagramConnection"},
        {"FileConnection",       "javax.microedition.io.file.FileConnection"},
        // 其他可选包
        {"PIM",                  "javax.microedition.pim.PIM"},
        {"Media Manager",        "javax.microedition.media.Manager"},
        {"GameCanvas",           "javax.microedition.lcdui.game.GameCanvas"},
        {"Graphics3D",           "javax.microedition.m3g.Graphics3D"},
        {"ContentHandler",       "javax.microedition.content.ContentHandler"},
        {"SensorManager",        "javax.microedition.sensor.SensorManager"},
        // 厂商私有 API (有则可能有替代蓝牙途径)
        {"Nokia UI DirectUtils", "com.nokia.mid.ui.DirectUtils"},
        {"Nokia Sound",          "com.nokia.mid.sound.Sound"},
        {"Samsung AudioClip",    "com.samsung.util.AudioClip"},
        {"Motorola Lighting",    "com.motorola.multimedia.Lighting"},
        {"Siemens Light",        "com.siemens.mp.game.Light"},
        {"DoCoMo Display",       "com.nttdocomo.ui.Display"},
    };

    /** 生成本机信息行 */
    public static Vector build() {
        Vector v = new Vector();

        v.addElement("== 系统 ==");
        v.addElement("机型: " + prop("microedition.platform"));
        v.addElement("配置: " + prop("microedition.configuration"));
        v.addElement("简表: " + prop("microedition.profiles"));
        v.addElement("编码: " + prop("microedition.encoding"));
        v.addElement("语言: " + prop("microedition.locale"));
        v.addElement("厂商: " + prop("microedition.manufacturer"));
        v.addElement("软件: " + prop("microedition.software"));
        try {
            Runtime rt = Runtime.getRuntime();
            v.addElement("内存: 总 " + (rt.totalMemory() / 1024) + "KB / 可用 "
                    + (rt.freeMemory() / 1024) + "KB");
        } catch (Throwable t) {
            v.addElement("内存: 读取失败");
        }

        v.addElement("");
        v.addElement("== 可选包属性 ==");
        for (int i = 0; i < PROPS.length; i++) {
            String val = prop(PROPS[i][1]);
            v.addElement(PROPS[i][0] + ": " + (val.length() == 0 ? "无" : val));
        }

        v.addElement("");
        v.addElement("== 类探测 ==");
        for (int i = 0; i < CLASSES.length; i++) {
            v.addElement(CLASSES[i][0] + ": " + (hasClass(CLASSES[i][1]) ? "有" : "无"));
        }

        v.addElement("");
        v.addElement("== 说明 ==");
        if (prop("bluetooth.api.version").length() == 0 && !hasClass("javax.bluetooth.LocalDevice")) {
            v.addElement("本机无 JSR-82, Java 程序无法使用蓝牙。");
            v.addElement("建议: 换有 JSR-82 的机型, 或先试装到机身内存。");
        } else {
            v.addElement("检测到蓝牙相关 API。若仍失败, 可能是权限或配对问题。");
        }
        return v;
    }

    private static String prop(String key) {
        try {
            String s = System.getProperty(key);
            return s == null ? "" : s;
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean hasClass(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
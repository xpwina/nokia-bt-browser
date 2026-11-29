package nokia.browser;

import java.util.Vector;

import javax.microedition.lcdui.Alert;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Choice;
import javax.microedition.lcdui.ChoiceGroup;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.midlet.MIDlet;

/**
 * 诺基亚蓝牙浏览器 MIDlet (MIDP 2.0 / CLDC 1.1 + JSR-82)
 * 流程: 搜索安卓设备 -> 连接 SPP -> 浏览网页(网址输入/搜索)
 */
public class NokiaBrowser extends MIDlet implements CommandListener {

    // 通用命令
    Command cmdExit;
    Command cmdBack;
    Command cmdConnect;
    Command cmdResearch;

    // Canvas 命令 (须在 BrowserCanvas 构造前初始化)
    Command cmdOpen;        // OK 打开选中链接
    Command cmdNextPage;    // 下一页
    Command cmdPrevPage;    // 上一页
    Command cmdOpenUrl;     // 输入网址
    Command cmdSearch;      // 搜索
    Command cmdAddBookmark; // 加书签
    Command cmdHistory;     // 历史
    Command cmdBookmarks;   // 书签
    Command cmdHome;        // 首页导航
    Command cmdRefresh;     // 刷新
    Command cmdBackNav;     // 后退
    Command cmdLog;         // 日志
    Command cmdDisconnect;  // 断开
    Command cmdExitApp;     // 退出

    // 历史/书签列表页命令
    Command cmdDelete;      // 删除
    Command cmdClear;       // 清空

    // 诊断
    Command cmdSysInfo;     // 设备信息

    // 日志页命令
    Command cmdLogClear;

    // 显示对象
    private BrowserCanvas canvas;
    private Form connectForm;
    private ChoiceGroup deviceList;
    private TextBox urlBox;
    private TextBox searchBox;
    private Form logForm;
    private Form histForm;
    private Form bmkForm;
    private ChoiceGroup histChoice;
    private ChoiceGroup bmkChoice;
    private Vector histEntries = new Vector();
    private Vector bmkEntries = new Vector();
    private String urlInput = "http://";
    private String searchInput = "";

    private BtLink bt;
    private Vector found = new Vector();
    private boolean connected = false;

    protected void startApp() {
        if (canvas == null) buildUi();
        // 首次启动时 getCurrent() 为 null; 从暂停恢复时保持原界面
        if (Display.getDisplay(this).getCurrent() == null) showConnect();
    }

    protected void pauseApp() {}

    protected void destroyApp(boolean unconditional) {
        Logx.i("midlet", "退出");
        if (bt != null) bt.close();
    }

    // ---------------- UI 构建 ----------------

    private void buildUi() {
        cmdExit = new Command("退出", Command.EXIT, 1);
        cmdBack = new Command("返回", Command.BACK, 1);
        cmdConnect = new Command("连接", Command.ITEM, 1);
        cmdResearch = new Command("重新搜索", Command.ITEM, 2);

        cmdOpen = new Command("打开", Command.OK, 1);
        cmdNextPage = new Command("下一页", Command.SCREEN, 2);
        cmdPrevPage = new Command("上一页", Command.SCREEN, 3);
        cmdOpenUrl = new Command("输入网址", Command.SCREEN, 4);
        cmdSearch = new Command("搜索", Command.SCREEN, 5);
        cmdAddBookmark = new Command("加书签", Command.SCREEN, 6);
        cmdHistory = new Command("历史", Command.SCREEN, 7);
        cmdBookmarks = new Command("书签", Command.SCREEN, 8);
        cmdHome = new Command("首页", Command.SCREEN, 9);
        cmdRefresh = new Command("刷新", Command.SCREEN, 10);
        cmdBackNav = new Command("后退", Command.BACK, 2);
        cmdLog = new Command("日志", Command.SCREEN, 11);
        cmdDisconnect = new Command("断开", Command.SCREEN, 12);
        cmdExitApp = new Command("退出", Command.EXIT, 8);

        cmdDelete = new Command("删除", Command.ITEM, 1);
        cmdClear = new Command("清空", Command.ITEM, 2);

        cmdSysInfo = new Command("设备信息", Command.ITEM, 3);

        cmdLogClear = new Command("清空", Command.ITEM, 2);

        canvas = new BrowserCanvas(this);
        connectForm = new Form("诺基亚蓝牙浏览器");
    }

    private void showConnect() {
        found = new Vector();
        connectForm.deleteAll();
        connectForm.append(new StringItem(null, "正在搜索蓝牙设备...\n(请先启动安卓端并保持亮屏)"));
        connectForm.removeCommand(cmdConnect);
        connectForm.removeCommand(cmdExit);
        connectForm.addCommand(cmdResearch);
        connectForm.addCommand(cmdSysInfo);
        connectForm.addCommand(cmdExit);
        connectForm.setCommandListener(this);
        Display.getDisplay(this).setCurrent(connectForm);
        connected = false;
        try {
            bt = new BtLink(this);
            bt.discover();
        } catch (Throwable t) {
            Logx.e("midlet", "蓝牙初始化失败: " + t);
            connectForm.append(new StringItem(null,
                    "\n蓝牙 API 初始化失败: " + t
                    + "\n本机缺少 JSR-82 蓝牙 API。"
                    + "\n可点「设备信息」查看本机支持的 Java 能力。"));
        }
    }

    // ---------------- 匿名回调 (BtLink 线程 -> UI 线程) ----------------

    void callSerially(Runnable r) {
        Display.getDisplay(this).callSerially(r);
    }

    void onDiscoverDone(Vector devices) {
        found = devices;
        connectForm.deleteAll();
        if (devices.size() == 0) {
            connectForm.append(new StringItem(null, "未找到蓝牙设备\n请确认安卓端蓝牙已打开"));
        } else {
            connectForm.append(new StringItem(null, "选择安卓手机后按 连接:"));
            deviceList = new ChoiceGroup(null, Choice.EXCLUSIVE);
            for (int i = 0; i < devices.size(); i++) {
                BtLink.RemoteInfo ri = (BtLink.RemoteInfo) devices.elementAt(i);
                deviceList.append(ri.name + " (" + ri.addr + ")", null);
            }
            connectForm.append(deviceList);
            connectForm.removeCommand(cmdConnect);
            connectForm.addCommand(cmdConnect);
        }
        connectForm.removeCommand(cmdResearch);
        connectForm.addCommand(cmdResearch);
        connectForm.removeCommand(cmdExit);
        connectForm.addCommand(cmdExit);
        Logx.i("ui", "设备列表已刷新: " + devices.size() + " 台");
    }

    void onConnected(BtLink.RemoteInfo ri) {
        connected = true;
        Logx.i("ui", "已连接: " + ri.name);
        canvas.setBt(bt);
        canvas.showWelcome();
        Display.getDisplay(this).setCurrent(canvas);
    }

    void onConnectFailed(String msg) {
        connected = false;
        Logx.w("ui", "连接失败: " + msg);
        showAlert("连接失败", msg);
    }

    void onDisconnected() {
        connected = false;
        canvas.onDisconnected();
        if (Display.getDisplay(this).getCurrent() == canvas) {
            showAlert("蓝牙已断开", "连接中断, 返回设备选择");
        }
        showConnect();
    }

    void onPage(int pageNo, int total, String doc) {
        if (!connected) return;
        canvas.onPage(pageNo, total, doc);
        if (Display.getDisplay(this).getCurrent() != canvas) {
            Display.getDisplay(this).setCurrent(canvas);
        }
    }

    void onImage(byte[] data) {
        if (!connected) return;
        canvas.onImage(data);
    }

    void onRelayError(String msg) {
        if (!connected) return;
        canvas.onRelayError(msg);
    }

    // ---------------- 输入框 ----------------

    private void showUrlInput() {
        urlBox = new TextBox("输入网址", urlInput, 300, TextField.URL);
        urlBox.addCommand(cmdOpen);
        urlBox.addCommand(cmdBack);
        urlBox.setCommandListener(this);
        Display.getDisplay(this).setCurrent(urlBox);
    }

    private void showSearchInput() {
        searchBox = new TextBox("搜索", searchInput, 100, TextField.ANY);
        searchBox.addCommand(cmdOpen);
        searchBox.addCommand(cmdBack);
        searchBox.setCommandListener(this);
        Display.getDisplay(this).setCurrent(searchBox);
    }

    private void showLog() {
        logForm = new Form("日志");
        String[] lines = Logx.last(30);
        for (int i = 0; i < lines.length; i++) {
            logForm.append(new StringItem(null, lines[i]));
        }
        if (lines.length == 0) logForm.append(new StringItem(null, "(暂无日志)"));
        logForm.addCommand(cmdBack);
        logForm.addCommand(cmdLogClear);
        logForm.setCommandListener(this);
        Display.getDisplay(this).setCurrent(logForm);
    }

    /** 设备能力自检页: 列出本机支持的 Java API, 便于定位机型限制 */
    private void showSysInfo() {
        final Displayable prev = Display.getDisplay(this).getCurrent();
        Form f = new Form("设备信息");
        Vector lines = SysInfo.build();
        for (int i = 0; i < lines.size(); i++) {
            f.append(new StringItem(null, (String) lines.elementAt(i)));
        }
        f.addCommand(cmdBack);
        f.setCommandListener(new CommandListener() {
            public void commandAction(Command c, Displayable d) {
                Display.getDisplay(NokiaBrowser.this)
                        .setCurrent(prev != null ? prev : connectForm);
            }
        });
        Display.getDisplay(this).setCurrent(f);
    }

    private void showAlert(String title, String msg) {
        Alert a = new Alert(title, msg, null, AlertType.INFO);
        a.setTimeout(2500);
        Display.getDisplay(this).setCurrent(a, connectForm);
    }

    // ---------------- 命令路由 ----------------

    public void commandAction(Command c, Displayable d) {
        if (c == cmdExit || c == cmdExitApp) {
            if (bt != null) bt.close();
            destroyApp(true);
            notifyDestroyed();
            return;
        }
        if (d == connectForm) {
            if (c == cmdResearch) {
                showConnect();
            } else if (c == cmdSysInfo) {
                showSysInfo();
            } else if (c == cmdConnect) {
                int idx = deviceList.getSelectedIndex();
                if (idx >= 0 && idx < found.size()) {
                    BtLink.RemoteInfo ri = (BtLink.RemoteInfo) found.elementAt(idx);
                    connectForm.deleteAll();
                    connectForm.append(new StringItem(null,
                            "正在连接 " + ri.name + " ...\n(首次连接请允许手机端配对请求)"));
                    bt.connectTo(ri);
                }
            }
            return;
        }
        if (d == canvas) {
            if (c == cmdOpen) {
                canvas.openSelected();
            } else if (c == cmdNextPage) {
                canvas.nextPage();
            } else if (c == cmdPrevPage) {
                canvas.prevPage();
            } else if (c == cmdOpenUrl) {
                showUrlInput();
            } else if (c == cmdSearch) {
                showSearchInput();
            } else if (c == cmdRefresh) {
                canvas.refresh();
            } else if (c == cmdAddBookmark) {
                canvas.addBookmark();
            } else if (c == cmdHistory) {
                showHistory();
            } else if (c == cmdBookmarks) {
                showBookmarks();
            } else if (c == cmdHome) {
                canvas.showWelcome();
            } else if (c == cmdBackNav) {
                canvas.backNav();
            } else if (c == cmdLog) {
                showLog();
            } else if (c == cmdSysInfo) {
                showSysInfo();
            } else if (c == cmdDisconnect) {
                Logx.i("ui", "用户断开蓝牙");
                if (bt != null) {
                    bt.sendBye();
                    bt.close();
                }
                connected = false;
                canvas.onDisconnected();
                showConnect();
            }
            return;
        }
        if (d == urlBox) {
            if (c == cmdOpen) {
                urlInput = urlBox.getString();
                Settings.save("lasturl", urlInput);
                canvas.loadUrl(urlInput);
                Display.getDisplay(this).setCurrent(canvas);
            } else if (c == cmdBack) {
                Display.getDisplay(this).setCurrent(canvas);
            }
            return;
        }
        if (d == searchBox) {
            if (c == cmdOpen) {
                searchInput = searchBox.getString();
                canvas.search(searchInput);
                Display.getDisplay(this).setCurrent(canvas);
            } else if (c == cmdBack) {
                Display.getDisplay(this).setCurrent(canvas);
            }
            return;
        }
        if (d == logForm) {
            if (c == cmdBack) {
                Display.getDisplay(this).setCurrent(canvas);
            } else if (c == cmdLogClear) {
                Logx.clear();
                showLog();
            }
            return;
        }
        if (d == histForm) {
            if (c == cmdOpen) {
                if (histChoice != null) {
                    int i = histChoice.getSelectedIndex();
                    if (i >= 0 && i < histEntries.size()) {
                        openEntry((Lists.Entry) histEntries.elementAt(i));
                    }
                }
            } else if (c == cmdClear) {
                Lists.clear(Lists.HIST);
                showHistory();
            } else if (c == cmdBack) {
                Display.getDisplay(this).setCurrent(canvas);
            }
            return;
        }
        if (d == bmkForm) {
            if (c == cmdOpen) {
                if (bmkChoice != null) {
                    int i = bmkChoice.getSelectedIndex();
                    if (i >= 0 && i < bmkEntries.size()) {
                        openEntry((Lists.Entry) bmkEntries.elementAt(i));
                    }
                }
            } else if (c == cmdDelete) {
                if (bmkChoice != null) {
                    int i = bmkChoice.getSelectedIndex();
                    if (i >= 0 && i < bmkEntries.size()) {
                        Lists.remove(Lists.BKMK, i);
                    }
                }
                showBookmarks();
            } else if (c == cmdClear) {
                Lists.clear(Lists.BKMK);
                showBookmarks();
            } else if (c == cmdBack) {
                Display.getDisplay(this).setCurrent(canvas);
            }
        }
    }

    // ---------------- 历史 / 书签列表 ----------------

    private void showHistory() {
        histForm = new Form("历史记录");
        histEntries = Lists.load(Lists.HIST);
        if (histEntries.size() == 0) {
            histForm.append(new StringItem(null, "(暂无历史)"));
            histChoice = null;
        } else {
            histChoice = new ChoiceGroup(null, Choice.EXCLUSIVE);
            for (int i = 0; i < histEntries.size(); i++) {
                Lists.Entry e = (Lists.Entry) histEntries.elementAt(i);
                histChoice.append(e.title + "\n" + BrowserCanvas.cut(e.url, 32), null);
            }
            histForm.append(histChoice);
        }
        histForm.addCommand(cmdOpen);
        histForm.addCommand(cmdClear);
        histForm.addCommand(cmdBack);
        histForm.setCommandListener(this);
        Display.getDisplay(this).setCurrent(histForm);
    }

    private void showBookmarks() {
        bmkForm = new Form("书签");
        bmkEntries = Lists.load(Lists.BKMK);
        if (bmkEntries.size() == 0) {
            bmkForm.append(new StringItem(null, "(暂无书签)\n浏览时用菜单\"加书签\"收藏当前页"));
            bmkChoice = null;
        } else {
            bmkChoice = new ChoiceGroup(null, Choice.EXCLUSIVE);
            for (int i = 0; i < bmkEntries.size(); i++) {
                Lists.Entry e = (Lists.Entry) bmkEntries.elementAt(i);
                bmkChoice.append(e.title + "\n" + BrowserCanvas.cut(e.url, 32), null);
            }
            bmkForm.append(bmkChoice);
        }
        bmkForm.addCommand(cmdOpen);
        bmkForm.addCommand(cmdDelete);
        bmkForm.addCommand(cmdClear);
        bmkForm.addCommand(cmdBack);
        bmkForm.setCommandListener(this);
        Display.getDisplay(this).setCurrent(bmkForm);
    }

    /** 从历史/书签打开条目; search: 前缀表示重新执行搜索 */
    private void openEntry(Lists.Entry e) {
        Display.getDisplay(this).setCurrent(canvas);
        if (e.url.startsWith("search:")) {
            canvas.search(e.url.substring(7));
        } else if (e.url.length() > 0) {
            canvas.loadUrl(e.url);
        }
    }
}
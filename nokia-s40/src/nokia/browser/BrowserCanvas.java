package nokia.browser;

import java.util.Hashtable;
import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/**
 * 浏览器画布: 按需求渲染 mini-HTML 元素
 *  - <a> 链接: 水平排列, 之间空 2 个空格, 放不下时换行 (示例: 图片 新闻 热点 八卦)
 *  - <img> 图片: 每个独占一行
 *  - <t> 文本: 每个独占一行 (过长自动折行)
 *  - <title> 标题: 粗体独占一行
 * 支持: ▲▼滚动, ◀▶切换链接, 中键打开链接
 */
public class BrowserCanvas extends Canvas {

    private static final int PAD = 3;
    private static final int LINK_GAP = 2;      // 链接之间空格数
    private static final int MAX_PAGE_IMAGES = 12;

    private NokiaBrowser app;

    // 页面数据
    private Vector elems = new Vector();           // MiniHtmlParser.Elem
    private Vector linkRects = new Vector();       // int[] {x, y, w, h}
    private Vector linkElems = new Vector();       // 与 linkRects 对应的 Elem
    private int selected = -1;
    private int scrollY = 0;
    private int contentH = 0;
    private String currentUrl = null;
    private String status = "未连接";
    private Vector history = new Vector();
    private int currentPage = 1;
    private int totalPages = 1;
    private boolean pageLoading = false;   // 页面请求在途, 防止重复触发自动翻页
    private long lastAutoNav = 0;          // 上次自动翻页时间, 做节流
    private String lastTitle = "";         // 当前页标题 (用于历史/书签)
    private String lastSearch = "";        // 最近一次搜索词 (搜索结果页当前 URL 为空时用)

    // 图片
    private Hashtable imgCache = new Hashtable();  // url -> Image
    private Hashtable imgFailed = new Hashtable(); // url -> Boolean(TRUE)
    private String pendingImgUrl = null;
    private boolean imgArrived = false;
    private final Object imgLock = new Object();
    private volatile boolean imgRun = false;
    private int pageSeq = 0;                       // 页面代次, 防止旧页图片串扰

    // 字体
    private Font fSmall = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    private Font fTitle = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_BOLD, Font.SIZE_MEDIUM);
    private int fh = fSmall.getHeight();
    private int titleH = fTitle.getHeight();

    public BrowserCanvas(NokiaBrowser app) {
        this.app = app;
        try { setFullScreenMode(true); } catch (Throwable t) {}
        addCommand(app.cmdOpen);
        addCommand(app.cmdNextPage);
        addCommand(app.cmdPrevPage);
        addCommand(app.cmdOpenUrl);
        addCommand(app.cmdSearch);
        addCommand(app.cmdAddBookmark);
        addCommand(app.cmdHistory);
        addCommand(app.cmdBookmarks);
        addCommand(app.cmdHome);
        addCommand(app.cmdRefresh);
        addCommand(app.cmdBackNav);
        addCommand(app.cmdLog);
        addCommand(app.cmdSysInfo);
        addCommand(app.cmdDisconnect);
        addCommand(app.cmdExitApp);
        setCommandListener(app);
    }

    // ---------------- 状态 ----------------

    void setBt(BtLink link) {
        this.bt = link;
    }

    void setStatus(String s) {
        status = s;
        repaint();
    }

    // ---------------- 页面加载 ----------------

    /** 欢迎/首页: 显示本地网站导航 */
    void showWelcome() {
        pageSeq++;
        elems = new Vector();
        addElem(MiniHtmlParser.T_TITLE, "诺基亚蓝牙上网导航", null);
        addElem(MiniHtmlParser.T_TEXT,
                "中键打开链接 ◀▶切换 ▲▼滚动 到底/顶自动翻页; 菜单: 输入网址/搜索/加书签/历史/书签等", null);
        for (int i = 0; i < NavData.NAV.length; i++) {
            String label = NavData.NAV[i][0];
            String url = NavData.NAV[i][1];
            if (url == null || url.length() == 0) {
                addElem(MiniHtmlParser.T_TITLE, label, null);
            } else {
                addElem(MiniHtmlParser.T_LINK, label, url);
            }
        }
        currentUrl = null;
        currentPage = 1;
        totalPages = 1;
        pageLoading = false;
        lastTitle = "";
        lastSearch = "";
        resetView();
        selected = 0;
        status = "首页导航: " + NavData.NAV.length + " 项";
        repaint();
    }

    private void addElem(int type, String text, String url) {
        MiniHtmlParser.Elem e = new MiniHtmlParser.Elem(type);
        e.text = text;
        e.url = url;
        elems.addElement(e);
    }

    /** 安卓端 PAGE 帧到达 (分页传输: 每帧为一页) */
    void onPage(int pageNo, int total, String doc) {
        Logx.i("ui", "收到第 " + pageNo + "/" + total + " 页, " + doc.length() + " 字节");
        pageSeq++;
        currentPage = pageNo;
        totalPages = total;
        pageLoading = false;
        elems = MiniHtmlParser.parse(doc);
        imgCache.clear();
        imgFailed.clear();
        resetView();
        String title = "";
        boolean hasLinks = false;
        for (int i = 0; i < elems.size(); i++) {
            MiniHtmlParser.Elem e = (MiniHtmlParser.Elem) elems.elementAt(i);
            if (e.type == MiniHtmlParser.T_TITLE && title.length() == 0) title = e.text;
            if (e.type == MiniHtmlParser.T_LINK) hasLinks = true;
        }
        // 页面加载完毕自动显示第一个链接的光标
        selected = hasLinks ? 0 : -1;
        String head = title.length() > 0 ? title : (currentUrl != null ? currentUrl : "");
        status = "第 " + pageNo + "/" + total + " 页 · " + cut(head, 22);
        if (pageNo == 1) {
            // 记录浏览历史 (仅在首页到达时记一次, 翻页/往返页不重复记)
            lastTitle = head;
            String u = currentUrl;
            if (u == null || u.length() == 0) {
                u = "search:" + (lastSearch.length() > 0 ? lastSearch : head);
            }
            Lists.add(Lists.HIST, u, lastTitle);
        }
        startImgLoader();
        repaint();
    }

    // ---------------- 分页翻页 ----------------

    void nextPage() {
        if (bt == null || !bt.isConnected()) {
            status = "未连接蓝牙";
            repaint();
            return;
        }
        if (currentPage >= totalPages) {
            status = "已是最后一页 (" + currentPage + "/" + totalPages + ")";
            repaint();
            return;
        }
        gotoPage(currentPage + 1);
    }

    void prevPage() {
        if (bt == null || !bt.isConnected()) {
            status = "未连接蓝牙";
            repaint();
            return;
        }
        if (currentPage <= 1) {
            status = "已是第一页";
            repaint();
            return;
        }
        gotoPage(currentPage - 1);
    }

    private void gotoPage(int p) {
        pageSeq++;
        pageLoading = true;
        elems = new Vector();
        imgCache.clear();
        imgFailed.clear();
        resetView();
        status = "加载第 " + p + "/" + totalPages + " 页...";
        repaint();
        bt.send("PGN|" + p);
    }

    static String cut(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "...";
    }

    // ---------------- 历史 / 书签 ----------------

    /** 把当前页加入书签 (搜索结果页用 search:关键词 作为记录) */
    void addBookmark() {
        String u = currentUrl;
        if (u == null || u.length() == 0) {
            if (lastSearch.length() == 0) {
                status = "没有可收藏的页面 (请先打开网址或搜索)";
                repaint();
                return;
            }
            u = "search:" + lastSearch;
        }
        String t = lastTitle.length() > 0 ? lastTitle : u;
        Lists.add(Lists.BKMK, u, t);
        status = "已加书签: " + cut(t, 18);
        Logx.i("ui", "加书签: " + u);
        repaint();
    }

    void onImage(byte[] data) {
        Image im = null;
        try {
            im = Image.createImage(data, 0, data.length);
        } catch (Throwable t) {
            Logx.w("img", "图片解码失败: " + t);
        }
        synchronized (imgLock) {
            if (im != null && pendingImgUrl != null) {
                imgCache.put(pendingImgUrl, im);
                Logx.i("img", "图片就绪: " + pendingImgUrl + " " + im.getWidth() + "x" + im.getHeight());
            } else if (pendingImgUrl != null && im == null) {
                imgFailed.put(pendingImgUrl, Boolean.TRUE);
            }
            imgArrived = true;
            imgLock.notifyAll();
        }
        repaint();
    }

    void onRelayError(String msg) {
        status = "中继错误: " + msg;
        pageLoading = false;
        Logx.w("ui", "中继错误: " + msg);
        repaint();
    }

    private void resetView() {
        selected = -1;
        scrollY = 0;
        linkRects.removeAllElements();
        linkElems.removeAllElements();
        stopImgLoader();
    }

    private void stopImgLoader() {
        imgRun = false;
        synchronized (imgLock) {
            pendingImgUrl = null;
            imgLock.notifyAll();
        }
    }

    // ---------------- 图片加载队列 ----------------

    private void startImgLoader() {
        if (imgRun) return;
        imgRun = true;
        new Thread(new Runnable() {
            public void run() { imgLoop(); }
        }, "img-loader").start();
    }

    private void imgLoop() {
        int mySeq = pageSeq;
        int loaded = 0;
        while (imgRun && mySeq == pageSeq) {
            String url = nextPendingImg();
            if (url == null || loaded >= MAX_PAGE_IMAGES) {
                imgRun = false;
                return;
            }
            loaded++;
            synchronized (imgLock) {
                pendingImgUrl = url;
                imgArrived = false;
            }
            if (bt == null || !bt.isConnected()) {
                imgRun = false;
                return;
            }
            bt.sendImageRequest(url);
            synchronized (imgLock) {
                long deadline = System.currentTimeMillis() + 15000;
                while (!imgArrived && imgRun && mySeq == pageSeq
                        && System.currentTimeMillis() < deadline) {
                    try { imgLock.wait(500); } catch (InterruptedException e) { break; }
                }
                if (!imgArrived) imgFailed.put(url, Boolean.TRUE);
                pendingImgUrl = null;
            }
            try { Thread.sleep(150); } catch (InterruptedException e) { break; }
        }
        imgRun = false;
    }

    private String nextPendingImg() {
        for (int i = 0; i < elems.size(); i++) {
            MiniHtmlParser.Elem e = (MiniHtmlParser.Elem) elems.elementAt(i);
            if (e.type != MiniHtmlParser.T_IMG) continue;
            if (imgCache.containsKey(e.url)) continue;
            if (imgFailed.containsKey(e.url)) continue;
            return e.url;
        }
        return null;
    }

    // ---------------- 导航 ----------------

    void loadUrl(String u) {
        String url = u.trim();
        if (url.length() == 0) return;
        if (url.indexOf("://") < 0) {
            if (url.indexOf(' ') >= 0) { search(url); return; }
            if (url.indexOf('.') < 0 && url.indexOf('/') < 0) { search(url); return; }
            url = "http://" + url;
        }
        pushHistory();
        currentUrl = url;
        pageSeq++;
        pageLoading = true;
        elems = new Vector();
        imgCache.clear();
        imgFailed.clear();
        resetView();
        status = "加载: " + url;
        repaint();
        if (bt != null && bt.isConnected()) {
            bt.sendUrl(url);
        } else {
            status = "未连接蓝牙";
        }
    }

    void search(String q) {
        String query = q.trim();
        if (query.length() == 0) return;
        pushHistory();
        currentUrl = null;
        lastSearch = query;
        pageSeq++;
        pageLoading = true;
        elems = new Vector();
        imgCache.clear();
        imgFailed.clear();
        resetView();
        status = "搜索: " + query;
        repaint();
        if (bt != null && bt.isConnected()) {
            bt.sendSearch(query);
        } else {
            status = "未连接蓝牙";
        }
    }

    void refresh() {
        if (currentUrl != null) {
            status = "刷新: " + currentUrl;
            pageLoading = true;
            repaint();
            if (bt != null && bt.isConnected()) bt.sendUrl(currentUrl);
            return;
        }
        if (bt != null && bt.isConnected() && elems.size() > 0) {
            status = "刷新失败: 无当前网址, 请输入网址";
        } else {
            status = "未连接蓝牙或无当前页面";
        }
        repaint();
    }

    void backNav() {
        if (history.size() == 0) {
            status = "没有后退历史";
            repaint();
            return;
        }
        String u = (String) history.elementAt(history.size() - 1);
        history.removeElementAt(history.size() - 1);
        currentUrl = u;
        pageSeq++;
        pageLoading = true;
        elems = new Vector();
        imgCache.clear();
        imgFailed.clear();
        resetView();
        status = "加载: " + u;
        repaint();
        if (bt != null && bt.isConnected()) bt.sendUrl(u);
    }

    private void pushHistory() {
        if (currentUrl != null) {
            history.addElement(currentUrl);
            while (history.size() > 15) history.removeElementAt(0);
        }
    }

    void onDisconnected() {
        bt = null;
        imgRun = false;
        pageLoading = false;
        status = "蓝牙已断开";
        repaint();
    }

    // ---------------- 渲染 ----------------

    protected void paint(Graphics g) {
        int W = getWidth();
        int H = getHeight();
        g.setColor(0xF8F8F8);
        g.fillRect(0, 0, W, H);

        // 顶部状态栏
        int headerH = fh + 4;
        g.setFont(fSmall);
        g.setColor(0x006633);
        g.drawString(status, PAD, 1, Graphics.TOP | Graphics.LEFT);
        g.setColor(0xCCCCCC);
        g.drawLine(0, headerH, W, headerH);

        g.setClip(0, headerH, W, H - headerH);
        int y = contentTop() - scrollY;

        linkRects.removeAllElements();
        linkElems.removeAllElements();
        int rowX = PAD;
        boolean rowHas = false;
        int linkIndex = 0;

        for (int i = 0; i < elems.size(); i++) {
            MiniHtmlParser.Elem e = (MiniHtmlParser.Elem) elems.elementAt(i);
            if (e.type == MiniHtmlParser.T_TITLE) {
                if (rowHas) { y = newline(y); rowHas = false; rowX = PAD; }
                g.setFont(fTitle);
                g.setColor(0x000000);
                g.drawString(e.text, PAD, y, Graphics.TOP | Graphics.LEFT);
                y += titleH + 2;
                g.setFont(fSmall);
            } else if (e.type == MiniHtmlParser.T_LINK) {
                g.setFont(fSmall);
                int w = fSmall.stringWidth(e.text);
                int gapW = fSmall.stringWidth(" ") * LINK_GAP;
                if (rowHas && rowX + w + gapW > W - PAD) {
                    y = newline(y);
                    rowX = PAD;
                    rowHas = false;
                }
                if (w > W - 2 * PAD) {
                    // 超长链接: 截断显示
                    if (rowHas) { y = newline(y); rowX = PAD; rowHas = false; }
                    String t = fitText(e.text, W - 2 * PAD, fSmall);
                    if (selected == linkIndex) {
                        g.setColor(0x006633);
                        g.fillRect(PAD, y, fSmall.stringWidth(t), fh);
                        g.setColor(0xFFFFFF);
                    } else {
                        g.setColor(0x0000CC);
                        g.drawRect(PAD - 1, y - 1, fSmall.stringWidth(t) + 2, fh + 2);
                    }
                    g.drawString(t, PAD, y, Graphics.TOP | Graphics.LEFT);
                    addHit(linkIndex, e, PAD, y, fSmall.stringWidth(t), fh);
                    y = newline(y);
                    rowX = PAD;
                    rowHas = false;
                    linkIndex++;
                    continue;
                }
                // 普通链接: 绘制并选色
                if (selected == linkIndex) {
                    g.setColor(0x006633);
                    g.fillRect(rowX - 1, y - 1, w + 2, fh + 2);
                    g.setColor(0xFFFFFF);
                } else {
                    g.setColor(0x0000CC);
                }
                g.drawString(e.text, rowX, y, Graphics.TOP | Graphics.LEFT);
                addHit(linkIndex, e, rowX, y, w, fh);
                rowX += w + gapW;
                rowHas = true;
                linkIndex++;
            } else if (e.type == MiniHtmlParser.T_IMG) {
                if (rowHas) { y = newline(y); rowHas = false; rowX = PAD; }
                Image im = (Image) imgCache.get(e.url);
                if (im != null) {
                    int iw = im.getWidth();
                    int ih = im.getHeight();
                    g.drawImage(im, PAD, y, Graphics.TOP | Graphics.LEFT);
                    y += ih + 2;
                } else {
                    int ph = fh * 2;
                    g.setColor(0xDDDDDD);
                    g.fillRect(PAD, y, W - 2 * PAD, ph);
                    g.setColor(0x666666);
                    g.drawString("图片加载中...", PAD + 4, y + (ph - fh) / 2,
                            Graphics.TOP | Graphics.LEFT);
                    if (!imgRun && bt != null && bt.isConnected()) startImgLoader();
                    y += ph + 2;
                }
                rowX = PAD;
                rowHas = false;
            } else if (e.type == MiniHtmlParser.T_TEXT) {
                if (rowHas) { y = newline(y); rowHas = false; rowX = PAD; }
                g.setFont(fSmall);
                g.setColor(0x222222);
                Vector lines = wrapText(e.text, W - 2 * PAD, fSmall);
                for (int k = 0; k < lines.size(); k++) {
                    g.drawString((String) lines.elementAt(k), PAD, y,
                            Graphics.TOP | Graphics.LEFT);
                    y += fh + 1;
                }
                y += 1;
                rowX = PAD;
                rowHas = false;
            }
        }

        contentH = y - contentTop() + scrollY;
        // 空页面提示
        if (elems.size() == 0) {
            g.setColor(0x888888);
            g.drawString("(无内容)", PAD, headerH + 4, Graphics.TOP | Graphics.LEFT);
        }

        g.setClip(0, 0, W, H);
        // 滚动条
        if (contentH > H - headerH) {
            int barH = (H - headerH) * (H - headerH) / contentH;
            if (barH < 8) barH = 8;
            int maxScroll = contentH - (H - headerH);
            int barY = headerH + (maxScroll > 0 ? scrollY * (H - headerH - barH) / maxScroll : 0);
            g.setColor(0xAAAAAA);
            g.fillRect(W - 3, barY, 3, barH);
        }
    }

    /** 内容区顶部偏移 (状态栏底部 + 2px 间距) */
    private int contentTop() {
        return fh + 6;
    }

    private void addHit(int linkIndex, MiniHtmlParser.Elem e, int x, int y, int w, int h) {
        int[] r = new int[4];
        r[0] = x;
        // y 是屏幕坐标, 转成布局坐标存储, 供 ensureSelectedVisible 等按未滚动坐标比较
        r[1] = y - contentTop() + scrollY;
        r[2] = w;
        r[3] = h;
        linkRects.addElement(r);
        linkElems.addElement(e);
    }

    private int newline(int y) {
        return y + fh + 2;
    }

    /** 超长文本按像素截断加省略号 */
    static String fitText(String s, int maxW, Font f) {
        if (f.stringWidth(s) <= maxW) return s;
        String ell = "...";
        int ew = f.stringWidth(ell);
        String t = s.substring(0, s.length() - 1);
        while (t.length() > 0 && f.stringWidth(t) + ew > maxW) {
            t = t.substring(0, t.length() - 1);
        }
        return t + ell;
    }

    static Vector wrapText(String s, int maxW, Font f) {
        Vector out = new Vector();
        if (s == null || s.length() == 0) return out;
        if (f.stringWidth(s) <= maxW) {
            out.addElement(s);
            return out;
        }
        String rest = s;
        while (rest.length() > 0) {
            if (f.stringWidth(rest) <= maxW) {
                out.addElement(rest);
                break;
            }
            // 二分找最大可放前缀
            int lo = 1, hi = rest.length(), best = 1;
            while (lo <= hi) {
                int mid = (lo + hi) / 2;
                if (f.stringWidth(rest.substring(0, mid)) <= maxW) {
                    best = mid;
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            int space = rest.lastIndexOf(' ', best);
            int cut = 0;
            if (space > best / 2) cut = space + 1;
            else cut = best;
            out.addElement(rest.substring(0, cut));
            rest = rest.substring(cut);
            if (rest.length() > 0 && rest.charAt(0) == ' ') rest = rest.substring(1);
        }
        return out;
    }

    // ---------------- 按键 ----------------

    protected void keyPressed(int keyCode) {
        keyAction(keyCode);
    }

    protected void keyRepeated(int keyCode) {
        keyAction(keyCode);
    }

    private void keyAction(int keyCode) {
        int ga = getGameAction(keyCode);
        if (ga == UP) {
            scrollBy(-fh * 2);
        } else if (ga == DOWN) {
            scrollBy(fh * 2);
        } else if (ga == LEFT) {
            selectBy(-1);
        } else if (ga == RIGHT) {
            selectBy(1);
        } else if (ga == FIRE) {
            openSelected();
        }
    }

    private void scrollBy(int dy) {
        int H = getHeight();
        int headerH = fh + 4;
        int maxScroll = contentH - (H - headerH);
        if (maxScroll < 0) maxScroll = 0;
        boolean atTop = (scrollY <= 0);
        boolean atBottom = (scrollY >= maxScroll);
        boolean hitTop = false;
        boolean hitBottom = false;
        scrollY += dy;
        if (scrollY < 0) { scrollY = 0; hitTop = true; }
        if (scrollY > maxScroll) { scrollY = maxScroll; hitBottom = true; }
        // 触顶/触底自动翻页: 仅在页面加载完成且节流窗口外触发一次
        long now = System.currentTimeMillis();
        if (!pageLoading && now - lastAutoNav > 500) {
            if (dy < 0 && hitTop && atTop && currentPage > 1) {
                lastAutoNav = now;
                Logx.i("ui", "触顶自动上一页-> 第 " + (currentPage - 1) + " 页");
                gotoPage(currentPage - 1);
                return;
            }
            if (dy > 0 && hitBottom && atBottom && currentPage < totalPages) {
                lastAutoNav = now;
                Logx.i("ui", "触底自动下一页-> 第 " + (currentPage + 1) + " 页");
                gotoPage(currentPage + 1);
                return;
            }
        }
        syncSelectionToViewport();
        repaint();
    }

    /**
     * 翻页后同步光标: 若选中链接已滚出视口, 自动切到视口内可见的链接,
     * 使中键打开 / ◀▶ 切换始终作用于用户能看到的链接
     */
    private void syncSelectionToViewport() {
        if (selected < 0 || linkRects.size() == 0) return;
        int H = getHeight();
        int headerH = fh + 4;
        int viewTop = scrollY - 1;
        int viewBottom = scrollY + (H - headerH) + 1;
        int[] r = (int[]) linkRects.elementAt(selected);
        // 当前选中链接仍在视口内则不动作
        if (r[1] >= viewTop && r[1] + r[3] <= viewBottom) return;
        for (int i = 0; i < linkRects.size(); i++) {
            int[] q = (int[]) linkRects.elementAt(i);
            if (q[1] >= viewTop && q[1] + q[3] <= viewBottom) {
                selected = i;
                return;
            }
        }
        // 视口内没有完整可见的链接: 选离视口最近的那个
        int best = -1;
        int bestDist = -1;
        for (int i = 0; i < linkRects.size(); i++) {
            int[] q = (int[]) linkRects.elementAt(i);
            int d;
            if (q[1] + q[3] < viewTop) {
                d = viewTop - (q[1] + q[3]);   // 在视口上方
            } else if (q[1] > viewBottom) {
                d = q[1] - viewBottom;         // 在视口下方
            } else {
                d = 0;                          // 部分可见
            }
            if (best < 0 || d < bestDist) {
                best = i;
                bestDist = d;
            }
        }
        if (best >= 0) selected = best;
    }

    private void selectBy(int delta) {
        if (linkRects.size() == 0) return;
        int next = selected + delta;
        if (next < 0) next = 0;
        if (next >= linkRects.size()) next = linkRects.size() - 1;
        selected = next;
        ensureSelectedVisible();
        repaint();
    }

    void openSelected() {
        if (selected >= 0 && selected < linkElems.size()) {
            MiniHtmlParser.Elem e = (MiniHtmlParser.Elem) linkElems.elementAt(selected);
            Logx.i("ui", "打开链接: " + e.url);
            loadUrl(e.url);
        } else if (linkRects.size() > 0) {
            selected = 0;
            ensureSelectedVisible();
            repaint();
        }
    }

    private void ensureSelectedVisible() {
        if (selected < 0 || selected >= linkRects.size()) return;
        int[] r = (int[]) linkRects.elementAt(selected);
        int H = getHeight();
        int headerH = fh + 4;
        // r.y 是未滚动坐标
        int viewTop = scrollY;
        int viewBottom = scrollY + (H - headerH);
        if (r[1] < viewTop) {
            scrollY = r[1] - 2;
        } else if (r[1] + r[3] > viewBottom) {
            scrollY = r[1] + r[3] - (H - headerH) + 2;
        }
        int maxScroll = contentH - (H - headerH);
        if (scrollY < 0) scrollY = 0;
        if (maxScroll > 0 && scrollY > maxScroll) scrollY = maxScroll;
    }

    // 由 MIDlet 注入
    BtLink bt;
}
package nokia.browser;

/**
 * 首页网站导航数据 (本地离线目录, 不消耗蓝牙流量)。
 * 格式: {名称, 网址} 为链接; {分类标题, null} 为分类。
 */
public class NavData {

    public static final String[][] NAV = {
        // ---- 常用门户 ----
        {"常用门户", null},
        {"百度", "https://www.baidu.com/"},
        {"新浪", "https://www.sina.com.cn/"},
        {"搜狐", "https://www.sohu.com/"},
        {"网易", "https://www.163.com/"},
        {"腾讯", "https://www.qq.com/"},
        {"凤凰网", "https://www.ifeng.com/"},
        {"央视网", "https://www.cctv.com/"},
        {"人民网", "http://www.people.com.cn/"},
        {"新华网", "http://www.xinhuanet.com/"},
        {"中华网", "https://www.china.com/"},
        {"环球网", "https://www.huanqiu.com/"},
        {"澎湃", "https://www.thepaper.cn/"},

        // ---- 搜索 ----
        {"搜索", null},
        {"百度", "https://www.baidu.com/"},
        {"必应", "https://cn.bing.com/"},
        {"谷歌", "https://www.google.com/"},
        {"搜狗", "https://www.sogou.com/"},
        {"360搜索", "https://www.so.com/"},
        {"神马", "https://m.sm.cn/"},
        {"夸克", "https://quark.sm.cn/"},
        {"DuckDuckGo", "https://duckduckgo.com/"},

        // ---- 新闻资讯 ----
        {"新闻资讯", null},
        {"今日头条", "https://www.toutiao.com/"},
        {"新浪新闻", "https://news.sina.com.cn/"},
        {"腾讯新闻", "https://news.qq.com/"},
        {"网易新闻", "https://news.163.com/"},
        {"搜狐新闻", "https://news.sohu.com/"},
        {"观察者网", "https://www.guancha.cn/"},
        {"中国新闻网", "https://www.chinanews.com.cn/"},
        {"参考消息", "http://www.cankaoxiaoxi.com/"},
        {"联合早报", "https://www.zaobao.com/"},
        {"BBC中文", "https://www.bbc.com/zhongwen/simp"},

        // ---- 社交社区 ----
        {"社交社区", null},
        {"微博", "https://weibo.com/"},
        {"贴吧", "https://tieba.baidu.com/"},
        {"知乎", "https://www.zhihu.com/"},
        {"豆瓣", "https://www.douban.com/"},
        {"小红书", "https://www.xiaohongshu.com/"},
        {"天涯社区", "http://www.tianya.cn/"},
        {"虎扑社区", "https://bbs.hupu.com/"},
        {"NGA论坛", "https://bbs.nga.cn/"},
        {"百度知道", "https://zhidao.baidu.com/"},
        {"QQ空间", "https://qzone.qq.com/"},

        // ---- 视频 ----
        {"视频", null},
        {"哔哩哔哩", "https://www.bilibili.com/"},
        {"优酷", "https://www.youku.com/"},
        {"爱奇艺", "https://www.iqiyi.com/"},
        {"腾讯视频", "https://v.qq.com/"},
        {"芒果TV", "https://www.mgtv.com/"},
        {"搜狐视频", "https://tv.sohu.com/"},
        {"西瓜视频", "https://www.ixigua.com/"},
        {"抖音", "https://www.douyin.com/"},
        {"快手", "https://www.kuaishou.com/"},
        {"AcFun", "https://www.acfun.cn/"},
        {"YouTube", "https://www.youtube.com/"},

        // ---- 音乐 ----
        {"音乐", null},
        {"网易云音乐", "https://music.163.com/"},
        {"QQ音乐", "https://y.qq.com/"},
        {"酷狗音乐", "https://www.kugou.com/"},
        {"酷我音乐", "https://www.kuwo.cn/"},
        {"咪咕音乐", "https://music.migu.cn/"},
        {"Spotify", "https://open.spotify.com/"},

        // ---- 购物 ----
        {"购物", null},
        {"淘宝", "https://www.taobao.com/"},
        {"天猫", "https://www.tmall.com/"},
        {"京东", "https://www.jd.com/"},
        {"拼多多", "https://www.pinduoduo.com/"},
        {"苏宁易购", "https://www.suning.com/"},
        {"唯品会", "https://www.vip.com/"},
        {"闲鱼", "https://www.goofish.com/"},
        {"当当", "http://www.dangdang.com/"},
        {"亚马逊中国", "https://www.amazon.cn/"},
        {"什么值得买", "https://www.smzdm.com/"},

        // ---- 财经 ----
        {"财经", null},
        {"东方财富", "https://www.eastmoney.com/"},
        {"新浪财经", "https://finance.sina.com.cn/"},
        {"雪球", "https://xueqiu.com/"},
        {"同花顺", "http://www.10jqka.com.cn/"},
        {"证券之星", "http://www.stockstar.com/"},
        {"财新网", "https://www.caixin.com/"},
        {"第一财经", "https://www.yicai.com/"},

        // ---- 科技 IT ----
        {"科技 IT", null},
        {"中关村在线", "https://www.zol.com.cn/"},
        {"太平洋电脑", "https://www.pconline.com.cn/"},
        {"IT之家", "https://www.ithome.com/"},
        {"cnBeta", "https://www.cnbeta.com.tw/"},
        {"36氪", "https://36kr.com/"},
        {"虎嗅", "https://www.huxiu.com/"},
        {"少数派", "https://sspai.com/"},
        {"果壳", "https://www.guokr.com/"},
        {"开源中国", "https://www.oschina.net/"},
        {"CSDN", "https://www.csdn.net/"},
        {"博客园", "https://www.cnblogs.com/"},
        {"GitHub", "https://github.com/"},
        {"StackOverflow", "https://stackoverflow.com/"},

        // ---- 体育 ----
        {"体育", null},
        {"虎扑", "https://www.hupu.com/"},
        {"直播吧", "https://www.zhibo8.cc/"},
        {"腾讯体育", "https://sports.qq.com/"},
        {"新浪体育", "https://sports.sina.com.cn/"},
        {"懂球帝", "https://www.dongqiudi.com/"},

        // ---- 汽车 ----
        {"汽车", null},
        {"汽车之家", "https://www.autohome.com.cn/"},
        {"易车", "https://www.yiche.com/"},
        {"太平洋汽车", "https://www.pcauto.com.cn/"},
        {"爱卡汽车", "https://www.xcar.com.cn/"},

        // ---- 游戏 ----
        {"游戏", null},
        {"游民星空", "https://www.gamersky.com/"},
        {"17173", "https://www.17173.com/"},
        {"游侠网", "https://www.ali213.net/"},
        {"3DM", "https://www.3dmgame.com/"},
        {"TapTap", "https://www.taptap.cn/"},
        {"4399游戏", "https://www.4399.com/"},
        {"电玩巴士", "https://www.tgbus.com/"},

        // ---- 小说漫画 ----
        {"小说漫画", null},
        {"起点中文网", "https://www.qidian.com/"},
        {"晋江文学城", "https://www.jjwxc.net/"},
        {"纵横中文网", "http://www.zongheng.com/"},
        {"红袖添香", "https://www.hongxiu.com/"},
        {"腾讯动漫", "https://ac.qq.com/"},
        {"B站漫画", "https://manga.bilibili.com/"},
        {"快看漫画", "https://www.kuaikanmanhua.com/"},

        // ---- 学习教育 ----
        {"学习教育", null},
        {"百度百科", "https://baike.baidu.com/"},
        {"维基百科", "https://zh.wikipedia.org/"},
        {"中国大学MOOC", "https://www.icourse163.org/"},
        {"网易公开课", "https://open.163.com/"},
        {"学堂在线", "https://www.xuetangx.com/"},
        {"可汗学院", "https://www.khanacademy.org/"},

        // ---- 健康医疗 ----
        {"健康医疗", null},
        {"丁香园", "https://www.dxy.cn/"},
        {"39健康网", "http://www.39.net/"},
        {"好大夫在线", "https://www.haodf.com/"},

        // ---- 军事 ----
        {"军事", null},
        {"铁血网", "http://www.tiexue.net/"},
        {"中华军事", "http://military.china.com/"},

        // ---- 房产 ----
        {"房产", null},
        {"链家", "https://www.lianjia.com/"},
        {"贝壳找房", "https://www.ke.com/"},
        {"安居客", "https://www.anjuke.com/"},

        // ---- 招聘 ----
        {"招聘", null},
        {"智联招聘", "https://www.zhaopin.com/"},
        {"前程无忧", "https://www.51job.com/"},
        {"BOSS直聘", "https://www.zhipin.com/"},

        // ---- 出行旅游 ----
        {"出行旅游", null},
        {"12306", "https://www.12306.cn/"},
        {"携程", "https://www.ctrip.com/"},
        {"去哪儿", "https://www.qunar.com/"},
        {"飞猪", "https://www.fliggy.com/"},
        {"高德地图", "https://www.amap.com/"},
        {"百度地图", "https://map.baidu.com/"},

        // ---- 生活服务 ----
        {"生活服务", null},
        {"美团", "https://www.meituan.com/"},
        {"大众点评", "https://www.dianping.com/"},
        {"饿了么", "https://www.ele.me/"},
        {"中国天气", "http://www.weather.com.cn/"},
        {"墨迹天气", "https://www.mojichina.com/"},
        {"快递100", "https://www.kuaidi100.com/"},
        {"中国政府网", "https://www.gov.cn/"},

        // ---- 邮箱 ----
        {"邮箱", null},
        {"QQ邮箱", "https://mail.qq.com/"},
        {"163邮箱", "https://mail.163.com/"},
        {"126邮箱", "https://mail.126.com/"},
        {"139邮箱", "https://mail.10086.cn/"},

        // ---- 翻译学习 ----
        {"翻译", null},
        {"百度翻译", "https://fanyi.baidu.com/"},
        {"有道翻译", "https://fanyi.youdao.com/"},

        // ---- 国外网站 ----
        {"国外网站", null},
        {"Google", "https://www.google.com/"},
        {"维基百科", "https://zh.wikipedia.org/"},
        {"YouTube", "https://www.youtube.com/"},
        {"X(Twitter)", "https://x.com/"},
        {"Facebook", "https://www.facebook.com/"},
        {"Instagram", "https://www.instagram.com/"},
        {"Reddit", "https://www.reddit.com/"},
        {"Tumblr", "https://www.tumblr.com/"},
        {"GitHub", "https://github.com/"},
        {"BBC", "https://www.bbc.com/"},
        {"CNN", "https://www.cnn.com/"},
        {"路透社", "https://www.reuters.com/"},
        {"雅虎", "https://www.yahoo.com/"},
        {"亚马逊(美)", "https://www.amazon.com/"},
        {"eBay", "https://www.ebay.com/"},
    };
}
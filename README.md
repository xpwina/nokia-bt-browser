# 诺基亚蓝牙浏览器 (Nokia S40 + Android 蓝牙中继)

用安卓手机当"猫"，让诺基亚 S40 老手机通过**蓝牙串口 (SPP)** 上网。
安卓端负责抓取网页并精简 HTML，诺基亚端负责解析标签并渲染——专为 S40 小屏幕设计的轻量浏览器。

```
┌──────────────┐  蓝牙 SPP (RFCOMM, UUID 0x1101)  ┌─────────────────────┐
│ 诺基亚 S40    │ ◄══════════════════════════════► │ 安卓手机（中继）      │
│ MIDlet 浏览器 │   URL/SEARCH/IMG 命令 →          │  SPP 服务端          │
│ 解析<a><img><t>│ ◄── PAGE(精简HTML)/IMGD(JPEG)     │  HTTP 抓取+HTML精简  │
└──────────────┘                                   └──────────┬──────────┘
                                                              ▼
                                                         互联网 (HTTP)
```

## 目录结构

```
nokia-bt-browser/
├── android-relay/                  # 安卓中继端 (Android Studio 工程)
│   ├── app/src/main/java/com/nokrelay/
│   │   ├── MainActivity.java       # 界面: 启动服务/可被发现/搜索模板/日志
│   │   ├── RelayServer.java        # 蓝牙 SPP 服务端 (accept/命令处理/回帧)
│   │   ├── Http.java               # HTTP 抓取 + GBK/UTF-8 探测 + 图片缩放
│   │   ├── MiniHtml.java           # HTML 精简器 (只留 a/img/文本, 实体解码转义)
│   │   └── Logx.java               # 日志: logcat + 文件 + 界面
│   └── app/src/main/...            # 清单/布局/资源 (minSdk 21 = Android 5.0)
└── nokia-s40/                      # 诺基亚端 (J2ME: MIDP 2.0 / CLDC 1.1 / JSR-82)
    ├── MANIFEST.MF  client.jad     # 描述文件 (含蓝牙权限声明)
    ├── build.sh                    # 打包脚本
    └── src/nokia/browser/
        ├── NokiaBrowser.java       # MIDlet 主类 (设备搜索/连接/命令路由)
        ├── BtLink.java             # 蓝牙客户端 (Inquiry + 服务搜索 + 读线程)
        ├── MiniHtmlParser.java     # 精简 HTML 解析器 (title/a/img/t 四标签)
        ├── BrowserCanvas.java      # 渲染画布 (链接横排/图片文本新行/滚动选链接)
        ├── Settings.java           # RMS 设置 (记住设备/网址)
        └── Logx.java               # 日志: 内存环形缓冲 + RMS + System.out
```

## 蓝牙协议

诺基亚 → 安卓（UTF-8 行，`\n` 结尾）：

| 命令 | 含义 |
|---|---|
| `HELO|标识` | 握手 |
| `URL|http://...` | 请求网页（安卓端精简+分页后先回第 1 页） |
| `SEARCH|关键词` | 搜索（安卓端套用搜索模板生成网址） |
| `PGN|页码` | 请求某一页（分页传输翻页） |
| `IMG|http://...` | 请求图片二进制 |
| `BYE` | 断开 |

安卓 → 诺基亚（长度前缀帧，`\n` 与字节流）：

| 帧 | 含义 |
|---|---|
| `PAGE|<页码>\|<总页数>\|<字节数>\n<精简HTML>` | 一页内容：`<title>` `<a href>` `<img src>` `<t>` 四种标签 |
| `IMGD|<字节数>\n<JPEG>` | 已缩放到宽 ≤176 的 JPEG |
| `ERR|<信息>\n` | 错误信息 |

### 分页传输系统

- 安卓端把精简后的 mini-HTML 按行边界切成每页约 2400 字符的若干页（`MiniHtml.paginate`，
  不拆断任意一行，空内容生成占位页），并缓存全部页
- **整页内容无字节上限**：精简结果不再截断（超长文本按词边界折成多行，不丢内容），
  抓取上限 4MB；单帧仍只有几千字节，诺基亚小内存（1~2MB 堆）不受影响
- 抓取新网址后自动发送第 1 页；诺基亚端用「下一页/上一页」发 `PGN|<n>` 按需取页（越界自动收敛）
- 诺基亚端状态栏显示 `第 x/y 页 · 标题`；每页独立管理图片加载与滚动光标
- 好处：单帧不超过几千字节，诺基亚小内存（1~2MB 堆）不再一次性挤入整页 96KB 内容，
  也避免了大帧在蓝牙串口上长时间占用导致的卡顿

## 诺基亚端显示规则（按需求实现）

- `<a>` 链接：水平排列，中间空 2 个空格，一行放不下自动换行，如 `图片 新闻 热点 八卦`
- `<img>` 图片：每个独占一行
- `<t>` 文本：每段独占一行（过长按像素折行）
- `<title>` 标题：粗体独占一行
- 操作：▲▼滚动、◀▶切换链接、中键打开；左软键菜单含 下一页/上一页/输入网址/搜索/刷新/后退/日志/断开

## 机型兼容性

| 机型 | 平台 | 结果 |
|---|---|---|
| Nokia C1-02 等 S40 | Nokia S40 | 正常，搜索/连接/浏览可用 |
| OPPO 功能机 | MTK MAUI | 不可用，见下 |

MTK MAUI 机型的实测结论（v1.6.0 设备信息页）：

- 系统属性 `bluetooth.api.version=1.1`、`obex.api.version=1.1` 都存在，
  但 `javax.bluetooth.*` 五个类（LocalDevice / DiscoveryAgent / DiscoveryListener /
  RemoteDevice / ServiceRecord）在运行时全部加载失败，抛 `NoClassDefFoundError`。
  这是按"权限域"开放可选包的行为，未签名 MIDlet 被挡。
- 自签名（RSA 1024 / SHA1，jad 带证书链与 `MIDlet-Jar-RSA-SHA1`）后安装时
  直接报「Java 应用程序安全认证失败」，该机型不接受自签名证书，只能走 CA 签发证书。
- 可用的替代能力：`HttpConnection`、`SocketConnection`、`CommConnection`、
  `FileConnection`（JSR-75 1.0）、PIM、Media、Nokia UI API。

## 构建

### 1. 安卓中继端（Android 5.0 ~ 最新版本）

- 方式 A（Android Studio）：打开 `android-relay/` 目录，等待 Gradle 同步后 `Build > Build APK`
- 方式 B（命令行，无需 Gradle）：
  ```sh
  cd android-relay
  ANDROID_HOME=/path/to/sdk ./build-apk.sh    # 产出 ../dist/nokia-relay-debug.apk
  ```
  脚本用 SDK 自带工具链：`aapt2 → javac → d8 → zipalign → apksigner`。
  需要 **JDK 17**（d8 不支持 JDK 8；JDK 21+ 编译的字节码会被 build-tools 34 的 d8 拒绝）
- 兼容性：`minSdk 21 / targetSdk 34`；Android 11- 自动申请定位权限、Android 12+ 自动申请
  `BLUETOOTH_CONNECT/SCAN`；全部使用经典蓝牙 RFCOMM，不依赖 BLE

### 2. 诺基亚端（Series 40）

- 一条命令即可，无需安装 WTK：
  ```sh
  cd nokia-s40
  ./build.sh          # 产出 NokiaBrowser.jar + client.jad（自动同步 Jar-Size）
  ```
  脚本会：编译 `tools/stubs` 里的 JSR-82 桩 → 用 JDK 8 编译 MIDlet →
  ProGuard 预校验 → 打包 → 回填 jad 尺寸。首次运行自动从 Maven Central
  下载 `microemu-midp` 与 `proguard-base` 到 `.cache/`
- 需要 **JDK 8**（JDK 9+ 已不支持 `-source 1.4`），可用 `JAVA8_HOME=/path/to/jdk8` 指定
- **必须预校验（preverify）**：CLDC 的 KVM 只接受带 `StackMap` 属性的类文件。
  直接用 javac+jar 打出来的包，手机打开时会报
  `java/lang/VerifyError: nokia/browser/NokiaBrowser`。
  `build.sh` 用 ProGuard 的 `-microedition` 完成该步骤（已验证可写入 StackMap）
- 安装：诺基亚 PC 套件 / 蓝牙 OBEX 把 `client.jad` 与 `NokiaBrowser.jar` 传到手机，
  手机文件管理器打开 jad 即安装
- 机型要求：支持 JSR-82（Bluetooth API）与 CLDC 1.1 的 S40（如 6300/6500/5200/5310 等）
- 注意：本工程源码严格按 CLDC 1.1/MIDP 2.0 语法编写（无泛型/无增强 for 等）

### 3. 自签名安装包（MTK / OPPO 等按权限域管控 API 的机型）

有些机型系统里登记了 `bluetooth.api.version`，但未签名的 MIDlet 加载
`javax.bluetooth.*` 会抛 `NoClassDefFoundError`（可选包按"权限域"开放）。
签名后可进入第三方受信域，可能获得 JSR-82 访问权：

```sh
cd nokia-s40
./sign.sh      # 产出 dist/signed/NokiaBrowser.jar + client.jad
```

脚本会生成自签名证书（RSA 1024 / SHA1，老机型兼容性最好）、签名 jar，
并在 jad 中写入 `MIDlet-Certificate-1-1` 与 `MIDlet-Jar-RSA-SHA1`。

> 若签名版仍无法加载蓝牙，说明该机型把 JSR-82 限制在厂商/运营商域，
> 只能换机或用离线模式。

## 发布（GitHub Release）

推送 `v*` 标签即自动构建两端产物并创建 Release（见 [.github/workflows/release.yml](.github/workflows/release.yml)）：

```sh
git tag v1.5.0
git push origin v1.5.0
```

工作流会：
1. 用 JDK 8 构建诺基亚 jar/jad（含 StackMap 预校验）
2. 用 SDK + JDK 17 构建并签名 APK
3. 创建 Release，附上 `nokia-relay-debug.apk`、`NokiaBrowser.jar`、`client.jad`

也可以手动发布：

```sh
gh release create v1.5.0 dist/nokia-relay-debug.apk dist/NokiaBrowser.jar dist/client.jad \
  --title "诺基亚蓝牙浏览器 v1.5.0" --notes "..."
```

## 使用流程

1. 安卓手机打开中继 App → 「启动服务」→ 「可被发现」→ 保持亮屏
   （可先改搜索引擎模板，默认百度 `https://www.baidu.com/s?wd=%s`，必应用
   `https://cn.bing.com/search?q=%s`）
2. 诺基亚打开浏览器 → 自动搜索蓝牙设备 → 选中安卓手机 → 「连接」
   （首次会弹出配对请求，两边都确认）
3. 连接成功显示欢迎页；「输入网址」直接上网，「搜索」跳搜索引擎
4. 网页里的图片会自动通过蓝牙逐张传输（每页最多 12 张，安卓端已缩放到 176 宽 JPEG）

## 日志系统

- **安卓端**：logcat（tag `NokiaRelay`）+ 文件 `Android/data/com.nokrelay/files/nokia-relay.log`（>512KB 自动截断）+ 界面绿色日志窗口（实时滚动）
- **诺基亚端**：内存环形缓冲（最近 100 条）+ RMS 持久化（最近 200 条）+ `System.out`（模拟器控制台可见）；手机上用「日志」菜单查看（可清空）
- 两端日志都带时间戳和级别（I/W/E），关键路径（连接/命令/页面大小/图片大小/耗时）全覆盖

## 已知限制

- 不支持 JS/Cookie/表单/HTTPS 证书异常站点；部分重度 JS 站点可能无正文（可改用搜索引擎结果页进入）
- 图片经安卓中转缩放，速度受蓝牙速率限制
- 无页面缓存、无多标签；网页抓取上限 4MB（HTTP 层保护性上限，正文内容不再截断）
# 博客管理器 · 升卿

给 Hexo 博客配的**纯原生 Android 客户端 + 管理台**：在手机上看文章、写文章、管评论、发说说、聊私信、审投稿、改站点，不套 WebView，也不跳浏览器。

界面是纸墨朱红的「升卿」风格，内置 8 套可切换的主题与 3 款内置字体（无衬线 / 衬线 / 等宽，GB2312 全字集）。

当前版本 **2.1.8**（versionCode 278）。

## 功能

**写作与发布**
- 文章列表：按文集分组、关键词搜索、下拉刷新、DiffUtil 精确更新不闪屏；进页面先用上次缓存铺一遍，再静默刷新
- 阅读页：原生 Markdown 渲染（标题、列表、引用、表格、代码块、图片、音视频），支持离线缓存与阅读足迹
- 编辑器：新建 / 修改文章，本地草稿每 25 秒自动保存、退到后台再存一次，实时字数
- 附件：图片、音视频、PDF 等直接上传到仓库 `source/files/`，正文插入链接
- 投稿与审核：编辑视角投稿，博主视角审核（通过 / 驳回并写原因）

**互动**
- 评论管理：按文章汇总、置顶、删除、回复，角色授权（博主 / 编辑）
- 说说（动态）：发布、配图、评论、点赞
- 私信与群聊：会话列表、消息收发、未读角标、图片与文件
- 追更与关注：关注列表、用户主页、投稿通知

**站点**
- 站点后台：文章 / 说说 / 评论 / 投稿的集中管理入口
- 主题与部署：读取仓库 `themes/`，切换主题、触发 GitHub Actions 构建、查看最近构建
- 检查更新：读本仓库 Release，四线程 `Range` 并行下载，直接拉起系统安装器

**外观**
- 8 套主题，每套按自己的设计语汇改形状，不只是换色：

  | 主题 | 卡片形状 | 语汇 |
  | --- | --- | --- |
  | 云蓝 | 16dp 圆角 | 冷灰底 + 电光蓝雾，玻璃面 |
  | 纯白 | 8dp 圆角 | 无雾、细灰边、近黑强调 |
  | 纯黑 | 18dp 圆角 | 真黑底 + 深灰玻璃，夜里省电 |
  | 留白 | 24dp 圆角 | 最大留白，底部玻璃坞 |
  | 钢笔 | **直角** | 直角纸块 + 2dp 墨框 + 右下硬投影 |
  | 铅印 | 2dp | 近直角 + 左侧暗朱条 + 衬线字 |
  | 终端 | **直角** | 全直角 + 左侧荧光绿条 + 等宽字 |
  | 果冻 | 22dp 圆角 | 大圆角果冻感，按钮全胶囊 |

- 三款内置字体随主题切换，主题、正文、异步列表、弹窗四处都跟着变；也可在设置里切回系统字体
- 字体是常用字子集（三款共 5.2MB，覆盖 GB2312 全部汉字与界面用字）；极少见的生僻字会回退系统字体
- 支持按时段自动换主题（白天 / 夜间各一套）

**稳定性**
- 网络统一单例客户端（连接池复用、可选 HTTP / SOCKS5 代理），断网即时失败、查询请求自动重试一次
- 后台任务统一线程池调度，异常统一进运行日志，不再「点了没反应」
- 运行日志与崩溃日志都可在「设置 · 关于」里查看、复制、清空；崩溃时自动附上崩溃前 60 条运行记录
- 列表图片三级缓存（内存 / 磁盘 / 圆角结果），滚动时延迟加载；图片磁盘缓存走 OkHttp 的 64MB 上限自动淘汰
- 正文缓存上限 24MB，超了按最久未写淘汰，不会自己长大；设置里的「清理缓存」数字含正文与图片两部分，可一次清干净

## 构建

环境要求：

- JDK 17
- Android SDK Platform 34、Build-Tools 34.0.0（`minSdk 24`）
- Gradle 8.7（仓库自带 wrapper，直接 `./gradlew`）

```bash
# 一条命令：+1 versionCode、写入 versionName、编译、apksigner 校验、复制到上级目录
./build.sh 2.1.8
```

产物：`博客管理器_v2.1.8.apk`（单一构建，与旧版签名一致，可覆盖安装）。

**两个渠道，同一份源码**

| 渠道 | 后端配置 | 发布到 | 资产名（必须一字不差） |
| --- | --- | --- | --- |
| 公开（去后端） | `local.properties` 里 `blogadmin.comments.*`、`blogadmin.supabase.anon` 全部留空 | `zxcv10336/blog-manager-android` | `BlogManager-latest.apk` |
| 自用（带后端） | 填上自己的 CloudBase / Supabase | `zxcv10336/blog-manager-selfuse` | `BlogManager-with-backend.apk` |

公开包出包前务必确认 `local.properties` 里后端是空的：包内只要带上后端地址或项目标识，就等于把私有服务入口发出去了。自用包绝不能发到公开仓库。

官网「下载客户端」按钮固定指向
`https://github.com/zxcv10336/blog-manager-android/releases/latest/download/BlogManager-latest.apk`，
所以每次发版资产名必须保持 `BlogManager-latest.apk`，改名会让线上按钮直接 404。

`release.sh` 已按这套规则重写：`./release.sh 2.1.9` 会编译、校验公开包里没有后端地址、提交版本号、再发到公开仓库。

### 签名

仓库**不包含**任何密钥库与口令。正式包在项目根目录的 `local.properties`（已被 `.gitignore` 忽略）里写：

```properties
sdk.dir=/path/to/android-sdk
blogadmin.keystore.path=../keystore/blogadmin.jks
blogadmin.keystore.password=你的口令
blogadmin.key.alias=blogadmin
```

或者只设环境变量：

```bash
export BLOGADMIN_KEYSTORE_PASSWORD=你的口令
```

没有密钥库时 `build.sh` 会自动生成一个（口令写进本地 `local.properties`，不会提交）。首次安装后请备份密钥库，否则后续版本无法覆盖安装。

## 网络与代理

默认直连 GitHub。部分网络下 `github.com` / `api.github.com` 会超时或被重置，可在「部署 · 高级设置 · 网络代理」里填本机代理：

```text
http://127.0.0.1:7890       # Clash / Surge 等 HTTP 代理
socks5://127.0.0.1:10808    # v2rayNG 等 SOCKS5 代理
```

所有请求（登录、读写仓库、检查更新、下载安装包）都会走这条代理。设置里的「网络诊断」会分别检查域名 DNS、443 端口与 HTTPS 状态，方便判断是域名被拦、端口不通还是代理没生效。

`api` 字段支持改成自建的 GitHub API 反向代理（如 Cloudflare Worker），Token 依然只在请求头里透传。

## 隐私

- 所有配置（仓库、分支、Token、站点地址）只存在本机 `SharedPreferences`
- Token 用 AES 加密后存储，不上传任何服务器
- 运行日志、崩溃日志、缓存文件均只在本机，可随时清空
- 不含统计、广告、推送 SDK；网络请求只发生在 GitHub API、Release 下载与自建中转服务

## 目录结构

```
app/src/main/java/io/github/zxcv10336/blogadmin/
├── Api.java          GitHub REST 封装（离线快失败、GET 重试、错误归类）
├── Net.java          网络出口单例（连接池、代理）
├── Work.java         后台线程池（统一调度，异常进运行日志）
├── Soft.java         运行日志（内存环形 + 异步落盘）
├── Crash.java        崩溃现场
├── Model.java        数据模型层（评论/通知/投稿/私信/群组/通话/说说）
├── Comments.java     评论与社交通讯服务（继承 Model，外部照旧写 Comments.Item）
├── Prefs.java        本机配置与草稿
├── Cache.java        磁盘 KV 缓存
├── Skin.java         主题令牌与明暗
├── Neue.java         主题形状引擎（圆角、描边、硬投影、装饰条）
├── Fonts.java        内置字体分发
├── Md.java           原生 Markdown 渲染
├── ReadActivity.java 阅读页
├── EditActivity.java 编辑器
├── MainActivity.java 主界面（文章 / 精选 / 动态）
└── ui/               列表、卡片、图片、设置等
```

## License

[MIT](LICENSE)

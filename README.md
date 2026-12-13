# 博客管理器

一个纯原生 Android 博客管理客户端，给自己的 Hexo 博客用：在手机上看文章、写文章、改文章、切换主题、触发部署，也能直接在应用内检查更新并安装新版本。

不套 WebView、不做网页跳转，界面是纸墨朱红的「升卿」风格（纸色 `#FBFAF6`、墨色 `#18181B`、朱红 `#B3342B`）。

## 功能

- **文章列表**：按文集分组、关键词搜索、下拉刷新，DiffUtil 精确更新不闪屏
- **阅读页**：原生 Markdown 渲染（标题、列表、引用、代码块、图片、链接、音视频跳转）
- **编辑器**：新建 / 修改文章，本地草稿自动保存
- **主题**：读取仓库 `themes/` 目录，查看、切换主题
- **部署**：GitHub 工作流触发构建，查看最近构建记录
- **登录**：支持 GitHub OAuth 设备码登录与个人访问令牌（Token）
- **评论**：基于 GitHub Discussions 的文章评论，阅读页内直接查看与发表，与站点 giscus 共用同一批讨论
- **检查更新**：读取本仓库 Release，发现新版本后四线程 Range 并行下载，直接拉起系统安装器

## 更新机制

应用启动时会静默检查一次（6 小时内不重复），设置页里也可以手动「检查更新」。

检查地址固定为：

```
https://api.github.com/repos/<UPDATE_OWNER>/<UPDATE_REPO>/releases/latest
```

`UPDATE_OWNER` / `UPDATE_REPO` 是 `app/build.gradle` 里的 `BuildConfig` 字段。**Fork 之后请改成你自己的仓库**，否则会去检查本项目的更新。

发布新版本时：

1. 递增 `versionCode` / `versionName`；
2. 打 tag（如 `v1.11.0`）并创建 Release；
3. 把签好名的 `.apk` 作为 Release 资产上传（文件名任意，以 `.apk` 结尾即可）。

下载器会先探测文件大小，再开 4 条连接按 `Range` 分段写同一个文件，最后校验文件头是否为 ZIP；服务器不支持分段时自动回退单连接下载。

## 构建

环境要求：

- JDK 17
- Android SDK Platform 34、Build-Tools 34.0.0
- Gradle 8.7（仓库自带 wrapper，直接 `./gradlew` 即可）

```bash
./gradlew assemblePersonalRelease   # 自用渠道
./gradlew assembleOssRelease        # 开源渠道

# 或使用打包脚本：一条命令出两个渠道的包
./build.sh 1.12.0
```

产物命名：

- `博客管理器_自用_v1.12.0.apk`
- `博客管理器_开源_v1.12.0.apk`

两个渠道代码完全一致、签名一致，只差默认配置：

| 渠道 | 默认仓库/站点 | 用途 |
| --- | --- | --- |
| `personal` | 读取 `local.properties` 里的 `blogadmin.owner/repo/site` | 自己日常使用，首次打开就已配好 |
| `oss` | 全部为空，首次打开引导配置 | 发布到 GitHub Release 给其他人 |

个人默认值不会写进源码，`oss` 包里也不包含任何个人博客地址。

发布开源包：

```bash
./release.sh 1.12.0
```

脚本会自动递增版本号、编译两个渠道、提交 `build.gradle`、推送，并把**开源包**作为 Release 资产上传（自用包只留在本地）。

### 签名配置

仓库**不包含**任何密钥库和口令。想打正式包，在项目根目录的 `local.properties`（已被 `.gitignore` 忽略）里写：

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

没有密钥库时 `build.sh` 会自动生成一个（口令写入本地 `local.properties`，不会提交）。首次安装后请备份密钥库，否则后续版本无法覆盖安装。

## 网络与代理

应用默认直连 GitHub。部分网络下 `github.com` / `api.github.com` 会超时或被重置，可在「部署 → 高级设置 → 网络代理」里填入本机代理：

```text
http://127.0.0.1:7890       # Clash / Surge 等 HTTP 代理
socks5://127.0.0.1:10808    # v2rayNG 等 SOCKS5 代理
```

保存后所有请求（登录、读写仓库、检查更新、下载安装包）都会走这条代理。设置页的「网络诊断」会分别检查两个域名的 DNS、443 端口和 HTTPS 状态，便于判断是域名被拦、端口不通还是代理没生效。

`api` 字段也支持改成自建的 GitHub API 反向代理地址（例如 Cloudflare Worker），Token 依然只在请求头里透传。

## 隐私

- 所有配置（仓库、分支、Token、站点地址）只存在本机 `SharedPreferences`；
- Token 用 AES 加密后存储，不上传任何服务器；
- 应用不含统计、广告、推送 SDK，唯一的网络请求是 GitHub API 与 Release 下载。

## 目录结构

```
app/src/main/java/io/github/zxcv10336/blogadmin/
├── Api.java            GitHub REST 封装
├── UpdateManager.java  版本检查 + 多线程下载
├── UpdateDialog.java   更新弹窗
├── Md.java             原生 Markdown 渲染
├── ReadActivity.java   阅读页
├── EditActivity.java   编辑器
├── ThemeActivity.java  主题管理
├── DeployActivity.java 部署与构建记录
└── ui/                 首页、列表、设置等
```

## License

[MIT](LICENSE)

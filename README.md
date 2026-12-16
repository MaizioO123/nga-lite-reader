# NGA 浏览器（NgaLite）

一个 Android 端的 NGA 论坛**只读浏览器**，用 Kotlin + Jetpack Compose 实现。不是 NGA 官方 App，也不修改 NGA 的任何数据。

[![Android CI](https://github.com/MaizioO123/nga-lite-reader/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/MaizioO123/nga-lite-reader/actions/workflows/build.yml)

> **只读说明：** 本项目只有浏览功能，**没有发帖、回复、点赞、签到、私信、投票、编辑资料等任何写操作**。登录仅用于读取需要登录的帖子和搜索，不会代替你执行发帖、签到等行为。

- 下载：[GitHub Releases](https://github.com/MaizioO123/nga-lite-reader/releases/latest)
- 包名：`com.ngalite.reader`
- 版本：`1.3.2`（versionCode 14）
- 最低系统：Android 8.0（minSdk 26），targetSdk 36

![首页](docs/screenshot-home.png)

## 功能

- 版块：常用版块宫格、全部版块目录（按分组、支持搜索）、我的收藏版块（自动换行，无需横向滑动）
- 浏览历史：首页和帖子列表顶栏都有历史图标（搜索左侧），自动记录最近看过的 200 个帖子，按最近浏览排序、同帖去重；支持按标题/版块搜索，可一键清空
- 帖子列表顶栏移除了重复的「跳页」文字，跳页统一走底部分页栏的页码文字
- 帖子列表：标题、作者、回复数、最后回复时间、锁定/推荐/附件标记；翻页、跳页、刷新；从帖子返回时保留页码和滚动位置
- 分页栏：上一页/下一页图标保留，左右整侧区域可点击翻页；中间页码为纯文字，点击文字跳页，不再绘制胶囊背景
- 搜索：全站 / 当前版块内搜索帖子，需要登录（NGA 要求注册用户且威望大于 0）；结果可翻页
- 帖子详情：BBCode 渲染（粗体/斜体/下划线/删除线/颜色/字号/引用/列表/表格/折叠/链接/表情/图片）、楼层、作者、时间、点赞数、修改记录、楼中楼
- 分享：帖子页顶栏一键复制当前帖子链接，自动带当前页码；复制后可粘贴到聊天/浏览器
- 大帖兜底：个别帖子 NGA 返回的 JSON 会被截断，自动改用 HTML 页面解析，并从截断响应里恢复作者名
- 排版：每层楼改成独立圆角卡片，增加楼间距、正文行高和段间距；引用/表格/折叠内容也加了内边距
- 图片：正文用中图/缩略图省流量；全屏查看优先加载原图，原图失败回退中图；同一 URL 的并发加载会合并，正文和引用不会重复下载；图片缓存默认上限 200 MB，可在设置 50–2000 MB 调整，超限按最近访问时间淘汰最久的缓存；双指缩放、双击放大、同帖多图左右切换
- GIF：正文和全屏查看器都会播放动画（`android.graphics.Movie`，兼容 Android 8+）
- 直链视频：`.mp4 / .webm / .m4v / .mov` 用 `TextureView + MediaPlayer` 内嵌播放，带播放/暂停/进度条；保存视频改为流式下载到临时文件再写相册，不会把大视频整段读进内存
- 保存：图片/GIF 优先保存原图，原图失败回退中图，保存到 `Pictures/NGA 轻读`；视频保存到 `Movies/NGA 轻读`（Android 10+ 走 MediaStore，Android 8/9 申请存储权限）
- 外链：B 站/优酷/微博等非直链视频保持为链接，点击跳系统浏览器
- 外观：默认深色主题 + 蓝色强调色，深色模式正文用低亮度灰白；可在设置切换跟随系统/浅色/深色；正文字号调节

## 明确不做的功能

- 发帖、编辑、删除
- 回复、引用回复、楼中楼回复
- 点赞、评分、投票
- 签到、任务、威望/币相关操作
- 私信、提醒、关注/粉丝
- 修改头像、签名、个人资料

如果后续需要这些功能，应该由 NGA 官方客户端或其他获授权的客户端提供；本项目只负责阅读。

## 登录与 Cookie

登录在 App 内用 NGA 官方登录页完成（扫码或账号密码皆可），App **只拿 Cookie，不保存账号密码**。

- Cookie 使用 Android Keystore 中的 AES-GCM key 加密，存在 App 私有 `SharedPreferences` 的 `cookie_enc`，不保存明文
- 退出登录会同时清掉 App Cookie 和 WebView Cookie 罐（`CookieManager.removeAllCookies` + `flush`）
- 保存/播放媒体时，只对 `nga.cn` / `ngabbs.com` / `178.com` 域名附带 Cookie，避免泄露给外部图床或视频站
- 旧版本的明文 `cookie` 会在首次读取时自动加密迁移并删除
- `allowBackup=false`，避免账号 Cookie 进入系统云备份；key 不参与备份，换机恢复或 key 失效时按未登录处理
- 登录页单独做了处理：抓取 `nuke/account_copy.html` 并注入一个最小 `window.__API` 桥，再 `loadDataWithBaseURL` 加载；否则 NGA 的登录壳在 WebView 里会白屏
- 登录成功后每 500ms 轮询 `CookieManager`，检测到数字 `ngaPassportUid` + `ngaPassportCid` 即保存并返回
- 设置里提供「手动导入 Cookie」作为兜底（WebView 登录异常时用），格式至少包含 `ngaPassportUid` 和 `ngaPassportCid`

> 发布包**不包含任何账号 Cookie**。首次安装需要你自己登录一次，或手动导入 Cookie。本项目不会上传 Cookie 到任何服务器。

## 构建

环境：

- JDK 17
- Android SDK Platform 36 + Build Tools 36.1.0
- Gradle Wrapper 9.9.3（项目自带）

```powershell
# debug
.\gradlew.bat --console=plain "-Pkotlin.compiler.execution.strategy=in-process" app:assembleDebug

# release（需要自己的 keystore，见下）
.\gradlew.bat --console=plain "-Pkotlin.compiler.execution.strategy=in-process" app:assembleRelease

# 单元测试
.\gradlew.bat --console=plain "-Pkotlin.compiler.execution.strategy=in-process" testDebugUnitTest
```

`local.properties` 里的 `sdk.dir` 指向本机 SDK，这个文件不提交。

## CI

`.github/workflows/build.yml` 在 push 到 `main`、PR 和手动触发时运行：

- `testDebugUnitTest`
- `lintDebug`
- `assembleDebug`
- 上传 `app-debug.apk` 作为 artifact

CI 不接触签名 key，也不会发布 release APK；正式包仍在本地用 `keystore.properties` 签名后上传 Release。

## 签名

仓库不包含签名 key。发布 APK 由维护者本地签名；如果你自己构建：

1. 复制 `keystore.properties.example` 为 `keystore.properties`
2. 把自己的 keystore 放到 `keystore/ngalite.jks`（或在 `app/build.gradle.kts` 里改路径）
3. 填入 `storePassword` / `keyAlias` / `keyPassword`

`keystore/`、`keystore.properties` 都在 `.gitignore` 里。没有 keystore 时 Gradle 仍能构建，但 release APK 未签名，不能直接安装。

发布证书 SHA-256：

```
fff9014fa93c1f7a66e2cf3b301eb0fd48af794595312a6a2d5ef46612d2cd82
```

## APK 架构说明

`NgaLite-1.3.2.apk` 是**通用包**，同时包含 ARM 和 x86 架构，不需要按设备另选安装包：

- `arm64-v8a`：大多数现代 Android 手机/平板
- `armeabi-v7a`：较老的 32 位 ARM 设备
- `x86` / `x86_64`：Android 模拟器、Chromebook 等

用 `aapt2 dump badging` 可以看到：

```text
native-code: 'arm64-v8a' 'armeabi-v7a' 'x86' 'x86_64'
```

所以同一个 APK 既能在 ARM 手机上装，也能在 x86 模拟器/Chromebook 上装；项目没有按 ABI 拆包。

## 安装

从 [Releases](https://github.com/MaizioO123/nga-lite-reader/releases/latest) 下载 `NgaLite-1.3.2.apk`，或：

```powershell
adb install -r NgaLite-1.3.2.apk
```

也可以把 APK 发到手机直接安装（需要允许「安装未知来源应用」）。

当前发布包校验：

```
SHA-256  25AAF69BFA845D5AFB2B4AD0F13EB4F042F0CB9A1AAED3F1873E05D889CDF637
```

## 已知边界

- **只读**：没有发帖、回复、点赞、签到、私信等写操作
- NGA 没有公开稳定的官方 API，本 App 走的是网页版接口；NGA 改版可能导致解析失效
- 直链视频之外的外链视频不做内嵌播放，统一跳浏览器
- HLS（`.m3u8`）暂不内嵌
- 登录页依赖 NGA 当前的 `account_copy.html` 结构；如果 NGA 改版，登录可能需要更新
- 内容版权归 NGA 及原作者所有，本 App 仅供个人浏览使用，不做商业分发

## 测试记录

- 单元测试 43 个：BBCode 解析、NGA JSON 解析、HTML 兜底解析、媒体类型判断、Cookie 解析、帖子链接拼装、浏览历史策略、缓存淘汰策略
- 模拟器实测：首页、版块列表、帖子详情、搜索、图片/GIF、原图查看、视频播放、图片/GIF 保存、视频保存、复制当前帖子链接、杀进程后 Cookie 持久化
- release APK 已用 `apksigner` 验签；并扫描确认不包含测试用的 Cookie/uid/昵称

## 目录

```
nga-lite/
├─ app/                     # Android 应用模块
│  ├─ src/main/java/com/ngalite/reader/
│  │  ├─ data/              # 网络、JSON/HTML 解析、Cookie、图片/媒体、保存
│  │  ├─ bbcode/            # BBCode 解析与表情表
│  │  └─ ui/                # Compose 界面
│  └─ src/test/             # JVM 单元测试 + 真实接口样本
├─ docs/                    # README 截图
├─ gradle/                  # Gradle Wrapper
├─ LICENSE                  # MIT（仅代码）
└─ README.md
```

## License

代码采用 [MIT License](LICENSE)。

App 图标/角色图不在 MIT 范围内；NGA 的帖子、图片、视频等内容版权归 NGA 及原作者，同样不在本项目许可范围内。

## 免责声明

本项目是非官方第三方客户端，与 NGA（艾泽拉斯国家地理）无隶属关系。所有帖子、图片、视频等内容版权归 NGA 及原作者所有。请遵守 NGA 社区规则，不要用本工具进行批量抓取、商业转载或其他侵犯版权/服务条款的行为。

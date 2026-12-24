# SnapTool（截图工具）

一个 Android 截图工具：悬浮球一键截屏，支持延时、图片编辑、水印和基于代码仓库的在线更新。

- 包名：`com.example.snaptool`
- 支持系统：Android 10 及以上（minSdk 29，targetSdk 35）
- 开发者：碎影（suiying112@outlook.com）

## 功能

- **悬浮球截图**：开启后悬浮球常驻屏幕，可拖动并自动吸附边缘，点击即可截屏。
- **延时截图**：0 / 1 / 3 / 5 秒。
- **保存格式**：PNG 或 JPEG，JPEG 质量可调（50–100）。
- **图片编辑**：裁剪、画笔、文字、马赛克，支持撤销、保存到相册和分享。
- **水印**：自定义文字 / 作者 / 时间 / 应用名，可多选；提供相机 / 简约 / 胶片 / 杂志四种风格，设置里带缩略图预览，点击选择。
- **最近截图**：主页展示最近截图，点击查看，长按删除。
- **关于作者**：显示版本、开发者与邮箱。
- **在线更新**：打开 App 时自动检查，发现新版本弹窗提示，可下载安装；关于页也可手动检查。更新源为 GitCode、GitHub、Gitee、GitLab、Gitea 的 Release，同版本时优先 GitCode。

## 权限

| 权限 | 用途 |
|---|---|
| 悬浮窗（SYSTEM_ALERT_WINDOW） | 显示悬浮球 |
| 通知（POST_NOTIFICATIONS） | 截图服务的前台通知 |
| 截屏授权（MediaProjection） | 每次开启时由系统弹窗授权 |
| 网络（INTERNET） | 检查更新、下载安装包 |
| 安装未知来源应用（REQUEST_INSTALL_PACKAGES） | 安装下载的更新包 |

截图保存在相册的 `Pictures/SnapTool/` 目录。

## 构建

需要 JDK 17 和 Android SDK（compileSdk 35）。

```bash
./gradlew assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 发布更新

应用会查询各仓库的最新 Release，取版本号最高的一个与当前版本比较（标签形如 `v1.1`）。发布新版本时，在任一仓库创建 Release，标签填写新版本号，并附上 APK 安装包即可。

## 仓库

| 平台 | 地址 |
|---|---|
| GitHub | https://github.com/3541753422/SnapTool |
| Gitee | https://gitee.com/fragmentary-shadow/SnapTool |
| GitCode | https://gitcode.com/suiying112/SnapTool |
| GitLab | https://gitlab.com/3541753422/snaptool |
| Gitea | https://gitea.com/suiying1120/SnapTool |

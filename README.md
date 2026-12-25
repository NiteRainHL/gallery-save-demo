# GallerySaveDemo

Android 10+ 免存储权限、无预览弹窗、直接写入系统相册并置顶的最小可验证 PoC。

## 当前配置
- Package Name: `com.example.gallerysavedemo`
- Album Folder: `Pictures/DemoGallerySave`
- Min SDK: `24` (Android 7.0)
- Target SDK: `34` (Android 14)

## 方式一：无需装 Android Studio，云端直接生成 APK（推荐）
1. 在 GitHub 新建一个仓库（Public 或 Private 均可）。
2. 将本目录所有文件（注意包含隐藏目录 `.github/workflows/build-apk.yml`）上传推送到 `main` 分支。
3. 打开仓库 **Actions** 页面等待约 2 分钟，点击最新完成的构建任务，在 **Artifacts** 区域直接下载 `app-debug.apk`。

## 方式二：使用 Android Studio 本地运行
1. 使用 Android Studio 打开本目录。
2. 等待 Gradle Sync 完成（会自动拉取 `androidx.exifinterface:exifinterface:1.3.7`）。
3. 连接 Android 10+ 真机直接点击 Run，或通过 `Build → Build Bundle(s) / APK(s) → Build APK(s)` 生成 APK。

## 重点验证场景
1. **选一张半年前/去年的旧图** → 点击「3. 直接保存到相册」→ 切回系统相册「最近项目/照片」：应静默多出一份并排在第一位，同时出现在 `DemoGallerySave` 相册中。
2. **拍一张照** → 点击「3. 直接保存到相册」→ 全程无权限弹窗、无确认框，直接进入相册第一位。
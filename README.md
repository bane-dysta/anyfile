# Any File Opener

一个极简 Android 应用：

- 在系统“打开方式 / Open with”列表中尽可能匹配任意文件。
- 接收到文件后判断是否为文本：
  - 文本文件：直接在应用中用文本浏览器显示。
  - 非文本文件：复制到用户可访问的 `Downloads/AnyFileOpener/` 目录，并显示保存位置。
- GitHub Actions 自动构建 debug APK，本地不需要安装 Android Studio、Gradle 或 Android SDK。

## 重要说明

Android 的“打开方式”匹配机制不是按“所有后缀”直接绑定，而是按 Intent 的 action、scheme、MIME type 等信息匹配。本项目在 `AndroidManifest.xml` 中使用：

```xml
<data android:mimeType="*/*" />
<data android:scheme="content" />
<data android:scheme="file" />
```

这是普通 Android 应用能做的最宽泛匹配。多数文件管理器通过 `ACTION_VIEW + */*` 或具体 MIME 打开文件时，本应用会出现在候选列表里。但如果某个文件管理器不发送标准 `ACTION_VIEW` intent，或者不暴露 MIME/URI，则系统可能不会展示本应用。

## 项目结构

```text
AnyFileOpener/
├── .github/workflows/build-apk.yml
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/example/anyfileopener/MainActivity.java
│       └── res/values/
│           ├── strings.xml
│           └── styles.xml
├── build.gradle
├── settings.gradle
├── gradle.properties
└── README.md
```

## 如何用 GitHub Actions 构建 APK

1. 在 GitHub 新建一个仓库。
2. 把本项目所有文件上传到仓库根目录。
3. 进入仓库的 **Actions** 页。
4. 选择 **Build APK** 工作流。
5. 点 **Run workflow**。
6. 构建完成后，在本次 workflow run 的 **Artifacts** 区域下载 `AnyFileOpener-debug-apk`。
7. 里面的 `app-debug.apk` 就是可安装 APK。

## 技术点

- 语言：Java
- 最低 Android 版本：Android 6.0 / API 23
- 目标 Android 版本：API 36
- 构建：Android Gradle Plugin 9.0.1 + Gradle 9.1.0 + JDK 17
- CI：GitHub Actions

## 文本判断逻辑

应用会按以下顺序判断：

1. 文件名 / 后缀是否属于常见文本格式，如 `txt`、`log`、`md`、`json`、`xml`、`html`、`csv`、`java`、`kt`、`py`、`sh` 等。
2. MIME 是否属于文本类，如 `text/*`、`application/json`、`application/xml`、`image/svg+xml` 等。
3. 对未知文件读取前 8KB 做简单二进制嗅探：包含 NUL 字节或大量控制字符时视为非文本。

文本读取支持：

- UTF-8
- UTF-8 BOM
- UTF-16 LE / BE BOM
- GB18030
- ISO-8859-1 兜底

为避免超大文件造成内存问题，文本浏览最多显示前 5MB。

## 非文本保存位置

Android 10 及以上：通过 `MediaStore Downloads` 保存到：

```text
Downloads/AnyFileOpener/<时间戳>_<原文件名>
```

Android 9 及以下：请求写入权限后保存到公共下载目录：

```text
/storage/emulated/0/Download/AnyFileOpener/<时间戳>_<原文件名>
```

# Any File Opener

一个面向 Android“未知后缀文件”的轻量查看器，尤其适合从微信等应用接收到的 `.cif`、`.gjf` 等纯文本文件。

## 现在可以做什么

- 尽可能出现在系统“打开方式 / Open with”列表中，直接接收微信、文件管理器等应用提供的 `content://` 文件 URI。
- 对已知文本扩展名、文本 MIME 和未知扩展名进行文本嗅探；`.cif`、`.gjf` 等科学文本格式已明确识别。
- 文本查看器支持：
  - 行号（默认开启，可关闭）。
  - 自动换行开关；关闭后可横向滚动查看超长行。
  - 一键“复制全文”。
  - “导出 TXT…”：调用 Android 系统文件保存器，可自行选择手机可见目录和文件名，输出 UTF-8 文本。
  - 文件编码与行数提示。
  - MIME、来源 URI 等内部信息不再直接占据主界面，只在“文件信息”中按需查看。
- 对判断为非文本的文件，仍会复制到用户可访问的 `Downloads/AnyFileOpener/` 目录。

## Android 文件打开机制说明

Android 的“打开方式”不是按所有文件后缀直接绑定，而主要按 Intent action、URI scheme 和 MIME type 匹配。本项目使用宽泛的：

```xml
<data android:mimeType="*/*" />
<data android:scheme="content" />
<data android:scheme="file" />
```

因此，只要来源应用愿意通过标准 `ACTION_VIEW` / `ACTION_SEND` 暴露 URI，本应用就可以尝试读取文件内容。若某个应用完全不向系统暴露文件 URI，则普通第三方应用无法绕过其沙箱直接读取。

## 文本判断与编码

判断顺序：

1. 文件名 / 后缀是否为常见文本格式（包括 `cif`、`gjf`）。
2. MIME 是否属于文本类型。
3. 对未知文件读取前 8 KB，按控制字符比例做二进制嗅探；UTF-16 BOM 会被识别为文本。

文本解码支持：UTF-8、UTF-8 BOM、UTF-16 LE/BE、GB18030、ISO-8859-1 兜底。

为避免超大文件占满内存，查看器最多读取前 5 MB。若发生截断，界面会明确提示；此时“复制全文”和“导出 TXT”实际针对当前 5 MB 预览内容。

## 导出 TXT

点击“导出 TXT…”后使用 Android Storage Access Framework (`ACTION_CREATE_DOCUMENT`)：

- 不依赖微信私有目录权限。
- 用户可以选择 Downloads、Documents、网盘文件提供器等系统可写位置。
- 输出统一为 UTF-8 `.txt`。

## 非文本文件保存位置

Android 10 及以上通过 MediaStore 保存到：

```text
Downloads/AnyFileOpener/<时间戳>_<原文件名>
```

Android 9 及以下在获得写入权限后保存到公共下载目录。

## 构建

- Java 17
- minSdk 23
- targetSdk / compileSdk 36
- Android Gradle Plugin 9.0.1
- GitHub Actions 中使用 Gradle 9.1.0 构建 debug APK

仓库已包含 `.github/workflows/build-apk.yml`。推送到 GitHub 后可从 Actions 的构建产物中下载 `app-debug.apk`。

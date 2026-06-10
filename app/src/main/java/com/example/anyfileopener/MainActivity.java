package com.example.anyfileopener;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int WRITE_PERMISSION_REQUEST = 1001;
    private static final int SAMPLE_BYTES = 8192;
    private static final int MAX_TEXT_BYTES = 5 * 1024 * 1024;
    private static final String OUTPUT_DIR = "AnyFileOpener";

    private LinearLayout root;
    private TextView titleView;
    private TextView infoView;
    private TextView bodyView;

    private Uri pendingCopyUri;
    private String pendingCopyName;
    private String pendingCopyMime;

    private static final Set<String> TEXT_EXTENSIONS = new HashSet<>(Arrays.asList(
            "txt", "text", "log", "md", "markdown", "json", "xml", "html", "htm", "xhtml",
            "css", "js", "mjs", "cjs", "ts", "tsx", "jsx", "csv", "tsv", "yaml", "yml",
            "ini", "cfg", "conf", "properties", "prop", "gradle", "java", "kt", "kts", "c",
            "cc", "cpp", "cxx", "h", "hpp", "cs", "py", "rb", "go", "rs", "php", "sh",
            "bash", "zsh", "fish", "bat", "cmd", "ps1", "sql", "rtf", "svg", "srt", "vtt",
            "smali", "pro", "toml", "env", "gitignore", "dockerfile", "makefile", "license"
    ));

    private static final Set<String> TEXT_FILE_NAMES = new HashSet<>(Arrays.asList(
            "readme", "license", "copying", "notice", "changelog", "makefile", "dockerfile", ".gitignore", ".env"
    ));

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupUi();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void setupUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(16));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        titleView = new TextView(this);
        titleView.setTextSize(20);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextIsSelectable(true);
        root.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        infoView = new TextView(this);
        infoView.setTextSize(13);
        infoView.setPadding(0, dp(8), 0, dp(12));
        infoView.setTextIsSelectable(true);
        root.addView(infoView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        ScrollView scrollView = new ScrollView(this);
        bodyView = new TextView(this);
        bodyView.setTextSize(14);
        bodyView.setTextIsSelectable(true);
        bodyView.setTypeface(Typeface.MONOSPACE);
        bodyView.setLineSpacing(0, 1.08f);
        scrollView.addView(bodyView, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        setContentView(root);
    }

    private void handleIntent(Intent intent) {
        Uri uri = findIncomingUri(intent);
        if (uri == null) {
            showHome();
            return;
        }

        String name = getDisplayName(uri);
        String mime = getMimeType(uri, name);
        showLoading("正在处理文件", fileSummary(name, mime, uri));

        new Thread(() -> {
            boolean text = isProbablyTextFile(uri, name, mime);
            runOnUiThread(() -> {
                if (text) {
                    openAsText(uri, name, mime);
                } else {
                    copyNonTextFile(uri, name, mime);
                }
            });
        }).start();
    }

    private Uri findIncomingUri(Intent intent) {
        if (intent == null) return null;

        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action)) {
            Uri data = intent.getData();
            if (data != null) return data;
        }

        if (Intent.ACTION_SEND.equals(action)) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) return (Uri) extra;
        }

        ClipData clipData = intent.getClipData();
        if (clipData != null && clipData.getItemCount() > 0) {
            return clipData.getItemAt(0).getUri();
        }

        return null;
    }

    private void showHome() {
        showMessage(
                "Any File Opener",
                "未接收到文件。\n\n请在系统文件管理器中选择任意文件，然后选择“打开方式”，再选择本应用。\n\n文本文件会直接以文本浏览器打开；非文本文件会复制到 Downloads/AnyFileOpener/ 并显示保存位置。",
                false
        );
    }

    private void showLoading(String title, String info) {
        titleView.setText(title);
        infoView.setText(info);
        bodyView.setTypeface(Typeface.DEFAULT);
        bodyView.setText("处理中…");
    }

    private void showMessage(String title, String body, boolean monospace) {
        titleView.setText(title);
        infoView.setText("");
        bodyView.setTypeface(monospace ? Typeface.MONOSPACE : Typeface.DEFAULT);
        bodyView.setText(body);
    }

    private void openAsText(Uri uri, String name, String mime) {
        showLoading("文本浏览器", fileSummary(name, mime, uri));
        new Thread(() -> {
            try {
                TextReadResult result = readText(uri);
                String info = fileSummary(name, mime, uri);
                if (result.truncated) {
                    info += "\n提示：文件超过 " + formatBytes(MAX_TEXT_BYTES) + "，这里只显示前 " + formatBytes(MAX_TEXT_BYTES) + "。";
                }
                String finalInfo = info;
                runOnUiThread(() -> {
                    titleView.setText(name);
                    infoView.setText(finalInfo);
                    bodyView.setTypeface(Typeface.MONOSPACE);
                    bodyView.setText(result.text);
                });
            } catch (Exception e) {
                runOnUiThread(() -> showMessage(
                        "无法以文本打开",
                        "读取失败：" + safeError(e) + "\n\n源 URI：\n" + uri,
                        false
                ));
            }
        }).start();
    }

    private void copyNonTextFile(Uri uri, String name, String mime) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingCopyUri = uri;
            pendingCopyName = name;
            pendingCopyMime = mime;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, WRITE_PERMISSION_REQUEST);
            return;
        }

        showLoading("非文本文件", "正在复制到用户可访问目录…\n" + fileSummary(name, mime, uri));
        new Thread(() -> {
            try {
                CopyResult result = copyToDownloads(uri, name, mime);
                runOnUiThread(() -> showMessage(
                        "复制完成",
                        "文件已复制到：\n" + result.userVisiblePath +
                                (TextUtils.isEmpty(result.contentUri) ? "" : "\n\n保存 URI：\n" + result.contentUri) +
                                "\n\n源文件：\n" + fileSummary(name, mime, uri),
                        false
                ));
            } catch (Exception e) {
                runOnUiThread(() -> showMessage(
                        "复制失败",
                        "错误：" + safeError(e) + "\n\n源 URI：\n" + uri,
                        false
                ));
            }
        }).start();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == WRITE_PERMISSION_REQUEST) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted && pendingCopyUri != null) {
                Uri uri = pendingCopyUri;
                String name = pendingCopyName;
                String mime = pendingCopyMime;
                pendingCopyUri = null;
                pendingCopyName = null;
                pendingCopyMime = null;
                copyNonTextFile(uri, name, mime);
            } else {
                showMessage("需要存储权限", "Android 9 及以下系统需要存储写入权限才能复制到公共 Downloads 目录。", false);
            }
        }
    }

    private CopyResult copyToDownloads(Uri source, String originalName, String mime) throws IOException {
        String outputName = timestampPrefix() + "_" + sanitizeFileName(originalName);
        if (TextUtils.isEmpty(mime)) mime = "application/octet-stream";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, outputName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + OUTPUT_DIR);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (target == null) throw new IOException("无法创建 Downloads 目标文件");

            try {
                copyStream(source, target);
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(target, values, null, null);
            } catch (IOException e) {
                resolver.delete(target, null, null);
                throw e;
            }

            return new CopyResult("Downloads/" + OUTPUT_DIR + "/" + outputName, target.toString());
        } else {
            File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File dir = new File(downloads, OUTPUT_DIR);
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建目录：" + dir.getAbsolutePath());
            File target = uniqueFile(dir, outputName);
            copyStreamToFile(source, target);
            return new CopyResult(target.getAbsolutePath(), Uri.fromFile(target).toString());
        }
    }

    private void copyStream(Uri source, Uri target) throws IOException {
        try (InputStream input = openInput(source); OutputStream output = getContentResolver().openOutputStream(target)) {
            if (input == null) throw new IOException("无法打开源文件输入流");
            if (output == null) throw new IOException("无法打开目标文件输出流");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            output.flush();
        }
    }

    private void copyStreamToFile(Uri source, File target) throws IOException {
        try (InputStream input = openInput(source); OutputStream output = new FileOutputStream(target)) {
            if (input == null) throw new IOException("无法打开源文件输入流");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            output.flush();
        }
    }

    private InputStream openInput(Uri uri) throws IOException {
        if (ContentResolver.SCHEME_FILE.equalsIgnoreCase(uri.getScheme())) {
            return new FileInputStream(new File(uri.getPath()));
        }
        return getContentResolver().openInputStream(uri);
    }

    private boolean isProbablyTextFile(Uri uri, String name, String mime) {
        if (looksTextByName(name)) return true;
        if (looksTextByMime(mime)) return true;
        if (looksBinaryByMime(mime)) return false;

        try {
            byte[] sample = readBytes(uri, SAMPLE_BYTES);
            return sample.length > 0 && bytesLookTextual(sample);
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean looksTextByName(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT).trim();
        if (TEXT_FILE_NAMES.contains(lower)) return true;

        String extension = extensionFromName(lower);
        return !TextUtils.isEmpty(extension) && TEXT_EXTENSIONS.contains(extension);
    }

    private boolean looksTextByMime(String mime) {
        if (mime == null) return false;
        String lower = mime.toLowerCase(Locale.ROOT);
        return lower.startsWith("text/")
                || lower.equals("application/json")
                || lower.equals("application/xml")
                || lower.equals("application/javascript")
                || lower.equals("application/x-javascript")
                || lower.equals("application/xhtml+xml")
                || lower.equals("application/yaml")
                || lower.equals("application/x-yaml")
                || lower.equals("application/sql")
                || lower.equals("application/x-sh")
                || lower.equals("application/x-www-form-urlencoded")
                || lower.equals("image/svg+xml")
                || lower.contains("+json")
                || lower.contains("+xml");
    }

    private boolean looksBinaryByMime(String mime) {
        if (mime == null) return false;
        String lower = mime.toLowerCase(Locale.ROOT);
        return lower.startsWith("image/")
                || lower.startsWith("audio/")
                || lower.startsWith("video/")
                || lower.equals("application/pdf")
                || lower.equals("application/zip")
                || lower.equals("application/x-zip-compressed")
                || lower.equals("application/x-7z-compressed")
                || lower.equals("application/x-rar-compressed")
                || lower.equals("application/gzip")
                || lower.equals("application/x-tar")
                || lower.equals("application/vnd.android.package-archive")
                || lower.startsWith("application/vnd.ms-")
                || lower.startsWith("application/vnd.openxmlformats-officedocument");
    }

    private boolean bytesLookTextual(byte[] bytes) {
        if (bytes.length == 0) return false;

        int suspiciousControl = 0;
        int checked = 0;
        for (byte value : bytes) {
            int b = value & 0xff;
            if (b == 0) return false;
            if (b < 0x20 && b != '\n' && b != '\r' && b != '\t' && b != '\f' && b != 0x08) {
                suspiciousControl++;
            }
            checked++;
        }
        return suspiciousControl <= Math.max(1, checked / 100);
    }

    private TextReadResult readText(Uri uri) throws IOException {
        byte[] bytes = readBytes(uri, MAX_TEXT_BYTES + 1);
        boolean truncated = bytes.length > MAX_TEXT_BYTES;
        if (truncated) {
            bytes = Arrays.copyOf(bytes, MAX_TEXT_BYTES);
        }
        return new TextReadResult(decodeText(bytes), truncated);
    }

    private byte[] readBytes(Uri uri, int maxBytes) throws IOException {
        try (InputStream input = openInput(uri); ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(maxBytes, 64 * 1024))) {
            if (input == null) throw new IOException("无法打开输入流");
            byte[] buffer = new byte[32 * 1024];
            int total = 0;
            int read;
            while ((read = input.read(buffer, 0, Math.min(buffer.length, maxBytes - total))) != -1) {
                output.write(buffer, 0, read);
                total += read;
                if (total >= maxBytes) break;
            }
            return output.toByteArray();
        }
    }

    private String decodeText(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xef && (bytes[1] & 0xff) == 0xbb && (bytes[2] & 0xff) == 0xbf) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xfe) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xfe && (bytes[1] & 0xff) == 0xff) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        }

        Charset[] candidates = new Charset[]{
                StandardCharsets.UTF_8,
                Charset.forName("GB18030"),
                StandardCharsets.UTF_16LE,
                StandardCharsets.UTF_16BE,
                StandardCharsets.ISO_8859_1
        };

        for (Charset charset : candidates) {
            try {
                CharsetDecoder decoder = charset.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT);
                return decoder.decode(ByteBuffer.wrap(bytes)).toString();
            } catch (CharacterCodingException ignored) {
                // Try the next charset.
            }
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private String getDisplayName(Uri uri) {
        String result = null;
        if (ContentResolver.SCHEME_CONTENT.equalsIgnoreCase(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) result = cursor.getString(index);
                }
            } catch (Exception ignored) {
                // Fall back below.
            }
        }

        if (TextUtils.isEmpty(result)) {
            String path = uri.getPath();
            if (!TextUtils.isEmpty(path)) {
                int slash = path.lastIndexOf('/');
                result = slash >= 0 ? path.substring(slash + 1) : path;
            }
        }

        if (TextUtils.isEmpty(result)) {
            result = "unnamed_file";
        }
        return sanitizeFileName(result);
    }

    private String getMimeType(Uri uri, String name) {
        String type = null;
        try {
            type = getContentResolver().getType(uri);
        } catch (Exception ignored) {
            // Fall back below.
        }

        if (TextUtils.isEmpty(type) || "application/octet-stream".equalsIgnoreCase(type)) {
            String extension = extensionFromName(name);
            if (!TextUtils.isEmpty(extension)) {
                String byExtension = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.toLowerCase(Locale.ROOT));
                if (!TextUtils.isEmpty(byExtension)) return byExtension;
            }
        }

        return TextUtils.isEmpty(type) ? "application/octet-stream" : type;
    }

    private String extensionFromName(String name) {
        if (TextUtils.isEmpty(name)) return "";
        String clean = name;
        int query = clean.indexOf('?');
        if (query >= 0) clean = clean.substring(0, query);
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        if (slash >= 0) clean = clean.substring(slash + 1);
        int dot = clean.lastIndexOf('.');
        if (dot < 0 || dot == clean.length() - 1) return "";
        return clean.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sanitizeFileName(String name) {
        if (TextUtils.isEmpty(name)) return "unnamed_file";
        String clean = name.replaceAll("[\\\\/:*?\"<>|\r\n]+", "_").trim();
        if (TextUtils.isEmpty(clean)) clean = "unnamed_file";
        if (clean.length() > 120) clean = clean.substring(0, 120);
        return clean;
    }

    private File uniqueFile(File dir, String name) {
        File candidate = new File(dir, name);
        if (!candidate.exists()) return candidate;

        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 10_000; i++) {
            candidate = new File(dir, base + "_" + i + ext);
            if (!candidate.exists()) return candidate;
        }
        return new File(dir, base + "_" + System.currentTimeMillis() + ext);
    }

    private String timestampPrefix() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    private String fileSummary(String name, String mime, Uri uri) {
        return "文件名：" + name + "\nMIME：" + mime + "\nURI：" + uri;
    }

    private String safeError(Exception e) {
        String message = e.getMessage();
        return TextUtils.isEmpty(message) ? e.getClass().getSimpleName() : message;
    }

    private String formatBytes(int bytes) {
        if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)) + " MB";
        if (bytes >= 1024) return (bytes / 1024) + " KB";
        return bytes + " B";
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static class TextReadResult {
        final String text;
        final boolean truncated;

        TextReadResult(String text, boolean truncated) {
            this.text = text;
            this.truncated = truncated;
        }
    }

    private static class CopyResult {
        final String userVisiblePath;
        final String contentUri;

        CopyResult(String userVisiblePath, String contentUri) {
            this.userVisiblePath = userVisiblePath;
            this.contentUri = contentUri;
        }
    }
}

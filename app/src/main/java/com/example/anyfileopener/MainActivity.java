package com.example.anyfileopener;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Layout;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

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
    private static final int CREATE_TEXT_REQUEST = 1002;
    private static final int SAMPLE_BYTES = 8192;
    private static final int MAX_TEXT_BYTES = 5 * 1024 * 1024;
    private static final String OUTPUT_DIR = "AnyFileOpener";

    private LinearLayout root;
    private TextView titleView;
    private TextView infoView;
    private LinearLayout actionBar;
    private TextView lineNumberView;
    private TextView bodyView;
    private HorizontalScrollView horizontalScroll;
    private Button wrapButton;
    private Button lineNumberButton;

    private boolean wrapEnabled = true;
    private boolean lineNumbersEnabled = true;

    private Uri currentFileUri;
    private String currentFileName;
    private String currentFileMime;
    private String currentText;
    private boolean currentTextTruncated;
    private String currentEncoding;

    private String pendingExportText;
    private boolean pendingExportTruncated;

    private Uri pendingCopyUri;
    private String pendingCopyName;
    private String pendingCopyMime;

    private static final Set<String> TEXT_EXTENSIONS = new HashSet<>(Arrays.asList(
            "txt", "text", "log", "md", "markdown", "json", "xml", "html", "htm", "xhtml",
            "css", "js", "mjs", "cjs", "ts", "tsx", "jsx", "csv", "tsv", "yaml", "yml",
            "ini", "cfg", "conf", "properties", "prop", "gradle", "java", "kt", "kts", "c",
            "cc", "cpp", "cxx", "h", "hpp", "cs", "py", "rb", "go", "rs", "php", "sh",
            "bash", "zsh", "fish", "bat", "cmd", "ps1", "sql", "rtf", "svg", "srt", "vtt",
            "smali", "pro", "toml", "env", "gitignore", "dockerfile", "makefile", "license",
            // Common scientific / chemistry text formats that are often sent with generic MIME types.
            "cif", "gjf", "xyz", "pdb", "mol", "sdf", "cube", "fchk"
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
        root.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Color.WHITE);

        titleView = new TextView(this);
        titleView.setTextSize(19);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(Color.rgb(32, 32, 32));
        titleView.setTextIsSelectable(true);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        root.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        infoView = new TextView(this);
        infoView.setTextSize(12);
        infoView.setTextColor(Color.rgb(100, 100, 100));
        infoView.setPadding(0, dp(5), 0, dp(7));
        root.addView(infoView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        HorizontalScrollView actionScroll = new HorizontalScrollView(this);
        actionScroll.setHorizontalScrollBarEnabled(false);
        actionScroll.setFillViewport(false);

        actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setGravity(Gravity.CENTER_VERTICAL);
        actionBar.setPadding(0, 0, 0, dp(7));
        actionScroll.addView(actionBar, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        Button copyButton = makeActionButton("复制全文");
        copyButton.setOnClickListener(v -> copyCurrentText());
        actionBar.addView(copyButton, actionButtonParams());

        Button exportButton = makeActionButton("导出 TXT…");
        exportButton.setOnClickListener(v -> exportCurrentText());
        actionBar.addView(exportButton, actionButtonParams());

        wrapButton = makeActionButton("");
        wrapButton.setOnClickListener(v -> {
            wrapEnabled = !wrapEnabled;
            applyWrapMode();
        });
        actionBar.addView(wrapButton, actionButtonParams());

        lineNumberButton = makeActionButton("");
        lineNumberButton.setOnClickListener(v -> {
            lineNumbersEnabled = !lineNumbersEnabled;
            applyLineNumberMode();
        });
        actionBar.addView(lineNumberButton, actionButtonParams());

        Button detailsButton = makeActionButton("文件信息");
        detailsButton.setOnClickListener(v -> showFileDetails());
        actionBar.addView(detailsButton, actionButtonParams());

        root.addView(actionScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        actionBar.setVisibility(View.GONE);

        ScrollView contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        contentScroll.setVerticalScrollBarEnabled(true);

        LinearLayout viewerRow = new LinearLayout(this);
        viewerRow.setOrientation(LinearLayout.HORIZONTAL);
        viewerRow.setGravity(Gravity.TOP);

        lineNumberView = new TextView(this);
        lineNumberView.setTextSize(14);
        lineNumberView.setTypeface(Typeface.MONOSPACE);
        lineNumberView.setTextColor(Color.rgb(130, 130, 130));
        lineNumberView.setGravity(Gravity.TOP | Gravity.END);
        lineNumberView.setMinWidth(dp(42));
        lineNumberView.setPadding(dp(4), dp(8), dp(8), dp(12));
        lineNumberView.setIncludeFontPadding(false);
        lineNumberView.setLineSpacing(0, 1.08f);
        lineNumberView.setBackgroundColor(Color.rgb(247, 247, 247));
        lineNumberView.setVisibility(View.GONE);
        viewerRow.addView(lineNumberView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        horizontalScroll = new HorizontalScrollView(this);
        horizontalScroll.setFillViewport(true);
        horizontalScroll.setHorizontalScrollBarEnabled(false);

        bodyView = new TextView(this);
        bodyView.setTextSize(14);
        bodyView.setTextColor(Color.rgb(28, 28, 28));
        bodyView.setTextIsSelectable(true);
        bodyView.setTypeface(Typeface.MONOSPACE);
        bodyView.setLineSpacing(0, 1.08f);
        bodyView.setIncludeFontPadding(false);
        bodyView.setPadding(dp(10), dp(8), dp(8), dp(12));
        bodyView.setGravity(Gravity.TOP | Gravity.START);
        bodyView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (currentText != null && lineNumbersEnabled && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) {
                bodyView.post(this::updateLineNumbers);
            }
        });

        horizontalScroll.addView(bodyView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        viewerRow.addView(horizontalScroll, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        ));

        contentScroll.addView(viewerRow, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        root.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        updateToggleLabels();
        setContentView(root);
    }

    private Button makeActionButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(38));
        button.setMinimumHeight(dp(38));
        button.setPadding(dp(12), 0, dp(12), 0);
        return button;
    }

    private LinearLayout.LayoutParams actionButtonParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(40)
        );
        params.setMarginEnd(dp(6));
        return params;
    }

    private void handleIntent(Intent intent) {
        Uri uri = findIncomingUri(intent);
        if (uri == null) {
            showHome();
            return;
        }

        String name = getDisplayName(uri);
        String mime = getMimeType(uri, name);
        currentFileUri = uri;
        currentFileName = name;
        currentFileMime = mime;
        currentText = null;
        currentEncoding = null;
        currentTextTruncated = false;
        showLoading(name, "正在判断文件类型…");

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
        currentFileUri = null;
        currentFileName = null;
        currentFileMime = null;
        currentText = null;
        actionBar.setVisibility(View.GONE);
        lineNumberView.setVisibility(View.GONE);
        titleView.setText("Any File Opener");
        infoView.setText("读取微信等应用交给系统的文件内容");
        bodyView.setTypeface(Typeface.DEFAULT);
        prepareBodyForMessage();
        bodyView.setText(
                "从微信或文件管理器里点开文件，选择“用其他应用打开 / 打开方式”，再选择本应用。\n\n" +
                        "文本文件会直接显示；不认识的扩展名也会尝试按内容判断。\n\n" +
                        "非文本文件仍会复制到 Downloads/AnyFileOpener/，方便在手机可见目录中继续处理。"
        );
    }

    private void showLoading(String title, String info) {
        actionBar.setVisibility(View.GONE);
        lineNumberView.setVisibility(View.GONE);
        titleView.setText(title);
        infoView.setText(info);
        bodyView.setTypeface(Typeface.DEFAULT);
        prepareBodyForMessage();
        bodyView.setText("处理中…");
    }

    private void showMessage(String title, String info, String body, boolean monospace) {
        actionBar.setVisibility(View.GONE);
        lineNumberView.setVisibility(View.GONE);
        titleView.setText(title);
        infoView.setText(info == null ? "" : info);
        bodyView.setTypeface(monospace ? Typeface.MONOSPACE : Typeface.DEFAULT);
        prepareBodyForMessage();
        bodyView.setText(body);
    }

    private void prepareBodyForMessage() {
        horizontalScroll.scrollTo(0, 0);
        horizontalScroll.setHorizontalScrollBarEnabled(false);
        bodyView.setHorizontallyScrolling(false);
        ViewGroup.LayoutParams existing = bodyView.getLayoutParams();
        if (existing instanceof HorizontalScrollView.LayoutParams) {
            HorizontalScrollView.LayoutParams params = (HorizontalScrollView.LayoutParams) existing;
            params.width = ViewGroup.LayoutParams.MATCH_PARENT;
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            bodyView.setLayoutParams(params);
        }
    }

    private void openAsText(Uri uri, String name, String mime) {
        showLoading(name, "正在读取文本…");
        new Thread(() -> {
            try {
                TextReadResult result = readText(uri);
                runOnUiThread(() -> showTextResult(uri, name, mime, result));
            } catch (Exception e) {
                runOnUiThread(() -> showMessage(
                        "无法以文本打开",
                        name,
                        "读取失败：" + safeError(e),
                        false
                ));
            }
        }).start();
    }

    private void showTextResult(Uri uri, String name, String mime, TextReadResult result) {
        currentFileUri = uri;
        currentFileName = name;
        currentFileMime = mime;
        currentText = result.text;
        currentTextTruncated = result.truncated;
        currentEncoding = result.encoding;

        titleView.setText(name);
        int lineCount = countLogicalLines(result.text);
        StringBuilder status = new StringBuilder();
        status.append("文本 · ").append(result.encoding);
        status.append(" · ").append(lineCount).append(" 行");
        if (result.truncated) {
            status.append(" · 仅显示前 ").append(formatBytes(MAX_TEXT_BYTES));
        }
        infoView.setText(status.toString());

        bodyView.setTypeface(Typeface.MONOSPACE);
        bodyView.setText(result.text);
        actionBar.setVisibility(View.VISIBLE);
        applyWrapMode();
        applyLineNumberMode();
    }

    private void copyCurrentText() {
        if (currentText == null) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, "无法访问剪贴板", Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(currentFileName == null ? "text" : currentFileName, currentText));
        Toast.makeText(
                this,
                currentTextTruncated ? "已复制当前预览（文件过大，预览已截断）" : "已复制全文",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void exportCurrentText() {
        if (currentText == null) return;
        if (currentTextTruncated) {
            new AlertDialog.Builder(this)
                    .setTitle("当前预览不完整")
                    .setMessage("这个文件超过 " + formatBytes(MAX_TEXT_BYTES) + "，当前只读取了前 " + formatBytes(MAX_TEXT_BYTES) + "。导出的 TXT 也只会包含当前预览内容。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("继续导出", (dialog, which) -> launchTextExporter())
                    .show();
        } else {
            launchTextExporter();
        }
    }

    private void launchTextExporter() {
        pendingExportText = currentText;
        pendingExportTruncated = currentTextTruncated;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, makeTxtFileName(currentFileName));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            startActivityForResult(intent, CREATE_TEXT_REQUEST);
        } catch (Exception e) {
            pendingExportText = null;
            Toast.makeText(this, "无法打开保存位置选择器：" + safeError(e), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != CREATE_TEXT_REQUEST) return;

        if (resultCode != RESULT_OK || data == null || data.getData() == null || pendingExportText == null) {
            pendingExportText = null;
            pendingExportTruncated = false;
            return;
        }

        Uri target = data.getData();
        String textToWrite = pendingExportText;
        boolean truncated = pendingExportTruncated;
        pendingExportText = null;
        pendingExportTruncated = false;

        new Thread(() -> {
            try (OutputStream output = getContentResolver().openOutputStream(target, "wt")) {
                if (output == null) throw new IOException("无法打开目标文件");
                output.write(textToWrite.getBytes(StandardCharsets.UTF_8));
                output.flush();
                runOnUiThread(() -> Toast.makeText(
                        this,
                        truncated ? "TXT 已保存（内容为当前截断预览）" : "TXT 已保存到你选择的位置",
                        Toast.LENGTH_LONG
                ).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "导出失败：" + safeError(e), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void applyWrapMode() {
        updateToggleLabels();
        if (bodyView == null) return;

        horizontalScroll.scrollTo(0, 0);
        bodyView.setHorizontallyScrolling(!wrapEnabled);
        ViewGroup.LayoutParams existing = bodyView.getLayoutParams();
        if (existing instanceof HorizontalScrollView.LayoutParams) {
            HorizontalScrollView.LayoutParams params = (HorizontalScrollView.LayoutParams) existing;
            params.width = wrapEnabled ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            bodyView.setLayoutParams(params);
        }
        horizontalScroll.setHorizontalScrollBarEnabled(!wrapEnabled);
        bodyView.requestLayout();
        bodyView.post(this::updateLineNumbers);
    }

    private void applyLineNumberMode() {
        updateToggleLabels();
        lineNumberView.setVisibility(lineNumbersEnabled && currentText != null ? View.VISIBLE : View.GONE);
        if (lineNumbersEnabled && currentText != null) {
            bodyView.post(this::updateLineNumbers);
        }
    }

    private void updateToggleLabels() {
        if (wrapButton != null) {
            wrapButton.setText(wrapEnabled ? "自动换行：开" : "自动换行：关");
        }
        if (lineNumberButton != null) {
            lineNumberButton.setText(lineNumbersEnabled ? "行号：开" : "行号：关");
        }
    }

    private void updateLineNumbers() {
        if (!lineNumbersEnabled || currentText == null || lineNumberView.getVisibility() != View.VISIBLE) {
            return;
        }

        Layout layout = bodyView.getLayout();
        if (layout == null) {
            bodyView.postDelayed(this::updateLineNumbers, 30);
            return;
        }

        String text = currentText;
        StringBuilder numbers = new StringBuilder(Math.max(32, layout.getLineCount() * 3));
        int logicalLine = 1;

        for (int visualLine = 0; visualLine < layout.getLineCount(); visualLine++) {
            int start = layout.getLineStart(visualLine);
            boolean firstVisualRowOfLogicalLine = start == 0
                    || (start > 0 && start <= text.length() && text.charAt(start - 1) == '\n');
            if (firstVisualRowOfLogicalLine) {
                numbers.append(logicalLine++);
            } else {
                numbers.append(' ');
            }
            if (visualLine < layout.getLineCount() - 1) {
                numbers.append('\n');
            }
        }

        String numberText = numbers.toString();
        if (!TextUtils.equals(lineNumberView.getText(), numberText)) {
            lineNumberView.setText(numberText);
        }
    }

    private void showFileDetails() {
        if (currentFileUri == null) return;
        StringBuilder message = new StringBuilder();
        message.append("文件名：").append(currentFileName == null ? "" : currentFileName);
        if (!TextUtils.isEmpty(currentFileMime)) {
            message.append("\nMIME：").append(currentFileMime);
        }
        if (!TextUtils.isEmpty(currentEncoding)) {
            message.append("\n文本编码：").append(currentEncoding);
        }
        message.append("\n来源 URI：\n").append(currentFileUri);

        new AlertDialog.Builder(this)
                .setTitle("文件信息")
                .setMessage(message.toString())
                .setPositiveButton("关闭", null)
                .show();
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

        showLoading(name, "不是可识别的文本，正在复制到 Downloads…");
        new Thread(() -> {
            try {
                CopyResult result = copyToDownloads(uri, name, mime);
                runOnUiThread(() -> showMessage(
                        "已复制到可见目录",
                        name,
                        "保存位置：\n" + result.userVisiblePath +
                                "\n\n现在可以用文件管理器、网盘或其他应用继续处理这个文件。",
                        false
                ));
            } catch (Exception e) {
                runOnUiThread(() -> showMessage(
                        "复制失败",
                        name,
                        "错误：" + safeError(e),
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
                showMessage(
                        "需要存储权限",
                        pendingCopyName,
                        "Android 9 及以下系统需要存储写入权限，才能把文件复制到公共 Downloads 目录。",
                        false
                );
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

            return new CopyResult("Downloads/" + OUTPUT_DIR + "/" + outputName);
        } else {
            File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File dir = new File(downloads, OUTPUT_DIR);
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建目录：" + dir.getAbsolutePath());
            File target = uniqueFile(dir, outputName);
            copyStreamToFile(source, target);
            return new CopyResult(target.getAbsolutePath());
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

        if (bytes.length >= 2) {
            int b0 = bytes[0] & 0xff;
            int b1 = bytes[1] & 0xff;
            if ((b0 == 0xff && b1 == 0xfe) || (b0 == 0xfe && b1 == 0xff)) {
                return true;
            }
        }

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
        DecodedText decoded = decodeText(bytes);
        return new TextReadResult(decoded.text, truncated, decoded.encoding);
    }

    private byte[] readBytes(Uri uri, int maxBytes) throws IOException {
        try (InputStream input = openInput(uri); ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(maxBytes, 64 * 1024))) {
            if (input == null) throw new IOException("无法打开输入流");
            byte[] buffer = new byte[32 * 1024];
            int total = 0;
            int read;
            while (total < maxBytes && (read = input.read(buffer, 0, Math.min(buffer.length, maxBytes - total))) != -1) {
                output.write(buffer, 0, read);
                total += read;
            }
            return output.toByteArray();
        }
    }

    private DecodedText decodeText(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xef && (bytes[1] & 0xff) == 0xbb && (bytes[2] & 0xff) == 0xbf) {
            return new DecodedText(new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8), "UTF-8");
        }
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xfe) {
            return new DecodedText(new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE), "UTF-16 LE");
        }
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xfe && (bytes[1] & 0xff) == 0xff) {
            return new DecodedText(new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE), "UTF-16 BE");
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
                return new DecodedText(decoder.decode(ByteBuffer.wrap(bytes)).toString(), charsetLabel(charset));
            } catch (CharacterCodingException ignored) {
                // Try the next charset.
            }
        }
        return new DecodedText(new String(bytes, StandardCharsets.UTF_8), "UTF-8");
    }

    private String charsetLabel(Charset charset) {
        if (StandardCharsets.UTF_8.equals(charset)) return "UTF-8";
        if (StandardCharsets.UTF_16LE.equals(charset)) return "UTF-16 LE";
        if (StandardCharsets.UTF_16BE.equals(charset)) return "UTF-16 BE";
        if (StandardCharsets.ISO_8859_1.equals(charset)) return "ISO-8859-1";
        if ("GB18030".equalsIgnoreCase(charset.name())) return "GB18030";
        return charset.displayName();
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

    private String makeTxtFileName(String originalName) {
        String name = sanitizeFileName(TextUtils.isEmpty(originalName) ? "export" : originalName);
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        if (TextUtils.isEmpty(name)) name = "export";
        return name + ".txt";
    }

    private int countLogicalLines(String text) {
        if (TextUtils.isEmpty(text)) return 0;
        int lines = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') lines++;
        }
        return lines;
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

    private static class DecodedText {
        final String text;
        final String encoding;

        DecodedText(String text, String encoding) {
            this.text = text;
            this.encoding = encoding;
        }
    }

    private static class TextReadResult {
        final String text;
        final boolean truncated;
        final String encoding;

        TextReadResult(String text, boolean truncated, String encoding) {
            this.text = text;
            this.truncated = truncated;
            this.encoding = encoding;
        }
    }

    private static class CopyResult {
        final String userVisiblePath;

        CopyResult(String userVisiblePath) {
            this.userVisiblePath = userVisiblePath;
        }
    }
}

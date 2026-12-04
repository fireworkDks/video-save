package com.local.douyindownloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputFilter;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.RenderProcessGoneDetail;
import android.net.http.SslError;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ExecutorService fileExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbnailExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();
    private final java.util.Map<ImageView, String> thumbnailViews = new java.util.IdentityHashMap<>();
    private final java.util.Set<String> pendingThumbnails = new java.util.HashSet<>();
    private final LruCache<String, Bitmap> thumbnails = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap image) { return image.getAllocationByteCount(); }
    };
    private EditText input;
    private TextView message;
    private TextView folderLabel;
    private Button parseButton;
    private Button cancelButton;
    private Button folderButton;
    private Button defaultButton;
    private Button retryButton;
    private Button officialPageButton;
    private Button pasteButton;
    private Button clearButton;
    private LinearLayout tasksList;
    private LinearLayout settingsPanel;
    private TextView queueSummary;
    private TextView homeSummary;
    private TextView linkPreview;
    private TextView inputFolder;
    private Button heroAction;
    private Button tasksShortcut;
    private LinearLayout downloadPanel;
    private AlertDialog inputDialog;
    private AlertDialog tasksDialog;
    private AlertDialog settingsDialog;
    private AlertDialog aboutDialog;
    private AlertDialog itemDialog;
    private Button allTab;
    private Button savedTab;
    private Button failedTab;
    private EditText taskSearch;
    private ScrollView taskScroll;
    private TaskFilter taskFilter = TaskFilter.ALL;
    private int historyLimit = 25;
    private final DownloadHistory history = new DownloadHistory();
    private final java.util.Map<BatchQueue.Item, ProgressBar> itemProgress = new java.util.IdentityHashMap<>();
    private final java.util.Map<BatchQueue.Item, TextView> itemSizes = new java.util.IdentityHashMap<>();
    private LinearLayout taskCard;
    private int queueGeneration;
    private final BatchQueue queue = new BatchQueue();
    private ProgressBar progress;
    private WebView browser;
    private LinearLayout browserContainer;
    private SharedPreferences settings;
    private volatile boolean destroyed;
    private boolean busy;
    private final ParseSession parseSession = new ParseSession();
    private final TransferSession transferSession = new TransferSession();
    private int activeTransfer;
    private String extractionScript;
    private String parseDiagnostic = "页面加载中";
    private String pageError;
    private String desktopAgent;
    private Uri savedUri;
    private String appVersion;
    private Button updateNotice;
    private Button checkUpdateButton;
    private Button availableUpdateButton;
    private TextView updateStatus;
    private ReleaseUpdates.Release availableUpdate;
    private boolean checkingUpdate;
    private String updateMessage;
    private volatile HttpURLConnection activeConnection;
    private static final int PICK_FOLDER = 10;
    private static final int BACKGROUND = 0xfff6f7f9;
    private static final int INK = 0xff263747;
    private static final int MUTED = 0xff657588;
    private static final int ACCENT = 0xff247b70;
    private static final int BLUE = 0xff416d9c;
    private static final int AMBER = 0xff8c622c;
    private static final int PLUM = 0xff75638c;
    private static final int RED = 0xffa34843;
    private static final int PALE_BLUE = 0xffedf3fa;
    private static final int PALE_AMBER = 0xfffaf2e6;
    private static final int PALE_TEAL = 0xffeaf4f0;
    private static final int PALE_PLUM = 0xfff2eef7;
    private static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
    private static final Pattern VIDEO_ID = Pattern.compile("/(?:share/)?video/(\\d{15,22})(?:/|$)");

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        settings = getSharedPreferences("settings", MODE_PRIVATE);
        try {
            String installed = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            appVersion = installed == null ? "未知" : installed;
        }
        catch (android.content.pm.PackageManager.NameNotFoundException error) { appVersion = "未知"; }
        availableUpdate = ReleaseUpdates.newerRelease(appVersion, settings.getString("update_tag", ""), settings.getBoolean("update_apk", false));
        Matcher chromeVersion = Pattern.compile("Chrome/([0-9.]+)").matcher(WebSettings.getDefaultUserAgent(this));
        desktopAgent = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + (chromeVersion.find() ? chromeVersion.group(1) : "131.0.0.0") + " Safari/537.36";
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(16), dp(20), dp(28));
        layout.setBackgroundColor(BACKGROUND);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        FrameLayout canvas = new FrameLayout(this);
        FrameLayout.LayoutParams contentWidth = new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(720)), -2, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        canvas.addView(layout, contentWidth);
        canvas.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = Math.min(right - left, dp(720));
            if (width > 0 && layout.getLayoutParams().width != width) {
                layout.getLayoutParams().width = width;
                layout.requestLayout();
            }
        });
        scroll.addView(canvas);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(BACKGROUND);
        screen.setOnApplyWindowInsetsListener((view, insets) -> {
            screen.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(screen);
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView brandIcon = new ImageView(this);
        brandIcon.setImageResource(R.drawable.ic_launcher);
        brandIcon.setBackground(rounded(0xff2c5365, 0xff2c5365));
        brandIcon.setClipToOutline(true);
        brandIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams brandSize = new LinearLayout.LayoutParams(dp(38), dp(38));
        brandSize.setMargins(0, 0, dp(10), 0);
        brand.addView(brandIcon, brandSize);
        TextView title = text("视频留存", 28);
        title.setTypeface(null, Typeface.BOLD);
        brand.addView(title);
        layout.addView(brand);
        LinearLayout hero = panel(layout, 0xff2c5365);
        hero.setPadding(dp(24), dp(22), dp(24), dp(22));
        GradientDrawable heroBackground = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xff385b79, 0xff337b79});
        heroBackground.setCornerRadius(dp(24));
        hero.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff), heroBackground, null));
        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView heroBadge = text("抖音视频  /  本机保存", 12);
        heroBadge.setTextColor(0xffe0eafa);
        heroBadge.setLetterSpacing(0.08f);
        heroTop.addView(heroBadge, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView heroIcon = new ImageView(this);
        heroIcon.setImageResource(R.drawable.ic_download);
        heroIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        heroTop.addView(heroIcon, new LinearLayout.LayoutParams(dp(34), dp(34)));
        hero.addView(heroTop);
        TextView heroTitle = text("下载抖音视频", 28);
        heroTitle.setTypeface(null, Typeface.BOLD);
        heroTitle.setTextColor(Color.WHITE);
        hero.addView(heroTitle);
        TextView heroHint = text("支持整段分享文字，多个链接可一起下载。", 14);
        heroHint.setTextColor(0xffe1efef);
        hero.addView(heroHint);
        heroAction = button("粘贴链接", hero);
        heroAction.setBackgroundTintList(null);
        heroAction.setBackground(touchBackground(0xfff6f0e5, 0xfff6f0e5));
        heroAction.setTextColor(0xff314f68);
        heroAction.setOnClickListener(view -> {
            if (!busy && !queue.running() && input.length() == 0) pasteClipboard(false);
            showDownloadPanel();
        });
        updateNotice = button("", layout);
        toneButton(updateNotice, BLUE, PALE_BLUE);
        buttonIcon(updateNotice, R.drawable.ic_refresh);
        updateNotice.setOnClickListener(view -> showAbout());
        refreshUpdateUi();

        TextView quickHeading = text("快捷入口", 16);
        quickHeading.setTypeface(null, Typeface.BOLD);
        layout.addView(quickHeading);
        LinearLayout shortcuts = new LinearLayout(this);
        shortcuts.setOrientation(LinearLayout.HORIZONTAL);
        layout.addView(shortcuts, full());
        Button settingsShortcut = shortcut("保存设置", R.drawable.ic_folder, AMBER, PALE_AMBER, shortcuts);
        Button filesShortcut = shortcut("最近视频", R.drawable.ic_play, BLUE, PALE_BLUE, shortcuts);
        tasksShortcut = shortcut("下载任务", R.drawable.ic_tasks, ACCENT, PALE_TEAL, shortcuts);
        LinearLayout overview = panel(layout, Color.WHITE);
        TextView overviewHeading = iconHeading("下载任务与历史  ›", R.drawable.ic_tasks, ACCENT, 15);
        overviewHeading.setTypeface(null, Typeface.BOLD);
        overview.addView(overviewHeading);
        homeSummary = text("准备好了，添加视频开始下载吧", 13);
        homeSummary.setTextColor(MUTED);
        overview.addView(homeSummary);
        overview.setOnClickListener(view -> showTasks());
        overviewHeading.setOnClickListener(view -> showTasks());

        downloadPanel = new LinearLayout(this);
        downloadPanel.setOrientation(LinearLayout.VERTICAL);
        downloadPanel.setPadding(dp(20), dp(16), dp(20), dp(16));
        downloadPanel.setBackground(rounded(Color.WHITE, 0xffe1e9e8));
        TextView inputTitle = iconHeading("下载面板", R.drawable.ic_link, BLUE, 24);
        inputTitle.setTypeface(null, Typeface.BOLD);
        downloadPanel.addView(inputTitle);
        downloadPanel.addView(caption("支持整段分享文字 · 自动去重 · 每批最多 20 条", 13));
        input = new EditText(this);
        input.setTextColor(INK);
        input.setTextSize(16);
        input.setHintTextColor(0xff748397);
        input.setHint("粘贴抖音链接或整段分享文字…\n\n批量下载：每行一个链接，也可直接粘贴多段分享内容。");
        input.setMinLines(4);
        input.setMaxLines(6);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ShareLinks.MAX_TEXT)});
        input.setPadding(dp(14), dp(14), dp(14), dp(14));
        input.setBackground(rounded(0xfff5f7fb, 0xffa7bad2));
        input.setGravity(android.view.Gravity.TOP);
        downloadPanel.addView(input, full());
        linkPreview = caption("等待添加链接 · 支持整段分享文字", 12);
        linkPreview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        downloadPanel.addView(linkPreview);
        LinearLayout inputActions = new LinearLayout(this);
        inputActions.setOrientation(LinearLayout.HORIZONTAL);
        downloadPanel.addView(inputActions, full());
        pasteButton = button("粘贴链接", inputActions);
        pasteButton.setOnClickListener(view -> pasteClipboard(true));
        clearButton = button("清空", inputActions);
        LinearLayout.LayoutParams pasteWidth = new LinearLayout.LayoutParams(0, -2, 2);
        pasteWidth.setMargins(0, dp(6), dp(8), dp(4));
        pasteButton.setLayoutParams(pasteWidth);
        LinearLayout.LayoutParams clearWidth = new LinearLayout.LayoutParams(0, -2, 1);
        clearWidth.setMargins(0, dp(6), 0, dp(4));
        clearButton.setLayoutParams(clearWidth);
        clearButton.setOnClickListener(view -> { if (!busy) input.setText(""); });
        toneButton(pasteButton, BLUE, PALE_BLUE);
        toneButton(clearButton, MUTED, 0xfff0f2f5);
        buttonIcon(pasteButton, R.drawable.ic_link);
        parseButton = button("开始下载", downloadPanel);
        primary(parseButton);
        parseButton.setOnClickListener(view -> startBatch());
        inputFolder = caption("", 12);
        downloadPanel.addView(inputFolder);
        downloadPanel.addView(caption("仅保存你有权下载的公开视频。处理期间请保持应用在前台。", 12));

        taskCard = new LinearLayout(this);
        taskCard.setOrientation(LinearLayout.VERTICAL);
        taskCard.setPadding(dp(18), dp(12), dp(18), dp(12));
        taskCard.setBackgroundColor(BACKGROUND);
        LinearLayout taskHeader = new LinearLayout(this);
        taskHeader.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView taskHeading = iconHeading("下载任务与历史", R.drawable.ic_tasks, ACCENT, 22);
        taskHeading.setTypeface(null, Typeface.BOLD);
        taskHeader.addView(taskHeading, new LinearLayout.LayoutParams(0, -2, 1));
        Button tools = button("更多", taskHeader);
        tools.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        tools.setContentDescription("下载任务工具");
        toneButton(tools, MUTED, Color.WHITE);
        tools.setOnClickListener(view -> showTaskTools());
        taskCard.addView(taskHeader);
        queueSummary = text("暂无任务", 13);
        taskCard.addView(queueSummary);
        message = text("", 13);
        message.setVisibility(View.GONE);
        message.setMaxLines(3);
        message.setEllipsize(android.text.TextUtils.TruncateAt.END);
        taskCard.addView(message);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        progress.setProgressTintList(ColorStateList.valueOf(BLUE));
        taskCard.addView(progress, full());
        watchText(input, this::updateInputPreview);
        updateInputPreview();
        LinearLayout taskActions = new LinearLayout(this);
        taskCard.addView(taskActions, full());
        cancelButton = button("停止本批", taskActions);
        cancelButton.setLayoutParams(taskControlWidth());
        cancelButton.setVisibility(View.GONE);
        cancelButton.setOnClickListener(view -> new AlertDialog.Builder(this).setTitle("停止本批任务？")
            .setMessage("已保存的视频不受影响，未完成项可稍后重试。")
            .setPositiveButton("停止全部", (dialog, which) -> { if (queue.running() || queue.current() != null) cancel(); })
            .setNegativeButton("继续下载", null).show());
        danger(cancelButton);
        officialPageButton = button("查看官方页面", taskActions);
        officialPageButton.setLayoutParams(taskControlWidth());
        officialPageButton.setVisibility(View.GONE);
        toneButton(officialPageButton, BLUE, PALE_BLUE);
        buttonIcon(officialPageButton, R.drawable.ic_browser);
        officialPageButton.setOnClickListener(view -> {
            if (browser == null) return;
            if (tasksDialog != null) tasksDialog.dismiss();
            browserContainer.setVisibility(View.VISIBLE);
        });
        retryButton = button("重试本批未完成项", taskCard);
        retryButton.setOnClickListener(view -> retryBatch());
        toneButton(retryButton, BLUE, PALE_BLUE);
        buttonIcon(retryButton, R.drawable.ic_refresh);
        LinearLayout tabs = new LinearLayout(this);
        taskCard.addView(tabs, full());
        allTab = button("全部", tabs);
        savedTab = button("已保存", tabs);
        failedTab = button("待重试", tabs);
        configureTaskTab(allTab, TaskFilter.ALL);
        configureTaskTab(savedTab, TaskFilter.SAVED);
        configureTaskTab(failedTab, TaskFilter.FAILED);
        taskSearch = new EditText(this);
        taskSearch.setSingleLine(true);
        taskSearch.setTextSize(14);
        taskSearch.setHint("搜索标题、链接或作品编号");
        taskSearch.setTextColor(INK);
        taskSearch.setHintTextColor(MUTED);
        taskSearch.setBackground(rounded(Color.WHITE, 0xffd5dfe6));
        taskSearch.setPadding(dp(14), dp(10), dp(14), dp(10));
        taskSearch.setMinHeight(dp(48));
        taskSearch.setFilters(new InputFilter[]{new InputFilter.LengthFilter(300)});
        taskSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        taskCard.addView(taskSearch, full());
        watchText(taskSearch, this::resetTaskList);
        tasksList = new LinearLayout(this);
        tasksList.setOrientation(LinearLayout.VERTICAL);
        taskCard.addView(tasksList, full());
        filesShortcut.setOnClickListener(view -> {
            if (savedUri == null) { toast("还没有已保存的视频，先添加一条链接吧"); return; }
            openSavedFile(savedUri, findFileItem(savedUri), false);
        });
        tasksShortcut.setOnClickListener(view -> showTasks());
        homeSummary.setOnClickListener(view -> showTasks());

        settingsPanel = new LinearLayout(this);
        settingsPanel.setOrientation(LinearLayout.VERTICAL);
        settingsPanel.setPadding(dp(22), dp(18), dp(22), dp(18));
        settingsShortcut.setOnClickListener(view -> showSettings());
        settingsPanel.addView(iconHeading("保存与设置", R.drawable.ic_folder, AMBER, 22));
        folderLabel = text("", 13);
        settingsPanel.addView(folderLabel);
        folderButton = button("选择保存文件夹", settingsPanel);
        toneButton(folderButton, AMBER, PALE_AMBER);
        buttonIcon(folderButton, R.drawable.ic_folder);
        folderButton.setOnClickListener(view -> {
            if (!busy) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), PICK_FOLDER);
        });
        defaultButton = button("恢复默认：下载 / DouyinDownloads", settingsPanel);
        toneButton(defaultButton, MUTED, 0xfff0f2f5);
        defaultButton.setOnClickListener(view -> {
            if (busy) return;
            releaseOldPermission(null);
            settings.edit().remove("tree").apply();
            updateFolder();
        });
        settingsPanel.addView(text("选择专用子文件夹，不能授权存储根目录或 Download 根目录。不会移动已有文件。", 12));
        settingsPanel.addView(caption("高级选项", 12));
        browserContainer = new LinearLayout(this);
        browserContainer.setOrientation(LinearLayout.VERTICAL);
        browserContainer.setVisibility(View.GONE);
        screen.addView(browserContainer, new LinearLayout.LayoutParams(-1, Math.min(dp(430), getResources().getDisplayMetrics().heightPixels / 2)));
        Button resetBrowser = button("重置播放会话", settingsPanel);
        settingsPanel.addView(caption("仅在持续识别失败时使用，不影响已有文件与目录授权。", 12));
        resetBrowser.setOnClickListener(view -> {
            if (busy || queue.running()) { toast("请先停止全部任务，再重置播放会话"); return; }
            new AlertDialog.Builder(this).setMessage("将清除本应用内抖音页面的 Cookie 和网站存储，需要时须重新登录。不影响保存目录和已下载文件。")
                .setPositiveButton("重置", (dialog, which) -> {
                    setBusy(true);
                    destroyBrowser();
                    android.webkit.WebStorage.getInstance().deleteAllData();
                    CookieManager.getInstance().removeAllCookies(removed -> {
                        if (destroyed) return;
                        CookieManager.getInstance().flush();
                        setBusy(false);
                        message.setText("播放会话已重置，请重新粘贴链接并识别。");
                        toast("播放会话已重置");
                    });
                }).setNegativeButton("取消", null).show();
        });
        Button about = button("关于与更新  ·  " + appVersion, settingsPanel);
        toneButton(about, BLUE, PALE_BLUE);
        buttonIcon(about, R.drawable.ic_browser);
        about.setOnClickListener(view -> {
            if (settingsDialog != null) settingsDialog.dismiss();
            showAbout();
        });
        updateFolder();
        restoreQueue();
        restoreHistory();
        renderQueue();
        acceptShare(getIntent());
        layout.addView(caption("也可在抖音分享面板选择「视频留存」。\n仅保存你有权下载的视频，下载时请保持应用在前台。", 12));
    }

    private GradientDrawable rounded(int color, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(20));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }
    private RippleDrawable touchBackground(int color, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x18416d9c), rounded(color, stroke), null);
    }
    private void toneButton(Button button, int foreground, int background) {
        button.setBackgroundTintList(null);
        button.setBackground(touchBackground(background, background));
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xff788491, foreground}));
    }
    private void buttonIcon(Button button, int icon) {
        button.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0);
        button.setCompoundDrawablePadding(dp(10));
    }
    private TextView iconHeading(String title, int icon, int color, int size) {
        TextView heading = text(title, size);
        heading.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0);
        heading.setCompoundDrawablePadding(dp(10));
        heading.setTextColor(color);
        return heading;
    }
    private int statusColor(String status) {
        switch (status) {
            case "done": return ACCENT;
            case "downloading": return BLUE;
            case "parsing": return AMBER;
            case "error": return RED;
            case "skipped": return PLUM;
            default: return MUTED;
        }
    }
    private int statusSurface(String status) {
        switch (status) {
            case "done": return PALE_TEAL;
            case "downloading": return PALE_BLUE;
            case "parsing": return PALE_AMBER;
            case "error": return 0xfffbefed;
            case "skipped": return PALE_PLUM;
            default: return 0xfff0f2f5;
        }
    }
    private TextView caption(String value, int size) {
        TextView label = text(value, size);
        label.setTextColor(MUTED);
        label.setPadding(0, dp(4), 0, dp(8));
        return label;
    }
    private void toast(String value) {
        android.widget.Toast.makeText(this, value, android.widget.Toast.LENGTH_SHORT).show();
    }
    private void danger(Button button) {
        toneButton(button, RED, 0xfffbefed);
    }
    private void watchText(EditText field, Runnable action) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { action.run(); }
            @Override public void afterTextChanged(Editable text) { }
        });
    }
    private void pasteClipboard(boolean notify) {
        if (busy || queue.running()) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0 || clip.getItemAt(0).getText() == null) {
            if (notify) toast("请先复制抖音分享文字或链接");
            return;
        }
        try {
            List<String> links = ShareLinks.extract(clip.getItemAt(0).getText().toString());
            String draft = input.getText().toString().trim();
            String combined = (draft.isEmpty() ? "" : draft + "\n") + android.text.TextUtils.join("\n", links);
            input.setText(android.text.TextUtils.join("\n", ShareLinks.extract(combined)));
            input.setSelection(input.length());
        } catch (Exception error) {
            if (notify) toast(error.getMessage());
        }
    }
    private void updateInputPreview() {
        if (linkPreview == null || parseButton == null) return;
        String value = input.getText().toString().trim();
        int count = 0;
        String hint = "等待添加链接 · 支持整段分享文字";
        int color = MUTED;
        if (!value.isEmpty()) {
            try {
                count = ShareLinks.extract(value).size();
                hint = "已找到 " + count + " 个不重复链接 · 将按顺序保存";
                color = ACCENT;
            } catch (Exception error) {
                hint = error.getMessage();
                color = RED;
            }
        }
        linkPreview.setText(hint);
        linkPreview.setTextColor(color);
        parseButton.setText(count > 0 ? "开始下载 " + count + " 个视频" : "添加链接后开始下载");
        parseButton.setEnabled(count > 0 && !busy && !queue.running());
        clearButton.setEnabled(!value.isEmpty() && !busy && !queue.running());
        pasteButton.setText(value.isEmpty() ? "粘贴链接" : "追加剪贴板链接");
        updateHeroAction();
    }
    private void updateHeroAction() {
        heroAction.setText(queue.running() || busy ? "查看下载进度" : input.length() == 0 ? "粘贴链接" : "继续编辑链接");
    }
    private LinearLayout panel(LinearLayout parent, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
        card.setBackground(rounded(color, 0xffe6eced));
        LinearLayout.LayoutParams params = full();
        params.setMargins(0, dp(16), 0, dp(6));
        parent.addView(card, params);
        return card;
    }
    private Button shortcut(String label, int icon, int color, int surface, LinearLayout parent) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(color);
        button.setTextSize(13);
        button.setPadding(dp(4), dp(16), dp(4), dp(12));
        button.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        button.setCompoundDrawablePadding(dp(8));
        button.setBackgroundTintList(null);
        button.setBackground(touchBackground(surface, surface));
        button.setStateListAnimator(null);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(100));
        button.setMinimumHeight(dp(100));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.setMargins(dp(3), dp(4), dp(3), dp(4));
        parent.addView(button, params);
        return button;
    }
    private void primary(Button button) {
        button.setBackgroundTintList(null);
        button.setBackground(touchBackground(ACCENT, ACCENT));
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xffb9d5cf, Color.WHITE}));
    }
    private void showDownloadPanel() {
        if (busy || queue.running()) {
            showTasks();
            return;
        }
        if (inputDialog != null && inputDialog.isShowing()) return;
        updateInputPreview();
        if (downloadPanel.getParent() != null) ((android.view.ViewGroup) downloadPanel.getParent()).removeView(downloadPanel);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(downloadPanel);
        inputDialog = new AlertDialog.Builder(this).setView(scroll).setNegativeButton("收起", null).create();
        inputDialog.show();
        styleSheet(inputDialog, false);
        inputDialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        input.setSelection(input.length());
    }

    private void showTasks() {
        if (tasksDialog != null && tasksDialog.isShowing()) return;
        if (taskCard.getParent() != null) ((android.view.ViewGroup) taskCard.getParent()).removeView(taskCard);
        taskScroll = new ScrollView(this);
        taskScroll.setFillViewport(true);
        taskScroll.addView(taskCard);
        taskScroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> loadVisibleThumbnails());
        taskCard.setFocusableInTouchMode(true);
        taskCard.requestFocus();
        tasksDialog = new AlertDialog.Builder(this).setView(taskScroll).setNegativeButton("收起", null).create();
        tasksDialog.setOnDismissListener(dialog -> { if (dialog == tasksDialog) clearTaskRows(); });
        tasksDialog.show();
        styleSheet(tasksDialog, true);
        tasksDialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        historyLimit = 25;
        renderTaskList();
    }
    private void showTaskTools() {
        new AlertDialog.Builder(this).setTitle("任务工具")
            .setItems(new String[]{"复制任务诊断", "清空已结束记录"}, (dialog, which) -> {
                if (which == 0) copyDiagnostics();
                else new AlertDialog.Builder(this).setTitle("清空下载记录？")
                    .setMessage("只移除已结束的记录，不删除视频文件，也不会停止正在进行的任务。")
                    .setPositiveButton("清空记录", (confirmation, action) -> {
                        for (BatchQueue.Item item : new ArrayList<>(queue.items())) queue.removeFinished(item);
                        history.clear();
                        savedUri = null;
                        persistHistory();
                        renderQueue();
                    }).setNegativeButton("保留", null).show();
            }).setNegativeButton("关闭", null).show();
    }
    private void copyDiagnostics() {
        android.content.pm.PackageInfo provider = WebView.getCurrentWebViewPackage();
        StringBuilder report = new StringBuilder("视频留存 ").append(appVersion).append("\nAndroid ").append(android.os.Build.VERSION.RELEASE)
            .append("\nWebView ").append(provider == null ? "未知" : provider.versionName)
            .append("\n").append(queue.summary());
        for (BatchQueue.Item item : queue.items()) report.append("\n\n").append(item.status).append(" · ")
            .append(item.detail.replaceAll("https?://\\S+", "[媒体地址已隐藏]")).append("\n").append(item.link);
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("任务诊断", report.toString()));
        toast("已复制当前批次任务诊断");
    }
    private void showSettings() {
        if (settingsDialog != null && settingsDialog.isShowing()) return;
        if (settingsPanel.getParent() != null) ((android.view.ViewGroup) settingsPanel.getParent()).removeView(settingsPanel);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(settingsPanel);
        settingsDialog = new AlertDialog.Builder(this).setView(scroll).setNegativeButton("完成", null).create();
        settingsDialog.show();
        styleSheet(settingsDialog, false);
    }
    private void showAbout() {
        if (aboutDialog != null && aboutDialog.isShowing()) return;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(18), dp(22), dp(18));
        content.addView(iconHeading("关于视频留存", R.drawable.ic_launcher, INK, 22));
        content.addView(caption("当前版本 " + appVersion + "  ·  MIT 开源许可\n仅支持有权下载的抖音公开视频；解析与保存均在本机完成。", 13));
        Button source = button("GitHub 源码与问题反馈", content);
        toneButton(source, BLUE, PALE_BLUE);
        buttonIcon(source, R.drawable.ic_browser);
        source.setOnClickListener(view -> openProjectLink(ReleaseUpdates.PROJECT));
        android.widget.Switch automatic = new android.widget.Switch(this);
        automatic.setText("自动检查更新");
        automatic.setTextColor(INK);
        automatic.setMinHeight(dp(48));
        automatic.setChecked(settings.getBoolean("auto_update_check", true));
        content.addView(automatic, full());
        content.addView(caption("应用回到前台时最多每天检查一次 GitHub。不发送分享链接或下载历史，不自动下载或安装。", 12));
        automatic.setOnCheckedChangeListener((view, enabled) -> {
            settings.edit().putBoolean("auto_update_check", enabled).apply();
            if (enabled) checkForUpdates(false);
        });
        updateStatus = caption("", 13);
        updateStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(updateStatus);
        availableUpdateButton = button("查看可用更新", content);
        primary(availableUpdateButton);
        availableUpdateButton.setOnClickListener(view -> showAvailableUpdate());
        checkUpdateButton = button("检查更新", content);
        toneButton(checkUpdateButton, ACCENT, PALE_TEAL);
        buttonIcon(checkUpdateButton, R.drawable.ic_refresh);
        checkUpdateButton.setOnClickListener(view -> checkForUpdates(true));
        Button details = button("查看发布记录", content);
        toneButton(details, MUTED, BACKGROUND);
        details.setOnClickListener(view -> openProjectLink(ReleaseUpdates.RELEASES));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        aboutDialog = new AlertDialog.Builder(this).setView(scroll).setNegativeButton("完成", null).create();
        aboutDialog.setOnDismissListener(dialog -> {
            if (dialog != aboutDialog) return;
            updateStatus = null;
            checkUpdateButton = null;
            availableUpdateButton = null;
        });
        aboutDialog.show();
        styleSheet(aboutDialog, false);
        refreshUpdateUi();
    }
    private void refreshUpdateUi() {
        updateNotice.setVisibility(availableUpdate == null ? View.GONE : View.VISIBLE);
        if (availableUpdate != null) updateNotice.setText("发现新版本 " + availableUpdate.version + "  ›");
        if (updateStatus == null) return;
        String status = checkingUpdate ? "正在检查 GitHub…" : updateMessage != null ? updateMessage :
            availableUpdate != null ? "发现版本 " + availableUpdate.version : "点按下方按钮检查最新正式版本。";
        updateStatus.setText(status);
        checkUpdateButton.setEnabled(!checkingUpdate);
        availableUpdateButton.setVisibility(availableUpdate == null || checkingUpdate ? View.GONE : View.VISIBLE);
    }
    private void checkForUpdates(boolean manual) {
        if (destroyed || checkingUpdate) return;
        long now = System.currentTimeMillis();
        if (!manual && (!settings.getBoolean("auto_update_check", true) ||
            !ReleaseUpdates.isDue(settings.getLong("last_update_check", 0), now))) return;
        settings.edit().putLong("last_update_check", now).apply();
        checkingUpdate = true;
        refreshUpdateUi();
        updateExecutor.execute(() -> {
            ReleaseUpdates.Release release = null;
            String failure = null;
            try { release = ReleaseUpdates.check(appVersion); }
            catch (ReleaseUpdates.CheckException error) { failure = error.getMessage(); }
            catch (java.io.IOException error) { failure = "暂时无法检查更新，请检查网络能否访问 GitHub。"; }
            ReleaseUpdates.Release result = release;
            String problem = failure;
            handler.post(() -> {
                if (destroyed) return;
                checkingUpdate = false;
                if (problem == null) {
                    availableUpdate = result;
                    settings.edit().putString("update_tag", result == null ? "" : result.tag)
                        .putBoolean("update_apk", result != null && result.apk != null).apply();
                }
                updateMessage = problem != null ? problem : result == null ? "没有比当前版本更新的正式发布。" : "发现版本 " + result.version;
                refreshUpdateUi();
                if (manual && problem == null && result != null && aboutDialog != null && aboutDialog.isShowing()) showAvailableUpdate();
            });
        });
    }
    private void showAvailableUpdate() {
        ReleaseUpdates.Release release = availableUpdate;
        if (release == null) return;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("发现新版本 " + release.version)
            .setMessage("当前版本：" + appVersion + "\n\n" + (release.apk == null ? "尚未确认有正式 APK，请在 GitHub 发布页查看。" :
                "将用浏览器打开 GitHub 下载链接，再由 Android 确认安装。请使用同签名的正式 APK 覆盖安装，不必先卸载。"))
            .setNegativeButton("稍后", null);
        if (release.apk != null) dialog.setPositiveButton("下载 APK", (view, which) -> openProjectLink(release.apk))
            .setNeutralButton("版本说明", (view, which) -> openProjectLink(release.page));
        else dialog.setPositiveButton("打开发布页", (view, which) -> openProjectLink(release.page));
        dialog.show();
    }
    private void openProjectLink(String address) {
        if (busy || queue.running()) {
            toast("请等本批下载结束后再打开 GitHub");
            return;
        }
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address))); }
        catch (android.content.ActivityNotFoundException error) { toast("未找到可打开 GitHub 的浏览器"); }
    }
    private void styleSheet(AlertDialog dialog, boolean tall) {
        android.view.Window window = dialog.getWindow();
        window.setBackgroundDrawable(rounded(Color.WHITE, Color.WHITE));
        boolean compact = getResources().getConfiguration().screenWidthDp < 600;
        window.setGravity(compact ? android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL : android.view.Gravity.CENTER);
        int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(16), dp(600));
        window.setLayout(width, tall ? getResources().getDisplayMetrics().heightPixels * 4 / 5 : -2);
        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = 0.32f;
        window.setAttributes(params);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ACCENT);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (inputDialog != null && inputDialog.isShowing()) styleSheet(inputDialog, false);
        if (tasksDialog != null && tasksDialog.isShowing()) styleSheet(tasksDialog, true);
        if (settingsDialog != null && settingsDialog.isShowing()) styleSheet(settingsDialog, false);
        if (aboutDialog != null && aboutDialog.isShowing()) styleSheet(aboutDialog, false);
        if (itemDialog != null && itemDialog.isShowing()) styleSheet(itemDialog, false);
        if (browserContainer != null) {
            browserContainer.getLayoutParams().height = Math.min(dp(430), getResources().getDisplayMetrics().heightPixels / 2);
            browserContainer.requestLayout();
        }
    }

    private void destroyBrowser() {
        if (browser == null) return;
        browser.setWebViewClient(new WebViewClient());
        browser.stopLoading();
        browser.loadUrl("about:blank");
        browserContainer.removeView(browser);
        browser.destroy();
        browser = null;
        browserContainer.setVisibility(View.GONE);
        officialPageButton.setVisibility(View.GONE);
    }

    private void createBrowser(int task) {
        destroyBrowser();
        browser = new WebView(this);
        browserContainer.addView(browser, new LinearLayout.LayoutParams(-1, -1));
        WebSettings web = browser.getSettings();
        web.setJavaScriptEnabled(true);
        web.setDomStorageEnabled(true);
        web.setAllowFileAccess(false);
        web.setAllowContentAccess(false);
        web.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setMediaPlaybackRequiresUserGesture(false);
        web.setUseWideViewPort(true);
        web.setLoadWithOverviewMode(true);
        web.setUserAgentString(desktopAgent);
        web.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(true);
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (destroyed || view != browser) return true;
                return !pageUrl(request.getUrl().toString());
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (view != browser || !parseSession.isActive(task) || !pageUrl(url)) return;
                String resolved = idFromUrl(url);
                if (resolved == null || !parseSession.bind(task, resolved)) return;
                String canonical = "https://www.douyin.com/video/" + resolved;
                if (!desktopVideoPage(url, resolved)) view.loadUrl(canonical);
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (view != browser || !parseSession.isActive(task) || !pageUrl(url)) return;
                String resolved = idFromUrl(url);
                if (resolved != null && parseSession.bind(task, resolved) && !desktopVideoPage(url, resolved)) {
                    view.loadUrl("https://www.douyin.com/video/" + resolved);
                }
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler sslHandler, SslError error) {
                sslHandler.cancel();
                if (view == browser && parseSession.isActive(task)) pageError = "页面安全连接失败";
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                if (view == browser && request.isForMainFrame() && parseSession.isActive(task)) pageError = "官方页面网络错误 " + error.getErrorCode();
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view == browser) {
                    destroyBrowser();
                    failParse(task, "系统网页组件已退出，请更新 Android System WebView 后重试。");
                }
                return true;
            }
        });
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams full() { return new LinearLayout.LayoutParams(-1, -2); }
    private TextView text(String value, int size) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(INK);
        label.setPadding(0, dp(6), 0, dp(6));
        label.setLineSpacing(dp(3), 1);
        return label;
    }
    private Button button(String title, LinearLayout parent) {
        Button result = new Button(this);
        result.setText(title);
        result.setAllCaps(false);
        result.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xff9aaba7, ACCENT}));
        result.setTextSize(14);
        result.setTypeface(null, Typeface.BOLD);
        result.setBackgroundTintList(null);
        result.setBackground(touchBackground(0xffeaf4f0, 0xffeaf4f0));
        result.setStateListAnimator(null);
        result.setMinHeight(dp(50));
        result.setMinimumHeight(dp(50));
        result.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams params = full();
        params.setMargins(0, dp(6), 0, dp(4));
        parent.addView(result, params);
        return result;
    }
    private void setBusy(boolean value) {
        busy = value;
        boolean idle = !value && !queue.running();
        input.setEnabled(idle);
        folderButton.setEnabled(idle);
        defaultButton.setEnabled(idle);
        pasteButton.setEnabled(idle);
        updateInputPreview();
        retryButton.setVisibility(idle && queue.hasFailures() ? View.VISIBLE : View.GONE);
        cancelButton.setVisibility(queue.current() != null || queue.running() ? View.VISIBLE : View.GONE);
        if (value) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private boolean host(String hostname, String domain) { return hostname != null && (hostname.equals(domain) || hostname.endsWith("." + domain)); }
    private boolean pageUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443) && (host(uri.getHost(), "douyin.com") || host(uri.getHost(), "iesdouyin.com"));
        } catch (Exception error) { return false; }
    }
    private void startBatch() {
        if (busy || queue.running()) return;
        try {
            List<String> links = ShareLinks.extract(input.getText().toString());
            startLinks(links);
            input.setText("");
        } catch (Exception error) {
            toast(error.getMessage());
        }
    }
    private void startLinks(List<String> links) {
        if (destroyed || busy || queue.running() || queue.current() != null) return;
        history.archive(queue.items());
        queue.start(links);
        persistHistory();
        if (inputDialog != null) inputDialog.dismiss();
        beginQueue();
    }
    private void beginQueue() {
        queueGeneration++;
        taskFilter = TaskFilter.ALL;
        if (taskSearch.length() > 0) taskSearch.setText("");
        historyLimit = 25;
        taskSearch.clearFocus();
        if (tasksDialog != null && tasksDialog.isShowing()) {
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(taskSearch.getWindowToken(), 0);
        }
        if (taskScroll != null) taskScroll.scrollTo(0, 0);
        nextQueued();
        showTasks();
    }
    private void nextQueued() {
        if (destroyed || busy || !queue.running()) return;
        BatchQueue.Item item = queue.next();
        renderQueue();
        if (item == null) {
            setBusy(false);
            message.setVisibility(View.GONE);
            progress.setVisibility(View.GONE);
            homeSummary.setText("本批处理完成\n" + queue.summary());
            toast("处理完成 · " + queue.summary());
            return;
        }
        parse(item.link);
    }
    private void finishQueued(String status, String detail, Uri file) {
        if (queue.current() == null) return;
        queue.finish(status, detail, file == null ? null : file.toString());
        renderQueue();
        if (queue.running()) {
            int expectedGeneration = queueGeneration;
            handler.postDelayed(() -> {
                if (!destroyed && expectedGeneration == queueGeneration && queue.running()) nextQueued();
            }, 1800);
        } else {
            setBusy(false);
            message.setText("已停止批量任务。\n" + queue.summary());
        }
    }
    private void retryBatch() {
        if (busy || queue.running()) return;
        if (queue.retryFailures()) beginQueue();
        else toast("没有需要重试的任务");
    }
    private void renderQueue() {
        String summary = queue.items().isEmpty() ? "暂无当前任务" : queue.summary();
        queueSummary.setText(summary);
        homeSummary.setText(queue.items().isEmpty() ? history.items().isEmpty() ? "还没有下载记录" : "已保留 " + history.items().size() + " 条下载记录" : (queue.running() ? "正在按顺序处理\n" : "") + summary);
        updateHeroAction();
        tasksShortcut.setText(queue.running() ? "查看进度" : "下载记录");
        boolean hasFailures = queue.hasFailures();
        retryButton.setVisibility(hasFailures && !queue.running() && !busy ? View.VISIBLE : View.GONE);
        cancelButton.setVisibility(queue.current() != null || queue.running() ? View.VISIBLE : View.GONE);
        persistQueue();
        renderTaskList();
    }
    private LinearLayout.LayoutParams taskControlWidth() {
        LinearLayout.LayoutParams width = new LinearLayout.LayoutParams(0, -2, 1);
        width.setMargins(dp(3), dp(6), dp(3), dp(6));
        return width;
    }
    private void configureTaskTab(Button button, TaskFilter filter) {
        button.setLayoutParams(taskControlWidth());
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(6), dp(8), dp(6), dp(8));
        button.setOnClickListener(view -> {
            taskFilter = filter;
            resetTaskList();
        });
    }
    private void resetTaskList() {
        historyLimit = 25;
        renderTaskList();
        if (taskScroll != null) taskScroll.scrollTo(0, 0);
    }
    private void clearTaskRows() {
        tasksList.removeAllViews();
        itemProgress.clear();
        itemSizes.clear();
        thumbnailViews.clear();
    }
    private void renderTaskList() {
        if (tasksDialog == null || !tasksDialog.isShowing()) return;
        clearTaskRows();
        styleTaskTab(allTab, TaskFilter.ALL, BLUE, PALE_BLUE);
        styleTaskTab(savedTab, TaskFilter.SAVED, ACCENT, PALE_TEAL);
        styleTaskTab(failedTab, TaskFilter.FAILED, RED, statusSurface("error"));
        String query = taskSearch.getText().toString();
        List<BatchQueue.Item> current = taskFilter.select(queue.items(), query);
        List<BatchQueue.Item> older = taskFilter.select(history.items(), query);
        addTaskSection(queue.running() ? "当前批次" : "最近批次", current, current.size());
        addTaskSection("更早的记录", older, historyLimit);
        if (current.isEmpty() && older.isEmpty()) {
            tasksList.addView(caption(!query.trim().isEmpty() ? "没有匹配的记录，试试其他关键词。" : taskFilter == TaskFilter.SAVED ? "还没有已保存的视频。" : taskFilter == TaskFilter.FAILED ? "没有失败或已停止的记录。" : "还没有下载记录，添加链接后会显示在这里。", 14));
        }
        if (older.size() > historyLimit) {
            Button more = button("显示更多记录 · " + historyLimit + " / " + older.size(), tasksList);
            toneButton(more, BLUE, PALE_BLUE);
            more.setOnClickListener(view -> {
                historyLimit += 25;
                renderTaskList();
            });
        }
        tasksList.post(this::loadVisibleThumbnails);
    }
    private void styleTaskTab(Button button, TaskFilter filter, int color, int surface) {
        boolean selected = taskFilter == filter;
        button.setSelected(selected);
        toneButton(button, selected ? color : MUTED, selected ? surface : Color.WHITE);
    }
    private void addTaskSection(String label, List<BatchQueue.Item> items, int limit) {
        if (items.isEmpty()) return;
        TextView heading = text(label + " · " + items.size(), 13);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        tasksList.addView(heading);
        for (int index = 0; index < Math.min(limit, items.size()); index++) {
            BatchQueue.Item item = items.get(index);
            LinearLayout row = panel(tasksList, Color.WHITE);
            row.setPadding(dp(12), dp(8), dp(4), dp(8));
            LinearLayout.LayoutParams rowSpacing = (LinearLayout.LayoutParams) row.getLayoutParams();
            rowSpacing.setMargins(0, dp(4), 0, dp(4));
            String state;
            switch (item.status) {
                case "done": state = "✓ 已保存"; break;
                case "error": state = "! 失败"; break;
                case "parsing": state = "◌ 识别中"; break;
                case "downloading": state = "↓ 下载中"; break;
                case "skipped": state = "重复跳过"; break;
                case "cancelled": state = "已停止"; break;
                default: state = "等待中";
            }
            int statusColor = statusColor(item.status);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            FrameLayout cover = new FrameLayout(this);
            cover.setBackground(rounded(statusSurface(item.status), statusSurface(item.status)));
            ImageView placeholder = new ImageView(this);
            placeholder.setImageResource(item.fileUri != null ? R.drawable.ic_play : R.drawable.ic_tasks);
            placeholder.setImageTintList(ColorStateList.valueOf(statusColor));
            placeholder.setPadding(dp(18), dp(22), dp(18), dp(22));
            placeholder.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cover.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
            ImageView thumbnail = new ImageView(this);
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbnail.setClipToOutline(true);
            thumbnail.setBackground(rounded(Color.TRANSPARENT, Color.TRANSPARENT));
            cover.addView(thumbnail, new FrameLayout.LayoutParams(-1, -1));
            row.addView(cover, new LinearLayout.LayoutParams(dp(68), dp(82)));
            if (item.fileUri != null) thumbnailViews.put(thumbnail, item.fileUri);
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams bodyWidth = new LinearLayout.LayoutParams(0, -2, 1);
            bodyWidth.setMargins(dp(12), 0, 0, 0);
            row.addView(body, bodyWidth);
            LinearLayout statusLine = new LinearLayout(this);
            statusLine.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView badge = text(state, 12);
            badge.setTextColor(statusColor);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setBackground(rounded(statusSurface(item.status), statusSurface(item.status)));
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            statusLine.addView(badge);
            body.addView(statusLine);
            TextView title = text(taskTitle(item), 14);
            title.setTypeface(null, Typeface.BOLD);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            body.addView(title);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressTintList(ColorStateList.valueOf(statusColor));
            bar.setIndeterminateTintList(ColorStateList.valueOf(statusColor));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(statusSurface(item.status)));
            body.addView(bar, new LinearLayout.LayoutParams(-1, dp(4)));
            TextView size = caption("", 12);
            body.addView(size);
            itemProgress.put(item, bar);
            itemSizes.put(item, size);
            updateItemProgress(item);
            row.setBackground(touchBackground(Color.WHITE, 0xffe6eced));
            row.setContentDescription(taskTitle(item) + "，" + state + (item.fileUri == null ? "，查看任务操作" : "，播放视频"));
            row.setOnClickListener(view -> {
                if (item.fileUri == null) showItemActions(item);
                else openSavedFile(Uri.parse(item.fileUri), item, false);
            });
            if (item.fileUri != null) {
                Button more = button("⋮", row);
                more.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
                more.setMinimumWidth(0);
                more.setMinWidth(0);
                more.setMinHeight(0);
                more.setMinimumHeight(0);
                more.setTextSize(22);
                more.setPadding(0, 0, 0, 0);
                more.setContentDescription(item.title + "的更多操作");
                toneButton(more, MUTED, Color.WHITE);
                more.setOnClickListener(view -> showItemActions(item));
            } else if (item.canRetry() && !busy && !queue.running()) {
                android.widget.ImageButton retry = new android.widget.ImageButton(this);
                retry.setImageResource(R.drawable.ic_refresh);
                retry.setBackground(touchBackground(PALE_BLUE, PALE_BLUE));
                retry.setContentDescription("重试：" + taskTitle(item));
                row.addView(retry, new LinearLayout.LayoutParams(dp(48), dp(48)));
                retry.setOnClickListener(view -> redownload(item));
            }
        }
    }
    private String taskTitle(BatchQueue.Item item) {
        if (!item.title.equals("等待识别")) return item.title;
        String identifier = Uri.parse(item.link).getLastPathSegment();
        return identifier == null ? "抖音视频" : "抖音视频 · " + identifier;
    }
    private void updateItemProgress(BatchQueue.Item item) {
        ProgressBar bar = itemProgress.get(item);
        TextView size = itemSizes.get(item);
        if (bar == null || size == null) return;
        boolean downloading = item.status.equals("downloading");
        bar.setVisibility(downloading ? View.VISIBLE : View.GONE);
        bar.setIndeterminate(downloading && item.total <= 0);
        bar.setProgress(item.total > 0 ? (int) Math.min(100, item.received * 100 / item.total) : 0);
        size.setText(item.status.equals("downloading") || item.status.equals("done") ?
            formatBytes(item.received) + (downloading && item.total > 0 ? " / " + formatBytes(item.total) : "") + (item.quality == null ? "" : " · " + item.quality) : item.detail);
        size.setMaxLines(2);
        size.setEllipsize(android.text.TextUtils.TruncateAt.END);
    }
    private String formatBytes(long bytes) {
        return bytes <= 0 ? "大小未知" : String.format(Locale.CHINA, "%.1f MB", bytes / 1048576.0);
    }
    private void loadThumbnail(String value, ImageView target) {
        Bitmap cached = thumbnails.get(value);
        if (cached != null) { target.setImageBitmap(cached); return; }
        if (!pendingThumbnails.add(value)) return;
        thumbnailExecutor.execute(() -> {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(this, Uri.parse(value));
                Bitmap frame = retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, dp(68), dp(82));
                if (frame != null) {
                    thumbnails.put(value, frame);
                    handler.post(() -> {
                        if (destroyed) return;
                        for (java.util.Map.Entry<ImageView, String> entry : thumbnailViews.entrySet()) {
                            if (value.equals(entry.getValue()) && entry.getKey().isAttachedToWindow()) entry.getKey().setImageBitmap(frame);
                        }
                    });
                }
            } catch (Exception ignored) { }
            finally {
                try { retriever.release(); } catch (Exception ignored) { }
                handler.post(() -> pendingThumbnails.remove(value));
            }
        });
    }
    private void loadVisibleThumbnails() {
        if (destroyed || tasksDialog == null || !tasksDialog.isShowing()) return;
        android.graphics.Rect bounds = new android.graphics.Rect();
        for (java.util.Map.Entry<ImageView, String> entry : thumbnailViews.entrySet()) {
            if (entry.getKey().getGlobalVisibleRect(bounds)) loadThumbnail(entry.getValue(), entry.getKey());
        }
    }
    private void persistQueue() {
        try {
            JSONArray saved = new JSONArray();
            for (BatchQueue.Item item : queue.items()) {
                JSONObject value = new JSONObject();
                value.put("link", item.link);
                value.put("title", item.title);
                value.put("status", item.status);
                value.put("detail", item.detail);
                value.put("file", item.fileUri);
                value.put("video_id", item.videoId);
                writeFileMetadata(value, item);
                saved.put(value);
            }
            settings.edit().putString("queue", saved.toString()).apply();
        } catch (Exception ignored) { }
    }
    private void restoreQueue() {
        List<BatchQueue.Item> saved = new ArrayList<>();
        try {
            JSONArray values = new JSONArray(settings.getString("queue", "[]"));
            for (int index = 0; index < values.length() && index < ShareLinks.LIMIT; index++) {
                JSONObject value = values.getJSONObject(index);
                String link = ShareLinks.extract(value.getString("link")).get(0);
                BatchQueue.Item item = new BatchQueue.Item(link);
                item.title = value.optString("title", "未完成任务");
                item.status = value.optString("status", "error");
                item.detail = value.optString("detail", "");
                item.fileUri = value.isNull("file") ? null : value.optString("file", null);
                item.videoId = value.isNull("video_id") ? null : value.optString("video_id", null);
                readFileMetadata(value, item);
                if (item.fileUri != null && item.status.equals("done")) savedUri = Uri.parse(item.fileUri);
                saved.add(item);
            }
        } catch (Exception ignored) { }
        queue.restore(saved);
    }
    private void writeFileMetadata(JSONObject value, BatchQueue.Item item) throws Exception {
        value.put("received", item.received);
        value.put("total", item.total);
        value.put("location", item.location);
        value.put("quality", item.quality);
    }
    private void readFileMetadata(JSONObject value, BatchQueue.Item item) {
        item.received = value.optLong("received", 0);
        item.total = value.optLong("total", -1);
        item.location = value.isNull("location") ? null : value.optString("location", null);
        item.quality = value.isNull("quality") ? null : value.optString("quality", null);
    }
    private void persistHistory() {
        try {
            JSONArray saved = new JSONArray();
            for (BatchQueue.Item item : history.items()) {
                JSONObject value = new JSONObject();
                value.put("link", item.link).put("title", item.title).put("status", item.status).put("detail", item.detail)
                    .put("file", item.fileUri).put("video_id", item.videoId);
                writeFileMetadata(value, item);
                saved.put(value);
            }
            settings.edit().putString("history", saved.toString()).apply();
        } catch (Exception ignored) { }
    }
    private void restoreHistory() {
        List<BatchQueue.Item> saved = new ArrayList<>();
        try {
            JSONArray values = new JSONArray(settings.getString("history", "[]"));
            for (int index = 0; index < values.length() && index < DownloadHistory.LIMIT; index++) {
                JSONObject value = values.getJSONObject(index);
                BatchQueue.Item item = new BatchQueue.Item(ShareLinks.extract(value.getString("link")).get(0));
                item.title = value.optString("title", "历史视频");
                item.status = value.optString("status", "error");
                item.detail = value.optString("detail", "");
                item.fileUri = value.isNull("file") ? null : value.optString("file", null);
                item.videoId = value.isNull("video_id") ? null : value.optString("video_id", null);
                readFileMetadata(value, item);
                saved.add(item);
                if (savedUri == null && item.fileUri != null) savedUri = Uri.parse(item.fileUri);
            }
        } catch (Exception ignored) { }
        history.restore(saved);
    }
    private BatchQueue.Item findFileItem(Uri uri) {
        List<BatchQueue.Item> records = new ArrayList<>(queue.items());
        records.addAll(history.items());
        for (BatchQueue.Item item : records) if (uri.toString().equals(item.fileUri)) return item;
        return null;
    }
    private void showItemActions(BatchQueue.Item item) {
        if (itemDialog != null) itemDialog.dismiss();
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(20), dp(16), dp(20), dp(20));
        TextView heading = text(taskTitle(item), 18);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        menu.addView(heading);
        menu.addView(caption(item.status.equals("done") ? "已保存 · " + (item.quality == null ? "分辨率未知" : item.quality) + "\n直接保存播放源，不保证无水印" : item.detail, 12));
        if (item.fileUri != null) {
            menuAction(menu, "打开文件", R.drawable.ic_play, BLUE, () -> openSavedFile(Uri.parse(item.fileUri), item, false));
            menuAction(menu, "分享文件", R.drawable.ic_share, PLUM, () -> openSavedFile(Uri.parse(item.fileUri), item, true));
            menuAction(menu, "查看文件位置", R.drawable.ic_folder, AMBER, () -> showFileLocation(item));
        }
        menuAction(menu, "复制原始分享链接", R.drawable.ic_link, BLUE, () -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("分享链接", item.link));
            toast("分享链接已复制");
        });
        menuAction(menu, "在浏览器打开作品", R.drawable.ic_browser, BLUE, () -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(item.link))); }
            catch (Exception error) { toast("没有可用浏览器"); }
        });
        if (item == queue.current() || item.status.equals("waiting")) menuAction(menu, "取消此任务", R.drawable.ic_delete, RED, () -> cancelItem(item));
        else {
            menuAction(menu, item.canRetry() ? "重试此任务" : "重新下载", R.drawable.ic_refresh, BLUE, () -> redownload(item));
            menuAction(menu, "删除这条记录（保留文件）", R.drawable.ic_delete, RED, () -> new AlertDialog.Builder(this).setMessage("仅删除记录，不删除视频文件。")
                .setPositiveButton("删除记录", (dialog, which) -> {
                    queue.removeFinished(item);
                    history.remove(item);
                    persistHistory();
                    refreshSavedUri();
                    renderQueue();
                }).setNegativeButton("取消", null).show());
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(menu);
        itemDialog = new AlertDialog.Builder(this).setView(scroll).setNegativeButton("收起", null).create();
        itemDialog.show();
        styleSheet(itemDialog, false);
    }
    private void menuAction(LinearLayout menu, String title, int icon, int color, Runnable action) {
        Button entry = button(title, menu);
        entry.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        toneButton(entry, color, Color.WHITE);
        buttonIcon(entry, icon);
        entry.setOnClickListener(view -> { if (itemDialog != null) itemDialog.dismiss(); action.run(); });
    }
    private void refreshSavedUri() {
        savedUri = null;
        for (BatchQueue.Item item : history.items()) if (item.fileUri != null) { savedUri = Uri.parse(item.fileUri); break; }
        for (BatchQueue.Item item : queue.items()) if (item.fileUri != null) savedUri = Uri.parse(item.fileUri);
    }
    private void redownload(BatchQueue.Item item) {
        if (busy || queue.running()) { toast("请先等待当前批次完成，或停止全部任务"); return; }
        if (item.canRetry()) {
            if (queue.retry(item)) beginQueue();
            else startLinks(Collections.singletonList(item.link));
        } else new AlertDialog.Builder(this).setTitle("重新下载这个视频？")
            .setMessage("将保存为新文件，不会覆盖之前的视频。")
            .setPositiveButton("重新下载", (dialog, which) -> startLinks(Collections.singletonList(item.link)))
            .setNegativeButton("取消", null).show();
    }
    private void showFileLocation(BatchQueue.Item item) {
        String value = item.location == null ? "旧记录未保存目录说明。文件访问地址：\n" + item.fileUri : item.location;
        new AlertDialog.Builder(this).setTitle("保存时的位置").setMessage(value + "\n\n文件移动后，此记录不会自动追踪新位置。系统文件夹使用访问地址，不一定有可直接访问的磁盘路径。")
            .setPositiveButton("知道了", null).show();
    }
    private void openSavedFile(Uri uri, BatchQueue.Item item, boolean share) {
        fileExecutor.execute(() -> {
            String failure = null;
            try (ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(uri, "r")) {
                if (descriptor == null) throw new java.io.FileNotFoundException();
                if (descriptor.getStatSize() == 0) failure = "文件为空或已损坏，无法打开。";
            } catch (SecurityException error) {
                failure = "文件访问权限已失效。若它保存在自定义目录，请重新选择原文件夹授权；也可以重新下载。";
            } catch (java.io.FileNotFoundException error) {
                failure = "找不到原视频文件，可能已被移动、删除，或存储设备未连接。记录不会自动追踪文件的新位置。";
            } catch (Exception error) {
                failure = "暂时无法读取文件，请检查存储设备、目录权限和文件是否仍在原位置。";
            }
            String reason = failure;
            handler.post(() -> {
                if (destroyed) return;
                if (reason != null) {
                    AlertDialog.Builder warning = new AlertDialog.Builder(this).setTitle("无法访问视频文件").setMessage(reason).setNegativeButton("知道了", null);
                    if (item != null) warning.setPositiveButton("重新下载", (dialog, which) -> redownload(item));
                    warning.show();
                    return;
                }
                try {
                    Intent intent = share ? new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri) : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4");
                    intent.setClipData(ClipData.newRawUri("视频", uri));
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(share ? Intent.createChooser(intent, "分享视频文件") : intent);
                } catch (android.content.ActivityNotFoundException error) {
                    toast(share ? "没有可用的分享应用" : "未找到视频播放器，请用文件管理器打开视频");
                } catch (Exception error) { toast("打开失败，请检查文件位置和访问权限"); }
            });
        });
    }
    private String idFromUrl(String value) {
        Uri uri = Uri.parse(value);
        Matcher match = VIDEO_ID.matcher(uri.getPath() == null ? "" : uri.getPath());
        if (match.find()) return match.group(1);
        String modal = uri.getQueryParameter("modal_id");
        return modal != null && modal.matches("\\d{15,22}") ? modal : null;
    }
    private boolean desktopVideoPage(String value, String videoId) {
        Uri uri = Uri.parse(value);
        String path = uri.getPath();
        return "www.douyin.com".equals(uri.getHost()) && (("/video/" + videoId).equals(path) || ("/video/" + videoId + "/").equals(path));
    }
    private void parse(String link) {
        if (busy) return;
        progress.setVisibility(View.GONE);
        try {
            String directId = idFromUrl(link);
            int task = parseSession.begin(directId);
            parseDiagnostic = "页面加载中";
            pageError = null;
            setBusy(true);
            message.setVisibility(View.VISIBLE);
            message.setText("正在加载官方作品页…");
            createBrowser(task);
            browserContainer.setVisibility(View.VISIBLE);
            officialPageButton.setVisibility(View.VISIBLE);
            handler.postDelayed(() -> failParse(task, "识别超时（" + (pageError == null ? parseDiagnostic : pageError) + "）。请在官方页面确认能否播放；如要求登录或验证，请手动完成后重试。"), 90000);
            loadVideo(task, link);
        } catch (Exception error) {
            parseSession.cancel();
            setBusy(false);
            message.setText(error.getMessage());
            finishQueued("error", error.getMessage(), null);
        }
    }
    private void loadVideo(int task, String link) {
        if (destroyed || !parseSession.isActive(task)) return;
        browser.loadUrl(link);
        handler.postDelayed(() -> {
            if (!destroyed && parseSession.isActive(task) && parseSession.videoId(task) != null && !parseDiagnostic.equals("官方页面要求验证")) {
                pageError = null;
                browser.reload();
            }
        }, 35000);
        pollPlayer(task, 0);
    }
    private void failParse(int task, String reason) {
        if (destroyed || !parseSession.isActive(task)) return;
        parseSession.cancel();
        if (activeConnection != null) activeConnection.disconnect();
        if (browser != null) browser.stopLoading();
        setBusy(false);
        message.setText(reason);
        finishQueued("error", reason, null);
    }
    private String playerScript(String videoId) {
        try {
            if (extractionScript == null) {
                try (InputStream source = getResources().openRawResource(R.raw.player); java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = source.read(buffer)) != -1) output.write(buffer, 0, count);
                    extractionScript = output.toString("UTF-8");
                }
            }
            return extractionScript.replace("__EXPECTED_ID__", JSONObject.quote(videoId));
        } catch (Exception error) { throw new IllegalStateException("播放脚本加载失败", error); }
    }
    private void pollPlayer(int task, int attempts) {
        if (destroyed || !parseSession.isActive(task)) return;
        if (attempts >= 90) {
            failParse(task, "暂未取得当前视频地址，请检查官方页面或重置播放会话后重试。");
            return;
        }
        String expectedId = parseSession.videoId(task);
        if (expectedId == null) {
            message.setText("识别中 · 等待官方分享链接跳转；若页面要求验证，请在下方手动完成。");
            homeSummary.setText("识别中 · 等待分享链接跳转\n点击查看任务 / 取消单条");
            handler.postDelayed(() -> pollPlayer(task, attempts + 1), 1000);
            return;
        }
        browser.evaluateJavascript(playerScript(expectedId), result -> {
            if (destroyed || !parseSession.isActive(task)) return;
            JSONObject info;
            String title;
            try {
                info = new JSONObject(result);
                if (!info.has("video_id")) {
                    String state = info.optString("state");
                    parseDiagnostic = state.equals("verification") ? "官方页面要求验证" : state.equals("media") ? "播放器已出现，尚未取得当前作品地址" : state.equals("page") ? "尚未进入目标作品页" : "等待官方页面加载";
                    message.setText("识别中 · " + parseDiagnostic + "\n官方页面显示在首页下方，可手动播放或完成验证。");
                    homeSummary.setText("识别中 · " + parseDiagnostic + "\n点击查看任务 / 取消单条");
                    throw new Exception("pending");
                }
                if (!expectedId.equals(info.getString("video_id"))) throw new Exception("wrong video");
                JSONArray urls = info.getJSONArray("urls");
                if (urls.length() == 0 || urls.length() > 6) throw new Exception("no URLs");
                for (int index = 0; index < urls.length(); index++) if (!mediaUrl(urls.getString(index))) throw new Exception("invalid URL");
                title = info.getString("title");
            } catch (Exception error) {
                handler.postDelayed(() -> pollPlayer(task, attempts + 1), 1000);
                return;
            }
            if (!parseSession.finish(task, expectedId)) return;
            destroyBrowser();
            setBusy(false);
            if (queue.downloading(expectedId, title)) download(info);
            else nextQueued();
        });
    }
    private boolean mediaUrl(String value) {
        Uri uri = Uri.parse(value);
        return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443) && (host(uri.getHost(), "douyinvod.com") || host(uri.getHost(), "douyin.com") || host(uri.getHost(), "bytecdn.cn") || host(uri.getHost(), "ibytedtos.com"));
    }
    private void cancel() {
        queueGeneration++;
        queue.stop();
        cancelActive();
    }
    private void cancelItem(BatchQueue.Item item) {
        if (queue.cancelWaiting(item)) { renderQueue(); return; }
        if (queue.current() == item) cancelActive();
    }
    private void cancelActive() {
        transferSession.cancel();
        if (parseSession.isParsing()) {
            parseSession.cancel();
            if (activeConnection != null) activeConnection.disconnect();
            destroyBrowser();
            setBusy(false);
            message.setText("已取消识别。");
            finishQueued("cancelled", "用户停止识别", null);
            renderQueue();
        } else if (!busy) {
            renderQueue();
            setBusy(false);
            message.setText("已停止全部任务。\n" + queue.summary());
        } else {
            message.setText("正在取消下载并清理未完成文件…");
            HttpURLConnection connection = activeConnection;
            if (connection != null) connection.disconnect();
            renderQueue();
        }
    }
    private void updateFolder() {
        String tree = settings.getString("tree", null);
        folderLabel.setText(tree == null ? "下载 / DouyinDownloads（系统下载目录）" : "已记住所选文件夹：\n" + Uri.decode(tree));
        if (inputFolder != null) inputFolder.setText(tree == null ? "保存到：下载 / DouyinDownloads\n可在首页“保存设置”中更改" : "保存到：自定义文件夹\n可在首页“保存设置”中查看或更改");
    }
    private void releaseOldPermission(String keep) {
        String previous = settings.getString("tree", null);
        if (previous != null && !previous.equals(keep)) {
            try { getContentResolver().releasePersistableUriPermission(Uri.parse(previous), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
            catch (Exception ignored) { }
        }
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FOLDER || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        try {
            Uri tree = data.getData();
            getContentResolver().takePersistableUriPermission(tree, data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
            releaseOldPermission(tree.toString());
            settings.edit().putString("tree", tree.toString()).apply();
            updateFolder();
        } catch (Exception error) { message.setText("没有获得文件夹持久访问权限，请重新选择。"); }
    }
    private Uri createTarget(String name, String tree) throws Exception {
        if (tree != null) {
            Uri uri = Uri.parse(tree);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri));
            Uri target = DocumentsContract.createDocument(getContentResolver(), parent, "video/mp4", name);
            if (target == null) throw new Exception("无法在所选文件夹创建文件，请重新选择保存位置。");
            return target;
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/DouyinDownloads");
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri target = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (target == null) throw new Exception("无法创建下载文件。");
        return target;
    }
    private HttpURLConnection connect(String value, int task) throws Exception {
        for (int redirects = 0; redirects < 8; redirects++) {
            if (destroyed || transferSession.isCancelled(task)) throw new Exception("已取消。");
            if (!mediaUrl(value)) throw new Exception("视频跳转到了不支持的地址，已停止。");
            HttpURLConnection connection = (HttpURLConnection) new URL(value).openConnection();
            activeConnection = connection;
            boolean keep = false;
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("User-Agent", desktopAgent);
                connection.setRequestProperty("Referer", "https://www.douyin.com/");
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new Exception("视频跳转地址为空。");
                    value = new URL(new URL(value), location).toString();
                    continue;
                }
                if (status != 200) throw new Exception("视频服务器返回 HTTP " + status + "，请重新识别。");
                if (destroyed || transferSession.isCancelled(task)) throw new Exception("已取消。");
                keep = true;
                return connection;
            } finally {
                if (!keep) {
                    connection.disconnect();
                    if (activeConnection == connection) activeConnection = null;
                }
            }
        }
        throw new Exception("视频地址跳转过多。");
    }
    private void download(JSONObject selected) {
        String tree = settings.getString("tree", null);
        BatchQueue.Item downloadingItem = queue.current();
        int task = transferSession.begin();
        activeTransfer = task;
        setBusy(true);
        renderQueue();
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
        message.setText("正在下载，请保持应用在前台…");
        executor.execute(() -> {
            Uri target = null;
            try {
                String name = FileNames.video(selected.getString("title"), selected.getString("video_id"), System.currentTimeMillis());
                target = createTarget(name, tree);
                JSONArray urls = selected.getJSONArray("urls");
                Exception last = null;
                boolean success = false;
                for (int index = 0; index < urls.length() && !success; index++) {
                    if (destroyed || transferSession.isCancelled(task)) throw new Exception("已取消。");
                    try {
                        HttpURLConnection connection = connect(urls.getString(index), task);
                        try {
                            long total = connection.getContentLengthLong();
                            if (total > MAX_BYTES) throw new Exception("视频超过 2GB，已停止下载。");
                            try (InputStream source = connection.getInputStream(); OutputStream output = getContentResolver().openOutputStream(target, "wt")) {
                                if (output == null) throw new Exception("无法写入所选文件夹。");
                                byte[] header = new byte[64];
                                int count = 0;
                                while (count < header.length) {
                                    int amount = source.read(header, count, header.length - count);
                                    if (amount < 0) break;
                                    count += amount;
                                }
                                boolean mp4 = false;
                                for (int offset = 0; offset + 3 < count; offset++) if (header[offset] == 'f' && header[offset + 1] == 't' && header[offset + 2] == 'y' && header[offset + 3] == 'p') mp4 = true;
                                if (!mp4) throw new Exception("服务器未返回有效 MP4，请重新识别视频。");
                                output.write(header, 0, count);
                                long received = count;
                                long notified = 0;
                                byte[] buffer = new byte[256 * 1024];
                                int amount;
                                while ((amount = source.read(buffer)) != -1) {
                                    if (destroyed || transferSession.isCancelled(task)) throw new Exception("已取消。");
                                    received += amount;
                                    if (received > MAX_BYTES) throw new Exception("视频超过 2GB。");
                                    output.write(buffer, 0, amount);
                                    if (System.currentTimeMillis() - notified > 400) {
                                        notified = System.currentTimeMillis();
                                        final long done = received;
                                        handler.post(() -> {
                                            if (destroyed || transferSession.isCancelled(task)) return;
                                            if (downloadingItem != null) {
                                                downloadingItem.received = done;
                                                downloadingItem.total = total;
                                                updateItemProgress(downloadingItem);
                                            }
                                            progress.setIndeterminate(total <= 0);
                                            if (total > 0) progress.setProgress((int) Math.min(100, done * 100 / total));
                                            message.setText(String.format(Locale.CHINA, "正在下载 %.1f MB%s", done / 1048576.0, total > 0 ? String.format(Locale.CHINA, " / %.1f MB", total / 1048576.0) : ""));
                                            homeSummary.setText(message.getText() + "\n点击查看任务 / 取消单条");
                                        });
                                    }
                                }
                                if (destroyed || transferSession.isCancelled(task)) throw new Exception("已取消。");
                                if (received < 1024 || total >= 0 && received != total) throw new Exception("文件传输不完整，请重试。");
                            }
                            success = true;
                        } finally { connection.disconnect(); activeConnection = null; }
                    } catch (Exception error) { last = error; }
                }
                if (!success) throw last == null ? new Exception("下载失败。"): last;
                if (destroyed || transferSession.isCancelled(task)) throw new Exception("已取消。");
                if (tree == null) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(target, values, null, null);
                }
                final Uri completed = target;
                long completedSize = -1;
                int pixelWidth = 0;
                int pixelHeight = 0;
                try (ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(completed, "r")) {
                    if (descriptor != null) completedSize = descriptor.getStatSize();
                } catch (Exception ignored) { }
                MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                try {
                    metadata.setDataSource(this, completed);
                    pixelWidth = Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                    pixelHeight = Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                } catch (Exception ignored) { }
                finally { try { metadata.release(); } catch (Exception ignored) { } }
                final long fileSize = completedSize;
                final String quality = pixelWidth > 0 && pixelHeight > 0 ? pixelWidth + " × " + pixelHeight : "分辨率未知";
                handler.post(() -> {
                    if (destroyed || !transferSession.owns(task)) return;
                    if (transferSession.isCancelled(task)) {
                        executor.execute(() -> {
                            deleteTarget(completed, tree);
                            handler.post(() -> finishTransferError(task, "用户取消下载"));
                        });
                        return;
                    }
                    transferSession.finish(task);
                    if (downloadingItem != null) {
                        if (fileSize > 0) downloadingItem.received = downloadingItem.total = fileSize;
                        downloadingItem.location = (tree == null ? "下载 / DouyinDownloads" : "自定义文件夹：" + Uri.decode(tree)) + "\n" + name;
                        downloadingItem.quality = quality;
                    }
                    savedUri = completed;
                    setBusy(false);
                    progress.setIndeterminate(false);
                    progress.setProgress(100);
                    message.setText("已保存 · " + formatBytes(fileSize) + " · " + quality);
                    finishQueued("done", "已保存：" + name, completed);
                });
            } catch (Exception error) {
                if (target != null) deleteTarget(target, tree);
                handler.post(() -> finishTransferError(task, String.valueOf(error.getMessage())));
            }
        });
    }
    private void deleteTarget(Uri target, String tree) {
        try {
            if (tree == null) getContentResolver().delete(target, null, null);
            else DocumentsContract.deleteDocument(getContentResolver(), target);
        } catch (Exception ignored) { }
    }
    private void finishTransferError(int task, String reason) {
        if (destroyed || !transferSession.owns(task)) return;
        boolean wasCancelled = transferSession.isCancelled(task);
        transferSession.finish(task);
        setBusy(false);
        progress.setVisibility(View.GONE);
        message.setText(wasCancelled ? "已取消，未完成文件已尝试清理。" : "下载失败：" + reason);
        finishQueued(wasCancelled ? "cancelled" : "error", wasCancelled ? "用户取消，已尝试清理未完成文件" : reason, null);
    }
    private void acceptShare(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null) {
                input.setText(text.length() > ShareLinks.MAX_TEXT ? text.substring(0, ShareLinks.MAX_TEXT) : text);
                handler.post(this::showDownloadPanel);
            }
        }
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (busy || queue.running()) {
            toast("当前任务尚未结束，请先完成或停止，再分享新链接");
            return;
        }
        setIntent(intent);
        acceptShare(intent);
    }
    @Override public void onBackPressed() {
        if (busy || queue.running()) {
            new AlertDialog.Builder(this).setMessage("任务进行中，要取消并退出吗？").setPositiveButton("取消并退出", (dialog, which) -> { cancel(); finish(); }).setNegativeButton("继续任务", null).show();
        } else super.onBackPressed();
    }
    @Override protected void onResume() {
        super.onResume();
        checkForUpdates(false);
    }
    @Override protected void onDestroy() {
        destroyed = true;
        persistQueue();
        persistHistory();
        if (inputDialog != null) inputDialog.dismiss();
        if (tasksDialog != null) tasksDialog.dismiss();
        if (settingsDialog != null) settingsDialog.dismiss();
        if (aboutDialog != null) aboutDialog.dismiss();
        if (itemDialog != null) itemDialog.dismiss();
        transferSession.cancel();
        parseSession.cancel();
        handler.removeCallbacksAndMessages(null);
        if (activeConnection != null) activeConnection.disconnect();
        executor.shutdown();
        fileExecutor.shutdownNow();
        updateExecutor.shutdownNow();
        thumbnailExecutor.shutdownNow();
        destroyBrowser();
        super.onDestroy();
    }
}

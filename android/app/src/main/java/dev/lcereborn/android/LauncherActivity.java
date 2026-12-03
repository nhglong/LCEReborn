package dev.lcereborn.android;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class LauncherActivity extends Activity {
    private static final int REQUEST_PICK_ZIP = 1001;
    private static final String PREFS_NAME = "lcereborn_launcher";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_DOWNLOAD_URL = "download_url";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private EditText usernameInput;
    private EditText urlInput;
    private ProgressBar progressBar;
    private TextView statusText;
    private TextView pathText;
    private Button downloadButton;
    private Button importButton;
    private Button playButton;
    private volatile boolean busy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#14181F"));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(20), dp(24), dp(20));
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("LCEReborn Android Launcher");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setPadding(0, 0, 0, dp(4));
        root.addView(title);

        pathText = new TextView(this);
        pathText.setTextColor(Color.parseColor("#9AA5B1"));
        pathText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pathText.setPadding(0, 0, 0, dp(12));
        root.addView(pathText);

        TextView userLabel = makeLabel("Player Name");
        root.addView(userLabel);

        usernameInput = makeInput("Player", prefs.getString(KEY_USERNAME, "Player"));
        root.addView(usernameInput);

        TextView urlLabel = makeLabel("Game Assets Package URL (.zip)");
        root.addView(urlLabel);

        urlInput = makeInput("https://example.com/lcereborn-content.zip", prefs.getString(KEY_DOWNLOAD_URL, ""));
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(urlInput);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, dp(12), 0, dp(12));

        downloadButton = makeButton("Download .zip", "#2563EB");
        downloadButton.setOnClickListener(v -> startUrlDownload());
        actionRow.addView(downloadButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        View spacer1 = new View(this);
        actionRow.addView(spacer1, new LinearLayout.LayoutParams(dp(10), 1));

        importButton = makeButton("Import Local .zip", "#374151");
        importButton.setOnClickListener(v -> pickLocalZip());
        actionRow.addView(importButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        View spacer2 = new View(this);
        actionRow.addView(spacer2, new LinearLayout.LayoutParams(dp(10), 1));

        playButton = makeButton("Play LCEReborn", "#16A34A");
        playButton.setOnClickListener(v -> launchGame());
        actionRow.addView(playButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        root.addView(actionRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setVisibility(View.INVISIBLE);
        root.addView(progressBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#E5E7EB"));
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusText.setPadding(0, dp(8), 0, 0);
        root.addView(statusText);

        setContentView(scroll);

        File baseDir = getGameBaseDir();
        pathText.setText("Game directory: " + baseDir.getAbsolutePath());

        extractBundledResourcesAsync();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private File getGameBaseDir() {
        File baseDir = getExternalFilesDir(null);
        return baseDir != null ? baseDir : getFilesDir();
    }

    private void setBusy(boolean isBusy, String message) {
        busy = isBusy;
        mainHandler.post(() -> {
            downloadButton.setEnabled(!isBusy);
            importButton.setEnabled(!isBusy);
            playButton.setEnabled(!isBusy);
            progressBar.setVisibility(isBusy ? View.VISIBLE : View.INVISIBLE);
            if (message != null) {
                statusText.setText(message);
            }
        });
    }

    private void updateProgress(int percent, String message) {
        mainHandler.post(() -> {
            if (percent < 0) {
                progressBar.setIndeterminate(true);
            } else {
                progressBar.setIndeterminate(false);
                progressBar.setProgress(Math.min(100, Math.max(0, percent)));
            }
            if (message != null) {
                statusText.setText(message);
            }
        });
    }

    private void extractBundledResourcesAsync() {
        setBusy(true, "Preparing bundled interface resources...");
        executor.execute(() -> {
            try {
                File resourceDir = new File(getGameBaseDir(), "resources");
                resourceDir.mkdirs();
                copyAssetDir(getAssets(), "", resourceDir);
                updateReadyStatus();
            } catch (Exception e) {
                setBusy(false, "Resource setup warning: " + e.getMessage());
            }
        });
    }

    private void updateReadyStatus() {
        File contentDir = new File(getGameBaseDir(), "content");
        String[] files = contentDir.list();
        boolean hasContent = files != null && files.length > 0;
        setBusy(false, hasContent
                ? "Game content found in content/. Ready to play!"
                : "No game content yet. Download a .zip package or import one from storage.");
    }

    private void startUrlDownload() {
        if (busy) return;
        String urlStr = urlInput.getText().toString().trim();
        if (urlStr.isEmpty()) {
            statusText.setText("Enter a .zip download URL first.");
            return;
        }
        savePrefs();
        setBusy(true, "Connecting to " + urlStr + "...");
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(urlStr);
                for (int redirects = 0; redirects < 5; redirects++) {
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setInstanceFollowRedirects(true);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    int code = conn.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String location = conn.getHeaderField("Location");
                        conn.disconnect();
                        if (location == null) break;
                        url = new URL(url, location);
                        continue;
                    }
                    break;
                }
                if (conn == null || conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    int code = conn != null ? conn.getResponseCode() : -1;
                    setBusy(false, "Download failed (HTTP " + code + ")");
                    return;
                }

                long total = conn.getContentLengthLong();
                File tmpZip = new File(getCacheDir(), "download.zip");
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(tmpZip)) {
                    byte[] buf = new byte[65536];
                    long downloaded = 0;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        downloaded += n;
                        if (total > 0) {
                            int pct = (int) ((downloaded * 100L) / total);
                            updateProgress(pct, "Downloading... " + pct + "% (" + (downloaded / (1024 * 1024)) + " MB)");
                        } else {
                            updateProgress(-1, "Downloading... " + (downloaded / (1024 * 1024)) + " MB");
                        }
                    }
                }

                updateProgress(-1, "Extracting game assets...");
                try (InputStream zipStream = new BufferedInputStream(new java.io.FileInputStream(tmpZip))) {
                    extractZipToGameDir(zipStream);
                }
                tmpZip.delete();
                updateReadyStatus();
            } catch (Exception e) {
                setBusy(false, "Download error: " + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void pickLocalZip() {
        if (busy) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        startActivityForResult(intent, REQUEST_PICK_ZIP);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_ZIP && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            setBusy(true, "Importing selected .zip...");
            executor.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) {
                        setBusy(false, "Could not open selected file.");
                        return;
                    }
                    updateProgress(-1, "Extracting game assets...");
                    extractZipToGameDir(new BufferedInputStream(in));
                    updateReadyStatus();
                } catch (Exception e) {
                    setBusy(false, "Import error: " + e.getMessage());
                }
            });
        }
    }

    private void extractZipToGameDir(InputStream inputStream) throws IOException {
        File baseDir = getGameBaseDir();
        File contentDir = new File(baseDir, "content");
        contentDir.mkdirs();

        String canonicalBase = baseDir.getCanonicalPath();
        String canonicalContent = contentDir.getCanonicalPath();

        try (ZipInputStream zis = new ZipInputStream(inputStream)) {
            ZipEntry entry;
            byte[] buf = new byte[65536];
            int count = 0;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                while (name.startsWith("/")) name = name.substring(1);
                if (name.isEmpty()) continue;

                // If the zip already has top-level content/ or packs/ or resources/, extract into baseDir;
                // otherwise extract directly into contentDir.
                boolean hasKnownRoot = name.startsWith("content/") || name.startsWith("packs/")
                        || name.startsWith("resources/") || name.startsWith("saves/");
                File targetRoot = hasKnownRoot ? baseDir : contentDir;
                String canonicalRoot = hasKnownRoot ? canonicalBase : canonicalContent;

                File outFile = new File(targetRoot, name);
                if (!outFile.getCanonicalPath().startsWith(canonicalRoot + File.separator)) {
                    throw new IOException("Unsafe zip entry: " + name);
                }
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        int n;
                        while ((n = zis.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                        }
                    }
                    count++;
                    if (count % 50 == 0) {
                        updateProgress(-1, "Extracted " + count + " files...");
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private void copyAssetDir(AssetManager assets, String assetPath, File outDir) throws IOException {
        String[] list = assets.list(assetPath);
        if (list == null || list.length == 0) return;
        for (String name : list) {
            // Skip Android system asset folders
            if (assetPath.isEmpty() && (name.equals("images") || name.equals("webkit") || name.equals("geoid_height_map"))) {
                continue;
            }
            String childPath = assetPath.isEmpty() ? name : (assetPath + "/" + name);
            String[] sub = assets.list(childPath);
            File outFile = new File(outDir, name);
            if (sub != null && sub.length > 0) {
                outFile.mkdirs();
                copyAssetDir(assets, childPath, outFile);
            } else if (!outFile.exists()) {
                try (InputStream in = assets.open(childPath);
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                }
            }
        }
    }

    private void savePrefs() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(KEY_USERNAME, usernameInput.getText().toString().trim())
                .putString(KEY_DOWNLOAD_URL, urlInput.getText().toString().trim())
                .apply();
    }

    private void launchGame() {
        savePrefs();
        Intent intent = new Intent(this, LceGameActivity.class);
        intent.putExtra(LceGameActivity.EXTRA_USERNAME, usernameInput.getText().toString().trim());
        startActivity(intent);
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#CBD5E1"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setPadding(0, dp(8), 0, dp(4));
        return tv;
    }

    private EditText makeInput(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(Color.parseColor("#64748B"));
        et.setBackgroundColor(Color.parseColor("#1E293B"));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        et.setSingleLine(true);
        et.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return et;
    }

    private Button makeButton(String text, String hexColor) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.parseColor(hexColor));
        btn.setAllCaps(false);
        return btn;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}

package dev.lcereborn.android;

import android.content.Intent;
import org.libsdl.app.SDLActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class LceGameActivity extends SDLActivity {
    public static final String EXTRA_USERNAME = "username";

    @Override
    protected String[] getLibraries() {
        return new String[] {
            "SDL3",
            "main"
        };
    }

    @Override
    protected String[] getArguments() {
        File baseDir = getExternalFilesDir(null);
        if (baseDir == null) {
            baseDir = getFilesDir();
        }
        File contentDir = new File(baseDir, "content");
        File saveDir = new File(baseDir, "saves");
        File packsDir = new File(baseDir, "packs");
        File resourceDir = new File(baseDir, "resources");
        File logDir = new File(baseDir, "logs");

        contentDir.mkdirs();
        saveDir.mkdirs();
        packsDir.mkdirs();
        resourceDir.mkdirs();
        logDir.mkdirs();

        List<String> args = new ArrayList<>();
        args.add("--content-dir");
        args.add(contentDir.getAbsolutePath());
        args.add("--save-dir");
        args.add(saveDir.getAbsolutePath());
        args.add("--packs-dir");
        args.add(packsDir.getAbsolutePath());
        args.add("--resource-dir");
        args.add(resourceDir.getAbsolutePath());
        args.add("--log-dir");
        args.add(logDir.getAbsolutePath());

        Intent intent = getIntent();
        if (intent != null) {
            String username = intent.getStringExtra(EXTRA_USERNAME);
            if (username != null && !username.trim().isEmpty()) {
                args.add("--username");
                args.add(username.trim());
            }
        }
        return args.toArray(new String[0]);
    }
}

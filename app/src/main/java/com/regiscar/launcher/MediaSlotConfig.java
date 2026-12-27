package com.regiscar.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class MediaSlotConfig {
    private static final String PREFS = "regiscar_media_slots";

    // Left Card Navigation / Car Modes
    public static final String LEFT_CAR = "car";
    public static final String LEFT_WAZE = "waze";
    public static final String LEFT_MAPS = "maps";

    // Center Card Audio Modes
    public static final String AUDIO_RADIO = "radio";
    public static final String AUDIO_SPOTIFY = "spotify";
    public static final String AUDIO_YTMUSIC = "ytmusic";
    public static final String AUDIO_MP3 = "mp3";
    public static final String AUDIO_CUSTOM = "custom_audio";

    // Right Card Video Modes
    public static final String VIDEO_YOUTUBE_MINI = "youtube_mini";
    public static final String VIDEO_WEB_CHANNEL = "web_channel";
    public static final String VIDEO_LOCAL_MP4 = "local_mp4";
    public static final String VIDEO_APP = "video_app";

    public static class WebChannel {
        public final String id;
        public final String name;
        public final String url;

        public WebChannel(String id, String name, String url) {
            this.id = id;
            this.name = name;
            this.url = url;
        }
    }

    public static final WebChannel[] WEB_CHANNELS = new WebChannel[]{
            new WebChannel("yt_home", "YouTube Mini (Player Embutido)", "https://m.youtube.com"),
            new WebChannel("sbt_live", "SBT Ao Vivo (YouTube)", "https://m.youtube.com/results?search_query=sbt+ao+vivo"),
            new WebChannel("jp_live", "Jovem Pan News Ao Vivo", "https://m.youtube.com/results?search_query=jovem+pan+news+ao+vivo"),
            new WebChannel("cnn_live", "CNN Brasil Ao Vivo", "https://m.youtube.com/results?search_query=cnn+brasil+ao+vivo"),
            new WebChannel("record_live", "Record News Ao Vivo", "https://m.youtube.com/results?search_query=record+news+ao+vivo"),
            new WebChannel("band_live", "Band Jornalismo Ao Vivo", "https://m.youtube.com/results?search_query=band+jornalismo+ao+vivo")
    };

    private final SharedPreferences prefs;

    public MediaSlotConfig(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // v1.5.0: default back to embedded YouTube player INSIDE the card (no floating PiP)
        if (!prefs.getBoolean("migrated_v150_inline_yt", false)) {
            prefs.edit()
                    .putString("video_mode", VIDEO_YOUTUBE_MINI)
                    .putString("video_title", "YouTube")
                    .putString("video_url", "https://m.youtube.com")
                    .putBoolean("migrated_v150_inline_yt", true)
                    .apply();
        }
    }

    // --- Left Card Slot (Car / Waze / Maps) ---
    public String getLeftMode() {
        return prefs.getString("left_mode", LEFT_CAR);
    }

    public void setLeftMode(String mode) {
        prefs.edit().putString("left_mode", mode).apply();
    }

    // --- Audio Slot ---
    public String getAudioMode() {
        return prefs.getString("audio_mode", AUDIO_RADIO);
    }

    public void setAudioMode(String mode) {
        prefs.edit().putString("audio_mode", mode).apply();
    }

    public String getCustomAudioPackage() {
        return prefs.getString("custom_audio_pkg", "");
    }

    public void setCustomAudioPackage(String pkg) {
        prefs.edit().putString("custom_audio_pkg", pkg).apply();
    }

    public String getPreferredAudioPackage() {
        String mode = getAudioMode();
        if (AUDIO_SPOTIFY.equals(mode)) return "com.spotify.music";
        if (AUDIO_YTMUSIC.equals(mode)) return "com.google.android.apps.youtube.music";
        if (AUDIO_MP3.equals(mode)) return "com.nwd.android.music.ui";
        if (AUDIO_CUSTOM.equals(mode)) return getCustomAudioPackage();
        return "";
    }

    // --- Video Slot ---
    public String getVideoMode() {
        return prefs.getString("video_mode", VIDEO_YOUTUBE_MINI);
    }

    public boolean hasExplicitVideoConfig() {
        return prefs.contains("video_mode");
    }

    public void setVideoMode(String mode) {
        prefs.edit().putString("video_mode", mode).apply();
    }

    public String getVideoUrl() {
        return prefs.getString("video_url", "https://m.youtube.com");
    }

    public String getVideoTitle() {
        return prefs.getString("video_title", "YouTube");
    }

    public void setWebVideo(String mode, String title, String url) {
        prefs.edit()
                .putString("video_mode", mode)
                .putString("video_title", title)
                .putString("video_url", url)
                .apply();
    }

    public String getVideoAppPackage() {
        return prefs.getString("video_app_pkg", "");
    }

    public String resolvePreferredVideoPackage(AppRegistry registry) {
        String saved = getVideoAppPackage();
        if (saved != null && !saved.isEmpty() && registry.isInstalled(saved)) {
            return saved;
        }
        String[] candidates = new String[]{
                "app.revanced.android.youtube",
                "app.rvx.android.youtube",
                "com.vanced.android.youtube",
                "com.google.android.youtube",
                "com.liskovsoft.smarttubetv",
                "com.globo.globotv",
                "com.netflix.mediaclient",
                "com.nwd.android.video.ui"
        };
        for (String c : candidates) {
            if (registry.isInstalled(c)) return c;
        }
        return (saved != null && !saved.isEmpty()) ? saved : "com.google.android.youtube";
    }

    public void setVideoApp(String pkg, String label) {
        prefs.edit()
                .putString("video_mode", VIDEO_APP)
                .putString("video_app_pkg", pkg)
                .putString("video_title", label)
                .apply();
    }

    public String getLocalVideoPath() {
        return prefs.getString("local_video_path", "");
    }

    public void setLocalVideo(String path, String title) {
        prefs.edit()
                .putString("video_mode", VIDEO_LOCAL_MP4)
                .putString("local_video_path", path)
                .putString("video_title", title)
                .apply();
    }

    public static List<File> scanLocalVideos() {
        List<File> found = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        File[] dirs = new File[]{
                new File(ext, "RegisCar/videos"),
                new File(ext, "Movies"),
                new File(ext, "Download"),
                new File(ext, "Video")
        };
        for (File d : dirs) {
            if (!d.exists() || !d.isDirectory()) continue;
            File[] files = d.listFiles();
            if (files == null) continue;
            Arrays.sort(files, new Comparator<File>() {
                @Override public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
            });
            for (File f : files) {
                if (!f.isFile() || f.length() < 10240) continue;
                String n = f.getName().toLowerCase();
                if (n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm") || n.endsWith(".3gp")) {
                    found.add(f);
                }
            }
        }
        return found;
    }
}

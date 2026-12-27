package com.regiscar.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

public class BrandIcons {

    public static Drawable getTabIcon(Context ctx, AppRegistry registry, String key, int sizePx) {
        // Use real installed app icon when available for third-party apps; otherwise crisp full-color brand icon
        if (registry != null) {
            String pkg = null;
            if ("waze".equals(key)) pkg = "com.waze";
            else if ("maps".equals(key)) pkg = "com.google.android.apps.maps";
            else if ("spotify".equals(key)) pkg = "com.spotify.music";
            else if ("ytmusic".equals(key)) pkg = "com.google.android.apps.youtube.music";
            else if ("radio".equals(key)) pkg = registry.isInstalled("com.lelong.k4811.radio") ? "com.lelong.k4811.radio" : "com.nwd.radio";
            if (pkg != null) {
                Drawable real = registry.getAppIcon(pkg);
                if (real != null) return real;
            }
        }
        return new BitmapDrawable(ctx.getResources(), drawBrandBitmap(key, Math.max(48, sizePx)));
    }

    public static Drawable createAllAppsDrawable(Context ctx, int sizePx, int accentColor) {
        int s = Math.max(64, sizePx);
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // Rounded badge background with sleek automotive gradient
        float pad = s * 0.04f;
        float radius = s * 0.24f;
        RectF bg = new RectF(pad, pad, s - pad, s - pad);
        p.setShader(new LinearGradient(0, 0, s, s,
                Color.parseColor("#18324E"), Color.parseColor("#0C1829"), Shader.TileMode.CLAMP));
        c.drawRoundRect(bg, radius, radius, p);
        p.setShader(null);

        // Glowing subtle border in theme accent
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.045f);
        p.setColor(accentColor);
        c.drawRoundRect(bg, radius, radius, p);

        // 3x3 colorful/modern rounded app-drawer grid
        p.setStyle(Paint.Style.FILL);
        int[] tileColors = new int[]{
                accentColor, Color.parseColor("#FFFFFF"), Color.parseColor("#38BDF8"),
                Color.parseColor("#FFFFFF"), accentColor, Color.parseColor("#FFFFFF"),
                Color.parseColor("#38BDF8"), Color.parseColor("#FFFFFF"), accentColor
        };
        float gridMargin = s * 0.21f;
        float gap = s * 0.075f;
        float cell = (s - 2f * gridMargin - 2f * gap) / 3f;
        float cellR = cell * 0.30f;

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                float left = gridMargin + col * (cell + gap);
                float top = gridMargin + row * (cell + gap);
                p.setColor(tileColors[row * 3 + col]);
                c.drawRoundRect(new RectF(left, top, left + cell, top + cell), cellR, cellR, p);
            }
        }
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    public static Bitmap drawBrandBitmap(String key, int s) {
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = s * 0.24f;
        RectF full = new RectF(1, 1, s - 1, s - 1);

        if ("spotify".equals(key)) {
            // Official Spotify green circle + 3 curved sound waves
            p.setColor(Color.parseColor("#1DB954"));
            c.drawCircle(s / 2f, s / 2f, s * 0.48f, p);
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(s * 0.085f);
            c.drawArc(new RectF(s * 0.16f, s * 0.28f, s * 0.84f, s * 0.88f), -135, 90, false, p);
            p.setStrokeWidth(s * 0.072f);
            c.drawArc(new RectF(s * 0.22f, s * 0.44f, s * 0.78f, s * 0.94f), -135, 90, false, p);
            p.setStrokeWidth(s * 0.062f);
            c.drawArc(new RectF(s * 0.28f, s * 0.60f, s * 0.72f, s * 1.00f), -135, 90, false, p);
            return bmp;
        }

        if ("ytmusic".equals(key)) {
            // Official YouTube Music red circle + white inner ring + play triangle
            p.setColor(Color.parseColor("#FF0000"));
            c.drawCircle(s / 2f, s / 2f, s * 0.48f, p);
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * 0.065f);
            c.drawCircle(s / 2f, s / 2f, s * 0.30f, p);
            p.setStyle(Paint.Style.FILL);
            Path tri = new Path();
            tri.moveTo(s * 0.43f, s * 0.36f);
            tri.lineTo(s * 0.43f, s * 0.64f);
            tri.lineTo(s * 0.65f, s * 0.50f);
            tri.close();
            c.drawPath(tri, p);
            return bmp;
        }

        if ("waze".equals(key)) {
            // Waze sky-blue badge + white Waze car-ghost
            p.setColor(Color.parseColor("#33CCFF"));
            c.drawRoundRect(full, r, r, p);
            p.setColor(Color.WHITE);
            c.drawOval(new RectF(s * 0.18f, s * 0.22f, s * 0.84f, s * 0.72f), p);
            // Dark outline/eyes/wheels
            p.setColor(Color.parseColor("#182230"));
            c.drawCircle(s * 0.36f, s * 0.76f, s * 0.09f, p);
            c.drawCircle(s * 0.68f, s * 0.76f, s * 0.09f, p);
            c.drawCircle(s * 0.46f, s * 0.44f, s * 0.055f, p);
            c.drawCircle(s * 0.66f, s * 0.44f, s * 0.055f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * 0.055f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawArc(new RectF(s * 0.44f, s * 0.44f, s * 0.68f, s * 0.62f), 20, 140, false, p);
            return bmp;
        }

        if ("maps".equals(key)) {
            // Google Maps pin badge
            p.setColor(Color.WHITE);
            c.drawRoundRect(full, r, r, p);
            // Pin body (multi-color Google Maps quadrants)
            float cx = s * 0.50f;
            float cy = s * 0.40f;
            float pr = s * 0.27f;
            RectF oval = new RectF(cx - pr, cy - pr, cx + pr, cy + pr);
            p.setColor(Color.parseColor("#EA4335")); // Red top-left
            c.drawArc(oval, 180, 90, true, p);
            p.setColor(Color.parseColor("#4285F4")); // Blue top-right
            c.drawArc(oval, 270, 110, true, p);
            p.setColor(Color.parseColor("#FBBC04")); // Yellow bottom-left
            c.drawArc(oval, 110, 70, true, p);
            p.setColor(Color.parseColor("#34A853")); // Green bottom-right + tip
            Path tip = new Path();
            tip.moveTo(cx - pr * 0.70f, cy + pr * 0.55f);
            tip.lineTo(cx + pr * 0.70f, cy + pr * 0.55f);
            tip.lineTo(cx, s * 0.87f);
            tip.close();
            c.drawPath(tip, p);
            c.drawArc(oval, 20, 90, true, p);
            p.setColor(Color.WHITE);
            c.drawCircle(cx, cy, pr * 0.42f, p);
            return bmp;
        }

        if ("mp3".equals(key)) {
            // Vibrant purple-orange MP3 music note badge
            p.setShader(new LinearGradient(0, 0, s, s,
                    Color.parseColor("#9C27B0"), Color.parseColor("#FF6D00"), Shader.TileMode.CLAMP));
            c.drawRoundRect(full, r, r, p);
            p.setShader(null);
            p.setColor(Color.WHITE);
            p.setStrokeWidth(s * 0.08f);
            c.drawLine(s * 0.36f, s * 0.66f, s * 0.36f, s * 0.28f, p);
            c.drawLine(s * 0.68f, s * 0.60f, s * 0.68f, s * 0.22f, p);
            c.drawLine(s * 0.33f, s * 0.28f, s * 0.71f, s * 0.22f, p);
            c.drawCircle(s * 0.30f, s * 0.70f, s * 0.11f, p);
            c.drawCircle(s * 0.62f, s * 0.64f, s * 0.11f, p);
            return bmp;
        }

        if ("radio".equals(key)) {
            // Vibrant cyan-blue FM Radio badge
            p.setShader(new LinearGradient(0, 0, s, s,
                    Color.parseColor("#0288D1"), Color.parseColor("#00E5FF"), Shader.TileMode.CLAMP));
            c.drawRoundRect(full, r, r, p);
            p.setShader(null);
            p.setColor(Color.parseColor("#0B1622"));
            c.drawRoundRect(new RectF(s * 0.16f, s * 0.34f, s * 0.84f, s * 0.78f), s * 0.10f, s * 0.10f, p);
            p.setColor(Color.WHITE);
            p.setStrokeWidth(s * 0.055f);
            c.drawLine(s * 0.26f, s * 0.34f, s * 0.66f, s * 0.16f, p);
            c.drawRect(s * 0.24f, s * 0.44f, s * 0.56f, s * 0.66f, p);
            p.setColor(Color.parseColor("#FF7043"));
            c.drawCircle(s * 0.70f, s * 0.56f, s * 0.10f, p);
            return bmp;
        }

        // Default "car": sleek silver/cyan rear-view car icon with glowing red taillights
        p.setShader(new LinearGradient(0, 0, s, s,
                Color.parseColor("#132A46"), Color.parseColor("#00ACC1"), Shader.TileMode.CLAMP));
        c.drawRoundRect(full, r, r, p);
        p.setShader(null);
        // Car cabin + body
        p.setColor(Color.parseColor("#CFD8DC"));
        Path car = new Path();
        car.moveTo(s * 0.22f, s * 0.48f);
        car.lineTo(s * 0.30f, s * 0.26f);
        car.lineTo(s * 0.70f, s * 0.26f);
        car.lineTo(s * 0.78f, s * 0.48f);
        car.lineTo(s * 0.84f, s * 0.52f);
        car.lineTo(s * 0.84f, s * 0.72f);
        car.lineTo(s * 0.16f, s * 0.72f);
        car.lineTo(s * 0.16f, s * 0.52f);
        car.close();
        c.drawPath(car, p);
        // Rear window
        p.setColor(Color.parseColor("#1C2B3A"));
        c.drawRoundRect(new RectF(s * 0.31f, s * 0.31f, s * 0.69f, s * 0.47f), s * 0.04f, s * 0.04f, p);
        // Glowing red taillights
        p.setColor(Color.parseColor("#FF1744"));
        c.drawRoundRect(new RectF(s * 0.20f, s * 0.53f, s * 0.34f, s * 0.62f), s * 0.03f, s * 0.03f, p);
        c.drawRoundRect(new RectF(s * 0.66f, s * 0.53f, s * 0.80f, s * 0.62f), s * 0.03f, s * 0.03f, p);
        // Wheels
        p.setColor(Color.parseColor("#0B1018"));
        c.drawRoundRect(new RectF(s * 0.21f, s * 0.71f, s * 0.34f, s * 0.82f), s * 0.03f, s * 0.03f, p);
        c.drawRoundRect(new RectF(s * 0.66f, s * 0.71f, s * 0.79f, s * 0.82f), s * 0.03f, s * 0.03f, p);
        return bmp;
    }
}

package com.regiscar.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Locale;

/**
 * Interactive visual License Plate Visibility & Position Editor for the Home screen vehicle!
 * Lets the driver:
 * - Toggle plate visibility ON/OFF on the Home screen vehicle
 * - Drag the plate with a finger directly on the live car photo OR nudge with large Drive-Safe arrows
 * - Resize plate scale (- / +)
 * - Apply 1-tap presets (Para-choque / Tampa / Padrão do Modelo)
 * - Save position individually per car model!
 */
public class PlatePositionDialog {

    public static void show(final Context ctx,
                            final CarCatalog catalog,
                            final CarCatalog.CarModel car,
                            final ThemeConfig.ThemePalette palette,
                            final Runnable onSaved) {
        if (ctx == null || catalog == null || car == null) return;
        final float d = ctx.getResources().getDisplayMetrics().density;
        final int accent = palette != null ? palette.accent : Color.parseColor("#00E5FF");
        final int bg = palette != null ? palette.bg : Color.parseColor("#0A0E14");
        final int cardBg = palette != null ? palette.cardBg : Color.parseColor("#111722");
        final int btnBg = palette != null ? palette.btnBg : Color.parseColor("#1A2332");
        final int textPri = palette != null ? palette.textPrimary : Color.WHITE;
        final int textSec = palette != null ? palette.textSecondary : Color.parseColor("#9BA7B4");
        final int stroke = palette != null ? palette.cardStroke : Color.parseColor("#243044");
        final int onAccent = (palette != null && palette.isLight) ? Color.WHITE : Color.parseColor("#0A0E14");

        // Load current vehicle plate + style
        String plate = "";
        String city = "";
        int style = 0;
        try {
            TripComputerStore.VehicleProfile vp = new TripComputerStore(ctx).loadVehicle();
            if (vp != null && !TextUtils.isEmpty(vp.plate)) plate = vp.plate.trim();
        } catch (Exception ignored) {}
        try {
            File sf = new File(Environment.getExternalStorageDirectory(), "RegisCar/plate_style.json");
            if (sf.exists() && sf.length() > 5) {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(sf), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject o = new JSONObject(sb.toString());
                style = o.optInt("style", 0);
                city = o.optString("city", "");
                if (TextUtils.isEmpty(plate)) plate = o.optString("plate", "").trim();
            }
        } catch (Exception ignored) {}
        final String displayPlate = TextUtils.isEmpty(plate) ? "REG2026" : plate;

        CarCatalog.PlatePlacement initial = catalog.getPlatePlacement(car.id);
        final float[] st = new float[]{initial.cx, initial.cy, initial.scale};
        final boolean[] vis = new boolean[]{catalog.isHomePlateVisible()};

        ScrollView sv = new ScrollView(ctx);
        sv.setBackgroundColor(bg);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
        sv.addView(root);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText("Posição & Visibilidade da Placa — " + car.name);
        tvTitle.setTextColor(accent);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvTitle.setTypeface(null, Typeface.BOLD);
        root.addView(tvTitle);

        TextView tvHint = new TextView(ctx);
        tvHint.setText("Toque e arraste a placa diretamente sobre o carro ou use os botões abaixo. A posição fica salva individualmente para este modelo!");
        tvHint.setTextColor(textSec);
        tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvHint.setPadding(0, (int) (4 * d), 0, (int) (10 * d));
        root.addView(tvHint);

        // Visibility toggle
        final CheckBox cbShow = new CheckBox(ctx);
        cbShow.setText("Exibir placa no carro da Tela Principal");
        cbShow.setTextColor(textPri);
        cbShow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        cbShow.setTypeface(null, Typeface.BOLD);
        cbShow.setChecked(vis[0]);
        cbShow.setPadding(0, (int) (4 * d), 0, (int) (8 * d));
        root.addView(cbShow);

        // Live interactive car preview
        final CarRoadView preview = new CarRoadView(ctx);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (235 * d));
        pvLp.bottomMargin = (int) (8 * d);
        preview.setLayoutParams(pvLp);
        preview.setThemeColors(accent, cardBg);
        preview.setAnimating(false);
        final Bitmap previewBmp = catalog.loadBitmap(car, 600);
        if (previewBmp != null) preview.setCarBitmap(previewBmp);
        preview.setLicensePlate(displayPlate, city, style, car.id);
        preview.setPlateVisible(vis[0]);
        preview.setPlatePlacement(st[0], st[1], st[2]);
        root.addView(preview);

        final TextView tvCoords = new TextView(ctx);
        tvCoords.setTextColor(textSec);
        tvCoords.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvCoords.setGravity(Gravity.CENTER);
        tvCoords.setPadding(0, 0, 0, (int) (8 * d));
        root.addView(tvCoords);

        final Runnable refreshLabel = new Runnable() {
            @Override public void run() {
                preview.setPlateVisible(vis[0]);
                preview.setPlatePlacement(st[0], st[1], st[2]);
                if (!vis[0]) {
                    tvCoords.setText("Placa OCULTA na Tela Principal (toque na caixa acima para exibir)");
                } else {
                    tvCoords.setText(String.format(Locale.US,
                            "Posição X: %d%%  •  Altura Y: %d%%  •  Tamanho: %d%%  (arraste na foto ou use as setas)",
                            Math.round(st[0] * 100f), Math.round(st[1] * 100f), Math.round(st[2] * 100f)));
                }
            }
        };
        refreshLabel.run();

        preview.setInteractivePlateDrag(true, new CarRoadView.PlateDragListener() {
            @Override public void onPlatePositionChanged(float cx, float cy) {
                st[0] = cx;
                st[1] = cy;
                if (!vis[0]) {
                    vis[0] = true;
                    cbShow.setChecked(true);
                }
                refreshLabel.run();
            }
        });

        cbShow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                vis[0] = cbShow.isChecked();
                refreshLabel.run();
            }
        });

        // Row 1: 1-Tap Presets (Bumper / Trunk / Model Default)
        LinearLayout presetRow = new LinearLayout(ctx);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (46 * d));
        prLp.bottomMargin = (int) (8 * d);
        presetRow.setLayoutParams(prLp);

        Button bBumper = makeStyledBtn(ctx, "Para-choque (Baixo)", btnBg, accent, stroke, d);
        bBumper.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        bBumper.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                vis[0] = true; cbShow.setChecked(true);
                st[0] = 0.500f; st[1] = 0.720f; st[2] = 1.15f;
                refreshLabel.run();
            }
        });
        presetRow.addView(bBumper);

        Button bTrunk = makeStyledBtn(ctx, "Tampa (Alto)", btnBg, textPri, stroke, d);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        trLp.leftMargin = (int) (6 * d);
        bTrunk.setLayoutParams(trLp);
        bTrunk.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                vis[0] = true; cbShow.setChecked(true);
                st[0] = 0.500f; st[1] = 0.614f; st[2] = 1.00f;
                refreshLabel.run();
            }
        });
        presetRow.addView(bTrunk);

        Button bReset = makeStyledBtn(ctx, "↺ Padrão", btnBg, Color.parseColor("#FFB74D"), stroke, d);
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.8f);
        rsLp.leftMargin = (int) (6 * d);
        bReset.setLayoutParams(rsLp);
        bReset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                CarCatalog.PlatePlacement def = CarCatalog.getDefaultPlatePlacement(car.id);
                st[0] = def.cx; st[1] = def.cy; st[2] = def.scale;
                refreshLabel.run();
            }
        });
        presetRow.addView(bReset);
        root.addView(presetRow);

        // Row 2: Fine Directional & Size Controls (Drive-Safe 48dp buttons!)
        LinearLayout ctrlRow = new LinearLayout(ctx);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (48 * d));
        crLp.bottomMargin = (int) (12 * d);
        ctrlRow.setLayoutParams(crLp);

        String[] labels = new String[]{"▲ Subir", "▼ Descer", "◀ Esq.", "▶ Dir.", "➖ Menor", "➕ Maior"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = makeStyledBtn(ctx, labels[i], btnBg, textPri, stroke, d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = (int) (5 * d);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    vis[0] = true; cbShow.setChecked(true);
                    if (idx == 0) st[1] = Math.max(0.35f, st[1] - 0.012f);
                    else if (idx == 1) st[1] = Math.min(0.88f, st[1] + 0.012f);
                    else if (idx == 2) st[0] = Math.max(0.15f, st[0] - 0.012f);
                    else if (idx == 3) st[0] = Math.min(0.85f, st[0] + 0.012f);
                    else if (idx == 4) st[2] = Math.max(0.55f, st[2] - 0.06f);
                    else if (idx == 5) st[2] = Math.min(1.75f, st[2] + 0.06f);
                    refreshLabel.run();
                }
            });
            ctrlRow.addView(b);
        }
        root.addView(ctrlRow);

        // Row 3: Save / Cancel
        LinearLayout footRow = new LinearLayout(ctx);
        footRow.setOrientation(LinearLayout.HORIZONTAL);
        footRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (50 * d)));

        final AlertDialog dlg = new AlertDialog.Builder(ctx)
                .setView(sv)
                .create();

        Button bCancel = makeStyledBtn(ctx, "Cancelar", btnBg, textSec, stroke, d);
        bCancel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.8f));
        bCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        footRow.addView(bCancel);

        Button bSave = makeStyledBtn(ctx, "✓ Salvar Placa", accent, onAccent, accent, d);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f);
        svLp.leftMargin = (int) (8 * d);
        bSave.setLayoutParams(svLp);
        bSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                catalog.setHomePlateVisible(vis[0]);
                catalog.savePlatePlacement(car.id, st[0], st[1], st[2]);
                Toast.makeText(ctx,
                        vis[0] ? ("Posição da placa salva para " + car.name + "!")
                                : "Placa ocultada na Tela Principal!",
                        Toast.LENGTH_SHORT).show();
                dlg.dismiss();
                if (onSaved != null) onSaved.run();
            }
        });
        footRow.addView(bSave);
        root.addView(footRow);

        dlg.show();
    }

    private static Button makeStyledBtn(Context ctx, String text, int bgColor, int txtColor, int strokeColor, float d) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(txtColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding((int) (6 * d), 0, (int) (6 * d), 0);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(10f * d);
        gd.setStroke((int) (1 * d), strokeColor);
        b.setBackground(gd);
        return b;
    }
}

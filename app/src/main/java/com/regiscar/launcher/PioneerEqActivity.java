package com.regiscar.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.AudioEffect;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Full-Featured Graphic Equalizer & Pioneer "Golfinho" OEL DSP Controller Activity.
 * Implements:
 * - Tab 0: EEQ 7-Band Interactive Graphic EQ + Classic Pioneer Presets + Loudness (3 levels) + Sound Retriever + MOSFET Soft-Clip
 * - Tab 1: BMX + COMP + HPF / LPF Crossovers + Subwoofer Gain & Phase + SLA (-4..+4 dB)
 * - Tab 2: Visual Car Cabin Fader/Balance Pad + Time Alignment (0.0..10.0 ms) + Native Head-Unit DSP shortcut
 */
public class PioneerEqActivity extends Activity {

    private PioneerDspEngine dsp;
    private int activeTab = 0;
    private LinearLayout tabContent;
    private LinearLayout tabBar;
    private TextView tvStatusPill;
    private PioneerEqGraphView eqGraphView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScreenOrientationHelper.applyToActivity(this);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        dsp = PioneerDspEngine.getInstance(this);
        buildUi();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#040D1C"));
        root.setPadding(dp(14), dp(10), dp(14), dp(10));

        // 1. TOP OEL HEADER BAR
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tMain = new TextView(this);
        tMain.setText("🐬 PIONEER GOLFINHO • DSP & EEQ 7 BANDAS");
        tMain.setTextColor(Color.parseColor("#00E5FF"));
        tMain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tMain.setTypeface(null, Typeface.BOLD);
        titleCol.addView(tMain);

        tvStatusPill = new TextView(this);
        tvStatusPill.setText(dsp.getBackendStatus() + "  •  MOSFET 50W×4 Virtual");
        tvStatusPill.setTextColor(Color.parseColor("#7FB0D8"));
        tvStatusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        titleCol.addView(tvStatusPill);
        top.addView(titleCol);

        // Master DSP ON/OFF button
        Button bPower = makeBtn(dsp.enabled ? "● DSP ATIVO" : "○ DSP OFF",
                dsp.enabled ? Color.parseColor("#113E32") : Color.parseColor("#2A1520"),
                dsp.enabled ? Color.parseColor("#2EE59D") : Color.parseColor("#FF6B6B"));
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42));
        pwLp.rightMargin = dp(8);
        bPower.setLayoutParams(pwLp);
        bPower.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dsp.enabled = !dsp.enabled;
                dsp.save();
                dsp.applyToAudioHardware();
                buildUi();
            }
        });
        top.addView(bPower);

        Button bHome = makeBtn("Home", Color.parseColor("#0D223D"), Color.WHITE);
        HomeButtonHelper.styleHomeButton(this, bHome, "Home", false);
        bHome.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)));
        bHome.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        top.addView(bHome);
        root.addView(top);

        // 2. 3 BIG DRIVE-SAFE SECTION TABS
        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        tbLp.topMargin = dp(8);
        tbLp.bottomMargin = dp(10);
        tabBar.setLayoutParams(tbLp);

        String[] tabTitles = new String[]{
                "🎚 EEQ 7 Bandas & Presets",
                "🔊 BMX • COMP • Crossovers",
                "🚗 Palco • Fader & Alinhamento"
        };
        for (int i = 0; i < tabTitles.length; i++) {
            final int idx = i;
            boolean sel = (idx == activeTab);
            Button b = makeBtn(tabTitles[i],
                    sel ? Color.parseColor("#00D4FF") : Color.parseColor("#0C1E36"),
                    sel ? Color.parseColor("#040D1C") : Color.parseColor("#CFE6FA"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activeTab = idx;
                    buildUi();
                }
            });
            tabBar.addView(b);
        }
        root.addView(tabBar);

        // 3. SCROLLABLE TAB CONTENT
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        tabContent = new LinearLayout(this);
        tabContent.setOrientation(LinearLayout.VERTICAL);
        sv.addView(tabContent);
        root.addView(sv);

        if (activeTab == 0) buildTabEeq(tabContent);
        else if (activeTab == 1) buildTabCrossovers(tabContent);
        else buildTabStage(tabContent);

        setContentView(root);
        I18n.applyToViewTree(this, root);
    }

    private void buildTabEeq(LinearLayout body) {
        // Preset strip (7 classic Pioneer presets)
        LinearLayout pRow = new LinearLayout(this);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        pRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        for (int i = 0; i < PioneerDspEngine.PRESET_NAMES.length; i++) {
            final int idx = i;
            boolean sel = (dsp.presetIdx == idx);
            Button b = makeBtn(PioneerDspEngine.PRESET_NAMES[i],
                    sel ? Color.parseColor("#2EE59D") : Color.parseColor("#0C1E36"),
                    sel ? Color.parseColor("#040D1C") : Color.parseColor("#CFE6FA"));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setPadding(dp(4), 0, dp(4), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(5);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dsp.selectPreset(idx);
                    buildUi();
                }
            });
            pRow.addView(b);
        }
        body.addView(pRow);

        // Interactive 7-Band OEL Graphic EQ View
        eqGraphView = new PioneerEqGraphView(this);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(235));
        gLp.topMargin = dp(10);
        eqGraphView.setLayoutParams(gLp);
        eqGraphView.bindEngine(dsp, new PioneerEqGraphView.OnBandChangedListener() {
            @Override public void onBandChanged(int bandIdx, float newDb) {
                if (tvStatusPill != null) {
                    tvStatusPill.setText(dsp.getActivePresetName() + " • "
                            + PioneerDspEngine.BAND_LABELS[bandIdx] + ": "
                            + (newDb > 0 ? "+" : "") + String.format(Locale.US, "%.0f dB", newDb));
                }
            }
        });
        body.addView(eqGraphView);

        TextView hint = new TextView(this);
        hint.setText("Arraste o dedo em qualquer coluna para ajustar (-12 a +12 dB). A curva verde mostra o som final com Loudness + Sound Retriever + HPF.");
        hint.setTextColor(Color.parseColor("#7FB0D8"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setPadding(dp(4), dp(4), dp(4), dp(10));
        body.addView(hint);

        // Bottom row: Loudness (3 levels) + Sound Retriever + MOSFET Soft-Clip
        LinearLayout fxRow = new LinearLayout(this);
        fxRow.setOrientation(LinearLayout.HORIZONTAL);
        fxRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Loudness Card
        LinearLayout loudCard = makeCard();
        loudCard.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f));
        loudCard.addView(makeLabel("LOUDNESS FISIOLÓGICO (DINÂMICO)"));
        LinearLayout lBtns = new LinearLayout(this);
        lBtns.setOrientation(LinearLayout.HORIZONTAL);
        lBtns.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        String[] lNames = new String[]{"OFF", "LOW", "MID", "HIGH"};
        for (int i = 0; i < 4; i++) {
            final int lv = i;
            boolean sel = (dsp.loudnessLevel == lv);
            Button b = makeBtn(lNames[i],
                    sel ? Color.parseColor("#00D4FF") : Color.parseColor("#0A1A30"),
                    sel ? Color.parseColor("#040D1C") : Color.WHITE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(5);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dsp.loudnessLevel = lv;
                    dsp.save();
                    dsp.applyToAudioHardware();
                    buildUi();
                }
            });
            lBtns.addView(b);
        }
        loudCard.addView(lBtns);
        fxRow.addView(loudCard);

        // Sound Retriever Card
        LinearLayout retCard = makeCard();
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f);
        rcLp.leftMargin = dp(8);
        retCard.setLayoutParams(rcLp);
        retCard.addView(makeLabel("SOUND RETRIEVER (HARMÔNICOS)"));
        LinearLayout rBtns = new LinearLayout(this);
        rBtns.setOrientation(LinearLayout.HORIZONTAL);
        rBtns.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        String[] rNames = new String[]{"OFF", "NÍVEL 1", "NÍVEL 2"};
        for (int i = 0; i < 3; i++) {
            final int lv = i;
            boolean sel = (dsp.soundRetrieverLevel == lv);
            Button b = makeBtn(rNames[i],
                    sel ? Color.parseColor("#2EE59D") : Color.parseColor("#0A1A30"),
                    sel ? Color.parseColor("#040D1C") : Color.WHITE);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(5);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dsp.soundRetrieverLevel = lv;
                    dsp.save();
                    dsp.applyToAudioHardware();
                    buildUi();
                }
            });
            rBtns.addView(b);
        }
        retCard.addView(rBtns);
        fxRow.addView(retCard);

        // MOSFET Soft-Clip Card
        LinearLayout mosCard = makeCard();
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f);
        mcLp.leftMargin = dp(8);
        mosCard.setLayoutParams(mcLp);
        mosCard.addView(makeLabel("MOSFET SOFT-CLIP"));
        Button bMos = makeBtn(dsp.mosfetSoftClip ? "● PAL007 ATIVO" : "○ DESLIGADO",
                dsp.mosfetSoftClip ? Color.parseColor("#FFB74D") : Color.parseColor("#0A1A30"),
                dsp.mosfetSoftClip ? Color.parseColor("#040D1C") : Color.WHITE);
        bMos.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        bMos.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dsp.mosfetSoftClip = !dsp.mosfetSoftClip;
                dsp.save();
                dsp.applyToAudioHardware();
                buildUi();
            }
        });
        mosCard.addView(bMos);
        fxRow.addView(mosCard);

        body.addView(fxRow);
    }

    private void buildTabCrossovers(LinearLayout body) {
        // Row 1: BMX + COMP
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout cBmx = makeCard();
        cBmx.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cBmx.addView(makeLabel("BMX — BITMETRIC EQUALIZER (PALCO ESTÉREO)"));
        LinearLayout bmxRow = new LinearLayout(this);
        bmxRow.setOrientation(LinearLayout.HORIZONTAL);
        bmxRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        String[] bmxL = new String[]{"OFF", "BMX 1 (Suave)", "BMX 2 (Amplo)"};
        for (int i = 0; i < 3; i++) {
            final int lv = i;
            boolean sel = (dsp.bmxLevel == lv);
            Button b = makeBtn(bmxL[i], sel ? Color.parseColor("#00D4FF") : Color.parseColor("#0A1A30"),
                    sel ? Color.parseColor("#040D1C") : Color.WHITE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dsp.bmxLevel = lv; dsp.save(); dsp.applyToAudioHardware(); buildUi(); }
            });
            bmxRow.addView(b);
        }
        cBmx.addView(bmxRow);
        r1.addView(cBmx);

        LinearLayout cComp = makeCard();
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cpLp.leftMargin = dp(10);
        cComp.setLayoutParams(cpLp);
        cComp.addView(makeLabel("COMP — COMPRESSOR DE RUÍDO DE ESTRADA"));
        LinearLayout cmpRow = new LinearLayout(this);
        cmpRow.setOrientation(LinearLayout.HORIZONTAL);
        cmpRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        String[] cmpL = new String[]{"OFF", "COMP 1 (1.8:1)", "COMP 2 (2.6:1)"};
        for (int i = 0; i < 3; i++) {
            final int lv = i;
            boolean sel = (dsp.compLevel == lv);
            Button b = makeBtn(cmpL[i], sel ? Color.parseColor("#2EE59D") : Color.parseColor("#0A1A30"),
                    sel ? Color.parseColor("#040D1C") : Color.WHITE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dsp.compLevel = lv; dsp.save(); dsp.applyToAudioHardware(); buildUi(); }
            });
            cmpRow.addView(b);
        }
        cComp.addView(cmpRow);
        r1.addView(cComp);
        body.addView(r1);

        // HPF (High-Pass Filter — Front/Rear)
        LinearLayout cHpf = makeCard();
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = dp(10);
        cHpf.setLayoutParams(hLp);
        cHpf.addView(makeLabel("HPF — CORTE PASSA-ALTA PORTAS (-12 dB/oit)"));
        LinearLayout hRow = new LinearLayout(this);
        hRow.setOrientation(LinearLayout.HORIZONTAL);
        hRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        for (int i = 0; i < PioneerDspEngine.HPF_FREQS.length; i++) {
            final int hz = PioneerDspEngine.HPF_FREQS[i];
            boolean sel = (dsp.hpfHz == hz);
            Button b = makeBtn(hz == 0 ? "OFF" : (hz + " Hz"),
                    sel ? Color.parseColor("#00D4FF") : Color.parseColor("#0A1A30"),
                    sel ? Color.parseColor("#040D1C") : Color.WHITE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dsp.hpfHz = hz; dsp.save(); dsp.applyToAudioHardware(); buildUi(); }
            });
            hRow.addView(b);
        }
        cHpf.addView(hRow);
        body.addView(cHpf);

        // LPF & Subwoofer Control
        LinearLayout cSub = makeCard();
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(10);
        cSub.setLayoutParams(sLp);
        cSub.addView(makeLabel("LPF SUBWOOFER (-18 dB/oit)  •  GANHO SUB (" + (dsp.subGainDb > 0 ? "+" : "") + dsp.subGainDb + " dB)  •  FASE " + (dsp.subPhaseReverse ? "180°" : "0°")));

        LinearLayout lpfRow = new LinearLayout(this);
        lpfRow.setOrientation(LinearLayout.HORIZONTAL);
        lpfRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        for (int i = 0; i < PioneerDspEngine.LPF_FREQS.length; i++) {
            final int hz = PioneerDspEngine.LPF_FREQS[i];
            boolean sel = (dsp.lpfHz == hz);
            Button b = makeBtn(hz + " Hz",
                    sel ? Color.parseColor("#2EE59D") : Color.parseColor("#0A1A30"),
                    sel ? Color.parseColor("#040D1C") : Color.WHITE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dsp.lpfHz = hz; dsp.save(); dsp.applyToAudioHardware(); buildUi(); }
            });
            lpfRow.addView(b);
        }
        Button bPhase = makeBtn(dsp.subPhaseReverse ? "Fase 180° (Rev)" : "Fase 0° (Norm)",
                Color.parseColor("#182C4A"), Color.parseColor("#FFB74D"));
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f);
        phLp.leftMargin = dp(8);
        bPhase.setLayoutParams(phLp);
        bPhase.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dsp.subPhaseReverse = !dsp.subPhaseReverse; dsp.save(); dsp.applyToAudioHardware(); buildUi(); }
        });
        lpfRow.addView(bPhase);
        cSub.addView(lpfRow);

        // Sub Gain & SLA Sliders
        SeekBar sbSub = new SeekBar(this);
        sbSub.setMax(30); // -24 .. +6 dB
        sbSub.setProgress(dsp.subGainDb + 24);
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssLp.topMargin = dp(10);
        sbSub.setLayoutParams(ssLp);
        sbSub.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                if (fromUser) { dsp.subGainDb = p - 24; dsp.save(); dsp.applyToAudioHardware(); }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { buildUi(); }
        });
        cSub.addView(sbSub);
        body.addView(cSub);

        // SLA Card (-4 dB .. +4 dB)
        LinearLayout cSla = makeCard();
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slLp.topMargin = dp(10);
        cSla.setLayoutParams(slLp);
        cSla.addView(makeLabel("SLA — SOURCE LEVEL ADJUSTER (NIVELAMENTO DE FONTE: " + (dsp.slaDb > 0 ? "+" : "") + dsp.slaDb + " dB)"));
        SeekBar sbSla = new SeekBar(this);
        sbSla.setMax(8); // -4 .. +4
        sbSla.setProgress(dsp.slaDb + 4);
        sbSla.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                if (fromUser) { dsp.slaDb = p - 4; dsp.save(); dsp.applyToAudioHardware(); }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { buildUi(); }
        });
        cSla.addView(sbSla);
        body.addView(cSla);
    }

    private void buildTabStage(LinearLayout body) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Left: Visual Fader / Balance Pad
        LinearLayout padCard = makeCard();
        padCard.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f));
        final TextView tvFbLbl = makeLabel("FADER: " + dsp.fader + "  •  BALANCE: " + dsp.balance);
        padCard.addView(tvFbLbl);

        PioneerFaderPadView pad = new PioneerFaderPadView(this);
        pad.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(230)));
        pad.setValues(dsp.balance, dsp.fader, new PioneerFaderPadView.OnFaderBalanceListener() {
            @Override public void onFaderBalanceChanged(int bal, int fad) {
                dsp.balance = bal;
                dsp.fader = fad;
                dsp.save();
                dsp.applyToAudioHardware();
                tvFbLbl.setText("FADER: " + fad + "  •  BALANCE: " + bal);
            }
        });
        padCard.addView(pad);

        Button bCenter = makeBtn("Centralizar Palco (0 / 0)", Color.parseColor("#0A1A30"), Color.parseColor("#00E5FF"));
        LinearLayout.LayoutParams bcLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        bcLp.topMargin = dp(8);
        bCenter.setLayoutParams(bcLp);
        bCenter.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dsp.balance = 0; dsp.fader = 0; dsp.save(); dsp.applyToAudioHardware(); buildUi();
            }
        });
        padCard.addView(bCenter);
        row.addView(padCard);

        // Right: Time Alignment + Native Head-Unit DSP shortcut (for hardware FM Radio)
        LinearLayout rightCard = makeCard();
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rcLp.leftMargin = dp(10);
        rightCard.setLayoutParams(rcLp);

        int distCm = Math.round(dsp.timeAlignMs * 34.3f);
        final TextView tvTa = makeLabel(String.format(Locale.US, "ALINHAMENTO DE TEMPO (TA): %.1f ms (~%d cm)", dsp.timeAlignMs, distCm));
        rightCard.addView(tvTa);

        SeekBar sbTa = new SeekBar(this);
        sbTa.setMax(100); // 0.0 .. 10.0 ms
        sbTa.setProgress(Math.round(dsp.timeAlignMs * 10f));
        sbTa.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                if (fromUser) {
                    dsp.timeAlignMs = p / 10f;
                    dsp.save();
                    tvTa.setText(String.format(Locale.US, "ALINHAMENTO DE TEMPO (TA): %.1f ms (~%d cm)",
                            dsp.timeAlignMs, Math.round(dsp.timeAlignMs * 34.3f)));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        rightCard.addView(sbTa);

        TextView note = new TextView(this);
        note.setText("\n• O DSP Pioneer Golfinho atua em tempo real sobre Spotify, YouTube, YouTube Music, MP3 (RegisCar Player) e Bluetooth.\n\n• Para ajustes no chip DSP físico da placa durante o Rádio FM, use o atalho abaixo:");
        note.setTextColor(Color.parseColor("#8EB5D8"));
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        rightCard.addView(note);

        Button bNativeDsp = makeBtn("⚙ Abrir DSP de Fábrica da Central", Color.parseColor("#183254"), Color.parseColor("#FFB74D"));
        LinearLayout.LayoutParams ndLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        ndLp.topMargin = dp(14);
        bNativeDsp.setLayoutParams(ndLp);
        bNativeDsp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AppRegistry reg = new AppRegistry(PioneerEqActivity.this);
                if (!reg.launchPackage("com.nwd.android.eq", "com.syu.eq", "com.ts.MainUI")) {
                    try {
                        Intent i = new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);
                        i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, getPackageName());
                        startActivity(i);
                    } catch (Exception e) {
                        Toast.makeText(PioneerEqActivity.this, "DSP de fábrica não encontrado nesta central.", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        rightCard.addView(bNativeDsp);
        row.addView(rightCard);

        body.addView(row);
    }

    private LinearLayout makeCard() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(12), dp(10), dp(12), dp(10));
        l.setBackground(makeRounded(Color.parseColor("#08172E"), Color.parseColor("#1D3E66"), 14, 1));
        return l;
    }

    private TextView makeLabel(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(Color.parseColor("#00E5FF"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, 0, 0, dp(6));
        return tv;
    }

    private Button makeBtn(String txt, int bg, int fg) {
        Button b = new Button(this);
        b.setText(txt);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(null, Typeface.BOLD);
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setBackground(makeRounded(bg, Color.parseColor("#214773"), 11, 1));
        return b;
    }

    private GradientDrawable makeRounded(int fill, int stroke, int radDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radDp));
        gd.setStroke(dp(strokeDp), stroke);
        return gd;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

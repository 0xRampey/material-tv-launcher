package com.rampey.materialtv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dedicated full-screen Material 3 Expressive AI Assistant page matching HomeActivity:
 * uses the live app Palette, Google Sans Flex typography, CookieDrawable backdrop, 48 dp overscan margins,
 * expressive spring focus pills, inline OpenRouter connection testing, and a live Free/Paid model browser.
 */
public final class TvControlActivity extends Activity {
    private static final int MICROPHONE = 31, ASSISTANT = 32;
    private static final int SIDE = 48;
    private static final int TAB_RECOMMENDED = 0, TAB_FREE = 1, TAB_PAID = 2;

    private static final String[] PRESET_SLUGS = {
            "",
            "openrouter/free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            "google/gemini-2.5-flash-lite",
            "google/gemini-2.0-flash-001"
    };
    private static final String[] PRESET_NAMES = {
            "Auto (free router + fallbacks)",
            "OpenRouter Free Router",
            "Llama 3.3 70B Instruct",
            "Nemotron 3 Nano Omni 30B",
            "Gemini 2.5 Flash Lite",
            "Gemini 2.0 Flash"
    };
    private static final boolean[] PRESET_FREE = {true, true, true, true, false, false};

    private Palette palette;
    private final Map<Integer, Typeface> fonts = new HashMap<>();

    private TextView subtitleView;
    private TextView activeModelView;
    private TextView activeBadgeView;
    private TextView keyStatusView;
    private TextView assistantStatusView;
    private TextView testBannerView;
    private TextView askButton;
    private TextView keyButton;
    private TextView enableButton;
    private TextView restoreButton;
    private TextView listHeaderView;
    private LinearLayout modelList;
    private ScrollView modelScroll;
    private final List<TextView> filterTabs = new ArrayList<>();

    private int selectedTab = TAB_RECOMMENDED;
    private List<VoiceAgent.ModelInfo> cachedCatalog;
    private boolean loadingCatalog;
    private boolean testingConnection;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Palette live = HomeActivity.voicePalette();
        palette = live != null ? live : Palette.of(Palette.DEFAULT_SEED);
        setContentView(buildRoot());
        refreshSummary();
        renderModels();
        if (askButton != null) askButton.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshSummary();
    }

    private View buildRoot() {
        FrameLayout root = new FrameLayout(this);
        GradientDrawable backdrop = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{palette.surfaceBright, palette.surface});
        root.setBackground(backdrop);

        // Subtle Material 3 Expressive backdrop shape matching HomeActivity.
        CookieDrawable cookie = new CookieDrawable(palette.primaryContainer, 9, 0.08f);
        ImageView shape = new ImageView(this);
        shape.setImageDrawable(cookie);
        shape.setAlpha(0.45f);
        shape.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        FrameLayout.LayoutParams shapeLp = new FrameLayout.LayoutParams(dp(520), dp(520), Gravity.END | Gravity.TOP);
        shapeLp.setMargins(0, -dp(140), -dp(120), 0);
        root.addView(shape, shapeLp);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(SIDE), dp(28), dp(SIDE), dp(28));
        column.setClipChildren(false);
        column.setClipToPadding(false);
        root.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        column.addView(buildHeader(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = dp(18);
        column.addView(body, bodyLp);

        View leftCard = buildControlsCard();
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.43f);
        leftLp.setMarginEnd(dp(18));
        body.addView(leftCard, leftLp);

        View rightCard = buildModelsCard();
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.57f);
        body.addView(rightCard, rightLp);

        return root;
    }

    private View buildHeader() {
        FrameLayout header = new FrameLayout(this);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("AI Assistant", 34, palette.onSurface, 760, 48);
        title.setIncludeFontPadding(false);
        titles.addView(title);

        subtitleView = text("", 14, palette.onSurfaceVariant, 500, 24);
        subtitleView.setPadding(dp(2), dp(4), 0, 0);
        titles.addView(subtitleView);
        header.addView(titles, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));

        // Top-bar pill strip matching ButtonGroup geometry (30 dp strip, 24 dp pill tabs, 5 dp padding).
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        GradientDrawable stripBg = new GradientDrawable();
        stripBg.setCornerRadius(dp(30));
        stripBg.setColor(withAlpha(palette.container, 0xE6));
        strip.setBackground(stripBg);
        strip.setPadding(dp(5), dp(5), dp(5), dp(5));

        String[] tabLabels = {"Recommended", "Free", "Paid", "Custom"};
        filterTabs.clear();
        for (int i = 0; i < tabLabels.length; i++) {
            final int index = i;
            TextView tab = text(tabLabels[i], 14, palette.onSurfaceVariant, 600, 24);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(18), dp(10), dp(18), dp(10));
            tab.setFocusable(true);
            tab.setClickable(true);
            GradientDrawable tabBg = new GradientDrawable();
            tabBg.setCornerRadius(dp(24));
            tab.setBackground(tabBg);
            tab.setOnClickListener(v -> {
                if (index == 3) {
                    customModelEntry();
                } else {
                    selectedTab = index;
                    styleFilterTabs();
                    renderModels();
                }
            });
            tab.setOnFocusChangeListener((v, focused) -> {
                v.animate().scaleX(focused ? 1.05f : 1f).scaleY(focused ? 1.05f : 1f)
                        .setInterpolator(Motion.FAST_SPATIAL).setDuration(Motion.FAST_SPATIAL_MS).start();
                styleFilterTabs();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(dp(4));
            filterTabs.add(tab);
            strip.addView(tab, lp);
        }
        styleFilterTabs();
        header.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL));
        return header;
    }

    private void styleFilterTabs() {
        for (int i = 0; i < filterTabs.size(); i++) {
            TextView tab = filterTabs.get(i);
            boolean focused = tab.hasFocus();
            boolean on = i == selectedTab;
            int fill = focused ? palette.inverseSurface : on ? palette.primary : Color.TRANSPARENT;
            int ink = focused ? palette.inverseOnSurface : on ? palette.onPrimary : palette.onSurfaceVariant;
            tab.setTextColor(ink);
            ((GradientDrawable) tab.getBackground()).setColor(fill);
        }
    }

    private View buildControlsCard() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(Focus.CARD));
        cardBg.setColor(withAlpha(palette.container, 0xCC));
        scroll.setBackground(cardBg);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(20), dp(22), dp(20));
        box.setClipChildren(false);
        box.setClipToPadding(false);
        scroll.addView(box, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Active model summary row
        TextView modelHeading = text("ACTIVE MODEL", 11, palette.onSurfaceVariant, 760, 24);
        modelHeading.setLetterSpacing(0.16f);
        box.addView(modelHeading);

        LinearLayout modelRow = new LinearLayout(this);
        modelRow.setOrientation(LinearLayout.HORIZONTAL);
        modelRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = dp(4);
        activeModelView = text("", 16, palette.onSurface, 700, 24);
        activeModelView.setSingleLine(true);
        activeModelView.setEllipsize(TextUtils.TruncateAt.END);
        modelRow.addView(activeModelView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        activeBadgeView = makeBadge("FREE", true);
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.setMarginStart(dp(8));
        modelRow.addView(activeBadgeView, abLp);
        box.addView(modelRow, mrLp);

        // Status chips row (API key + Assistant role)
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = dp(10);
        keyStatusView = makeStatusPill("");
        assistantStatusView = makeStatusPill("");
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp2.setMarginStart(dp(8));
        statusRow.addView(keyStatusView);
        statusRow.addView(assistantStatusView, sp2);
        box.addView(statusRow, srLp);

        // Inline test result banner
        testBannerView = text("", 13, palette.onSurface, 500, 24);
        testBannerView.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setCornerRadius(dp(Focus.MEDIA));
        bannerBg.setColor(palette.containerHigh);
        testBannerView.setBackground(bannerBg);
        testBannerView.setVisibility(View.GONE);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.topMargin = dp(12);
        box.addView(testBannerView, tbLp);

        // Action pills
        askButton = makeActionPill("Ask now", true, () -> {
            if (!AssistantSetup.hasKey(this)) {
                showTestBanner("Add your OpenRouter key first.", false);
                keyEntry();
            } else if (AssistService.showAssistant()) {
                finish();
            } else {
                showTestBanner("Enable Gemini voice below (or press the remote mic).", false);
            }
        });
        LinearLayout.LayoutParams firstBtnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        firstBtnLp.topMargin = dp(16);
        box.addView(askButton, firstBtnLp);

        TextView testButton = makeActionPill("Test key & model", false, this::runConnectionTest);
        box.addView(testButton, actionLp());

        keyButton = makeActionPill("OpenRouter API key", false, this::keyEntry);
        box.addView(keyButton, actionLp());

        enableButton = makeActionPill("Enable Gemini voice", false, this::confirmEnableVoice);
        box.addView(enableButton, actionLp());

        restoreButton = makeActionPill("Restore previous assistant", false, this::restoreVoice);
        box.addView(restoreButton, actionLp());

        return scroll;
    }

    private View buildModelsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(20), dp(22), dp(16));
        card.setClipChildren(false);
        card.setClipToPadding(false);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(Focus.CARD));
        cardBg.setColor(withAlpha(palette.container, 0xCC));
        card.setBackground(cardBg);

        listHeaderView = text("Recommended models", 18, palette.onSurface, 700, 24);
        listHeaderView.setPadding(dp(4), 0, 0, dp(10));
        card.addView(listHeaderView);

        modelScroll = new ScrollView(this);
        modelScroll.setVerticalScrollBarEnabled(false);
        modelScroll.setClipChildren(false);
        modelScroll.setClipToPadding(false);
        modelList = new LinearLayout(this);
        modelList.setOrientation(LinearLayout.VERTICAL);
        modelList.setClipChildren(false);
        modelList.setClipToPadding(false);
        modelList.setPadding(dp(4), dp(4), dp(4), dp(12));
        modelScroll.addView(modelList, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(modelScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return card;
    }

    private void refreshSummary() {
        boolean hasKey = AssistantSetup.hasKey(this);
        boolean selected = AssistantSetup.selected(this);
        String model = AssistantSetup.savedModel(this);
        boolean isFree = isLikelyFree(model);

        subtitleView.setText(hasKey
                ? (selected ? "Ready · Press Ask now or your remote mic" : "Key saved · Enable Gemini voice to use the remote mic")
                : "Add your OpenRouter key to enable voice");

        activeModelView.setText(model.isEmpty() ? "Auto (" + VoiceAgent.MODEL + ")" : model);
        styleBadge(activeBadgeView, isFree ? "FREE" : "PAID", isFree);

        keyStatusView.setText(hasKey ? "✓ Key saved" : "Key missing");
        assistantStatusView.setText(selected ? "✓ Assistant active" : "Assistant off");
        keyButton.setText(hasKey ? "Change OpenRouter key" : "Add OpenRouter key");
        enableButton.setText(selected ? "Gemini voice enabled" : "Enable Gemini voice");
        restoreButton.setVisibility(selected ? View.VISIBLE : View.GONE);
    }

    private void renderModels() {
        modelList.removeAllViews();
        modelScroll.scrollTo(0, 0);
        String current = AssistantSetup.savedModel(this);

        if (selectedTab == TAB_RECOMMENDED) {
            listHeaderView.setText("Recommended models");
            for (int i = 0; i < PRESET_SLUGS.length; i++) {
                String slug = PRESET_SLUGS[i];
                String display = PRESET_NAMES[i];
                String sub = slug.isEmpty() ? "Tries openrouter/free + fallbacks automatically" : slug;
                boolean active = slug.equals(current);
                modelList.addView(makeModelRow(display, sub, slug, PRESET_FREE[i], active));
            }
            return;
        }

        final boolean freeOnly = selectedTab == TAB_FREE;
        listHeaderView.setText(freeOnly ? "Live Free OpenRouter models" : "Live Paid OpenRouter models");

        if (cachedCatalog == null) {
            TextView loading = text("Loading models from OpenRouter…", 15, palette.onSurfaceVariant, 500, 24);
            loading.setPadding(dp(8), dp(18), dp(8), dp(18));
            modelList.addView(loading);
            fetchCatalog();
            return;
        }

        List<VoiceAgent.ModelInfo> filtered = new ArrayList<>();
        for (VoiceAgent.ModelInfo m : cachedCatalog) {
            if (m.free == freeOnly) filtered.add(m);
        }
        listHeaderView.setText((freeOnly ? "Live Free models (" : "Live Paid models (") + filtered.size() + ")");
        if (filtered.isEmpty()) {
            TextView empty = text("No models matched this filter.", 15, palette.onSurfaceVariant, 500, 24);
            empty.setPadding(dp(8), dp(18), dp(8), dp(18));
            modelList.addView(empty);
            return;
        }
        for (VoiceAgent.ModelInfo m : filtered) {
            boolean active = m.id.equals(current);
            modelList.addView(makeModelRow(m.name, m.id, m.id, m.free, active));
        }
    }

    private void fetchCatalog() {
        if (loadingCatalog) return;
        loadingCatalog = true;
        File dir = getExternalFilesDir(null);
        File keyFile = dir == null ? null : new File(dir, "openrouter_key");
        new Thread(() -> {
            try {
                List<VoiceAgent.ModelInfo> models = VoiceAgent.fetchModels(keyFile);
                runOnUiThread(() -> {
                    loadingCatalog = false;
                    if (isFinishing() || isDestroyed()) return;
                    cachedCatalog = models;
                    if (selectedTab != TAB_RECOMMENDED) renderModels();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    loadingCatalog = false;
                    if (isFinishing() || isDestroyed()) return;
                    if (selectedTab != TAB_RECOMMENDED) {
                        modelList.removeAllViews();
                        String msg = error.getMessage() == null ? "Check your TV's internet connection." : error.getMessage();
                        TextView err = text("Couldn't load models: " + msg, 14, palette.onSurfaceVariant, 500, 24);
                        err.setPadding(dp(8), dp(14), dp(8), dp(10));
                        modelList.addView(err);
                        modelList.addView(makeActionPill("Retry", false, () -> {
                            cachedCatalog = null;
                            renderModels();
                        }), actionLp());
                    }
                });
            }
        }, "openrouter-models").start();
    }

    private View makeModelRow(String title, String subtitle, String slug, boolean free, boolean active) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setFocusable(true);
        row.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Focus.MEDIA));
        row.setBackground(bg);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = text((active ? "✓ " : "") + title, 15, palette.onSurface, 650, 24);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        TextView subView = text(subtitle, 12, palette.onSurfaceVariant, 450, 24);
        subView.setSingleLine(true);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        subView.setPadding(0, dp(2), 0, 0);
        texts.addView(titleView);
        texts.addView(subView);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = makeBadge(free ? "FREE" : "PAID", free);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.setMarginStart(dp(10));
        row.addView(badge, bLp);

        Runnable applyStyle = () -> {
            boolean focused = row.hasFocus();
            int fill = focused ? palette.inverseSurface : active ? palette.primaryContainer : palette.containerHigh;
            int ink = focused ? palette.inverseOnSurface : palette.onSurface;
            int subInk = focused ? withAlpha(palette.inverseOnSurface, 0xCC) : palette.onSurfaceVariant;
            bg.setColor(fill);
            titleView.setTextColor(ink);
            subView.setTextColor(subInk);
        };
        applyStyle.run();

        row.setOnFocusChangeListener((v, focused) -> {
            v.animate().scaleX(focused ? 1.03f : 1f).scaleY(focused ? 1.03f : 1f)
                    .setInterpolator(Motion.FAST_SPATIAL).setDuration(Motion.FAST_SPATIAL_MS).start();
            applyStyle.run();
        });
        row.setOnClickListener(v -> {
            try {
                AssistantSetup.saveModel(this, slug);
                refreshSummary();
                renderModels();
                showTestBanner("Selected: " + (slug.isEmpty() ? "Auto (" + VoiceAgent.MODEL + ")" : slug), true);
            } catch (Exception error) {
                showTestBanner("Couldn't save model selection.", false);
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    private void runConnectionTest() {
        if (testingConnection) return;
        if (!AssistantSetup.hasKey(this)) {
            showTestBanner("Add your OpenRouter key first.", false);
            return;
        }
        File dir = getExternalFilesDir(null);
        if (dir == null) {
            showTestBanner("TV storage unavailable.", false);
            return;
        }
        testingConnection = true;
        String chosen = AssistantSetup.savedModel(this);
        String label = chosen.isEmpty() ? VoiceAgent.MODEL : chosen;
        showTestBanner("Testing " + label + "…", true);
        VoiceAgent agent = new VoiceAgent(new File(dir, "openrouter_key"));
        new Thread(() -> {
            VoiceAgent.Result result = agent.testConnection();
            runOnUiThread(() -> {
                testingConnection = false;
                if (isFinishing() || isDestroyed()) return;
                if (result.error == null) {
                    String used = result.modelUsed == null || result.modelUsed.isEmpty() ? label : result.modelUsed;
                    showTestBanner("✓ Connected (" + result.millis + " ms)\n" + used, true);
                } else {
                    String reason;
                    switch (result.httpCode) {
                        case 401: reason = "✕ 401 · Invalid OpenRouter key"; break;
                        case 402: reason = "✕ 402 · Credits too low for this model"; break;
                        case 403: reason = "✕ 403 · Key or model access denied"; break;
                        case 404: reason = "✕ 404 · Model unavailable (check OpenRouter privacy settings)"; break;
                        case 429: reason = "✕ 429 · Rate-limited right now — pick another model"; break;
                        case 400: reason = "✕ 400 · Model rejected request — pick another model"; break;
                        default: reason = "✕ " + result.error; break;
                    }
                    if (result.detail != null && !result.detail.isEmpty()) {
                        reason += "\n" + result.detail;
                    }
                    showTestBanner(reason, false);
                }
            });
        }, "voice-test").start();
    }

    private void showTestBanner(String text, boolean positive) {
        testBannerView.setText(text);
        GradientDrawable bg = (GradientDrawable) testBannerView.getBackground();
        bg.setColor(positive ? withAlpha(palette.primaryContainer, 0xCC) : 0xCC5C1E1E);
        testBannerView.setTextColor(positive ? palette.onSurface : 0xFFFFDAD6);
        testBannerView.setVisibility(View.VISIBLE);
    }

    private void customModelEntry() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("e.g. openrouter/free or google/gemini-2.5-flash-lite");
        input.setText(AssistantSetup.savedModel(this));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Custom OpenRouter model")
                .setMessage("Enter an OpenRouter provider/model slug, or leave blank for Auto.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String slug = input.getText().toString().trim();
            if (!AssistantSetup.validModel(slug)) { input.setError("Enter provider/model slug or leave blank"); return; }
            try {
                AssistantSetup.saveModel(this, slug);
                dialog.dismiss();
                refreshSummary();
                renderModels();
                showTestBanner("Saved model: " + (slug.isEmpty() ? "Auto" : slug), true);
            } catch (Exception error) { input.setError("Couldn't save model."); }
        }));
        dialog.show();
    }

    private void keyEntry() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("OpenRouter API key");
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        input.setSaveEnabled(false);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("OpenRouter API key")
                .setMessage("Stored only on this TV. Spoken requests and TV context go through OpenRouter only when you ask.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String key = input.getText().toString();
            if (!AssistantSetup.validKey(key)) { input.setError("Enter one API key without spaces"); return; }
            try {
                AssistantSetup.saveKey(this, key);
                input.getText().clear();
                dialog.dismiss();
                refreshSummary();
                showTestBanner("OpenRouter key saved. Tap Test key & model to verify.", true);
            } catch (Exception error) { input.setError("Couldn't save key."); }
        }));
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }

    private void confirmEnableVoice() {
        if (!AssistantSetup.hasKey(this)) {
            showTestBanner("Add your OpenRouter key before enabling voice.", false);
            keyEntry();
            return;
        }
        if (AssistantSetup.selected(this)) {
            showTestBanner("Gemini voice is already enabled.", true);
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, MICROPHONE);
            return;
        }
        try {
            AssistantSetup.remember(this);
            Intent request = AssistantSetup.request(this);
            if (request == null) {
                showTestBanner("No assistant chooser on this TV. Run: assistant.sh <tv-ip> enable", false);
            } else {
                startActivityForResult(request, ASSISTANT);
            }
        } catch (Exception error) {
            showTestBanner("Couldn't open assistant chooser. Run: assistant.sh <tv-ip> enable", false);
        }
    }

    private void restoreVoice() {
        if (!AssistantSetup.selected(this)) {
            showTestBanner("Gemini is not currently selected.", true);
            return;
        }
        try {
            startActivity(AssistantSetup.chooser(this));
        } catch (Exception unavailable) {
            showTestBanner("Assistant settings unavailable. Run: assistant.sh <tv-ip> restore", false);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == MICROPHONE) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) confirmEnableVoice();
            else showTestBanner("Microphone permission is needed to enable voice.", false);
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ASSISTANT) {
            refreshSummary();
            showTestBanner(AssistantSetup.selected(this)
                    ? "✓ Gemini voice enabled. Press Ask now or your remote mic."
                    : "Assistant selection unchanged.", AssistantSetup.selected(this));
        }
    }

    // ---- Material 3 Expressive view helpers ----

    private TextView makeActionPill(String label, boolean primary, Runnable onClick) {
        TextView btn = text(label, 15, primary ? palette.onPrimary : palette.onSurface, 650, 24);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(18), dp(13), dp(18), dp(13));
        btn.setFocusable(true);
        btn.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        btn.setBackground(bg);

        Runnable style = () -> {
            boolean focused = btn.hasFocus();
            int fill = focused ? palette.inverseSurface : primary ? palette.primary : palette.containerHigh;
            int ink = focused ? palette.inverseOnSurface : primary ? palette.onPrimary : palette.onSurface;
            bg.setColor(fill);
            btn.setTextColor(ink);
        };
        style.run();

        btn.setOnFocusChangeListener((v, focused) -> {
            v.animate().scaleX(focused ? 1.04f : 1f).scaleY(focused ? 1.04f : 1f)
                    .setInterpolator(Motion.FAST_SPATIAL).setDuration(Motion.FAST_SPATIAL_MS).start();
            style.run();
        });
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    private LinearLayout.LayoutParams actionLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        return lp;
    }

    private TextView makeStatusPill(String label) {
        TextView pill = text(label, 12, palette.onSurfaceVariant, 560, 24);
        pill.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        bg.setColor(palette.containerHigh);
        pill.setBackground(bg);
        return pill;
    }

    private TextView makeBadge(String label, boolean free) {
        TextView badge = text(label, 11, 0xFF000000, 760, 24);
        badge.setLetterSpacing(0.08f);
        badge.setPadding(dp(9), dp(4), dp(9), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        badge.setBackground(bg);
        styleBadge(badge, label, free);
        return badge;
    }

    private static void styleBadge(TextView badge, String label, boolean free) {
        badge.setText(label);
        GradientDrawable bg = (GradientDrawable) badge.getBackground();
        if (free) {
            bg.setColor(0xFF1E462A);
            badge.setTextColor(0xFF9BE7B0);
        } else {
            bg.setColor(0xFF4A3516);
            badge.setTextColor(0xFFFFD89B);
        }
    }

    private boolean isLikelyFree(String slug) {
        if (slug == null || slug.isEmpty() || "openrouter/free".equals(slug) || slug.endsWith(":free")) return true;
        if (cachedCatalog != null) {
            for (VoiceAgent.ModelInfo m : cachedCatalog) {
                if (slug.equals(m.id)) return m.free;
            }
        }
        return false;
    }

    private TextView text(CharSequence value, float sp, int color, int weight, int opsz) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(font(weight, opsz));
        return t;
    }

    private Typeface font(int weight, int opsz) {
        int key = weight * 100 + opsz;
        Typeface t = fonts.get(key);
        if (t == null) {
            try {
                t = new Typeface.Builder(getAssets(), "fonts/GoogleSansFlex.ttf")
                        .setFontVariationSettings("'wght' " + weight + ", 'opsz' " + opsz + ", 'ROND' 0").build();
            } catch (RuntimeException e) {
                t = Typeface.create("sans-serif", weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
            }
            fonts.put(key, t);
        }
        return t;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private int dp(float value) {
        return Focus.dp(this, value);
    }
}

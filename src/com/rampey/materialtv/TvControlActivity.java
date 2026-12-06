package com.rampey.materialtv;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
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
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Full-screen Material 3 Expressive AI Assistant page matching HomeActivity:
 * uses the live Palette, Google Sans Flex typography, ButtonGroup tabs, CookieDrawable backdrop,
 * 48 dp overscan margins, animated spring focus & color transitions, M3 modals, and a paginated Free/Paid model browser.
 */
public final class TvControlActivity extends Activity {
    private static final int MICROPHONE = 31, ASSISTANT = 32;
    private static final int SIDE = 48;
    private static final int TAB_RECOMMENDED = 0, TAB_FREE = 1, TAB_PAID = 2;
    private static final int PAGE_SIZE = 40;

    private static final String[] PRESET_SLUGS = {
            "",
            "openrouter/free",
            "nvidia/nemotron-3.5-lightning:free",
            "google/gemma-4-26b-a4b-it:free",
            "google/gemma-4-31b-it:free",
            "liquid/lfm-3-1.7b:free"
    };
    private static final String[] PRESET_NAMES = {
            "Auto (fast free + fallbacks)",
            "OpenRouter Free Router",
            "Nemotron 3.5 Lightning (free)",
            "Gemma 4 26B A4B (free)",
            "Gemma 4 31B (free)",
            "Liquid LFM3 1.7B (fast, free)"
    };
    private static final boolean[] PRESET_FREE = {true, true, true, true, true, true};

    private Palette palette;
    private final Map<View, Integer> viewFills = new IdentityHashMap<>();
    private final Map<View, ValueAnimator> viewAnimators = new IdentityHashMap<>();
    private final List<RowHolder> modelRows = new ArrayList<>();

    private FrameLayout root;
    private LinearLayout mainColumn;
    private ButtonGroup topTabs;
    private TextView subtitleView;
    private TextView activeModelView;
    private TextView activeBadgeView;
    private TextView keyStatusView;
    private TextView assistantStatusView;
    private TextView locationPill;
    private TextView testBannerView;
    private TextView askButton;
    private TextView keyButton;
    private TextView enableButton;
    private TextView restoreButton;
    private TextView listHeaderView;
    private TextView filterPill;
    private LinearLayout modelList;
    private ScrollView modelScroll;

    private FrameLayout modalScrim;
    private Runnable modalCloseAction;

    private int selectedTab = TAB_RECOMMENDED;
    private String filterQuery = "";
    private int visibleLimit = PAGE_SIZE;
    private List<VoiceAgent.ModelInfo> cachedCatalog;
    private boolean loadingCatalog;
    private boolean testingConnection;

    private static final class RowHolder {
        final View row;
        final GradientDrawable bg;
        final TextView titleView;
        final TextView subView;
        final TextView badge;
        final String title;
        final String slug;
        final boolean free;
        boolean active;

        RowHolder(View row, GradientDrawable bg, TextView titleView, TextView subView, TextView badge,
                  String title, String slug, boolean free, boolean active) {
            this.row = row;
            this.bg = bg;
            this.titleView = titleView;
            this.subView = subView;
            this.badge = badge;
            this.title = title;
            this.slug = slug;
            this.free = free;
            this.active = active;
        }
    }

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

    @Override protected void onPause() {
        super.onPause();
        stopAnimations();
    }

    @Override public void onBackPressed() {
        if (modalCloseAction != null) {
            modalCloseAction.run();
            return;
        }
        super.onBackPressed();
    }

    private void stopAnimations() {
        if (topTabs != null) topTabs.stopAnimations();
        for (ValueAnimator a : viewAnimators.values()) {
            if (a != null) a.end();
        }
        viewAnimators.clear();
    }

    private View buildRoot() {
        root = new FrameLayout(this);
        GradientDrawable backdrop = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{palette.surfaceBright, palette.surface});
        root.setBackground(backdrop);

        CookieDrawable cookie = new CookieDrawable(palette.primaryContainer, 9, 0.08f);
        ImageView shape = new ImageView(this);
        shape.setImageDrawable(cookie);
        shape.setAlpha(0.45f);
        shape.setScaleX(2f);
        shape.setScaleY(2f);
        shape.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        FrameLayout.LayoutParams shapeLp = new FrameLayout.LayoutParams(dp(280), dp(280), Gravity.END | Gravity.TOP);
        shapeLp.setMargins(0, -dp(10), dp(20), 0);
        root.addView(shape, shapeLp);

        mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        mainColumn.setPadding(dp(SIDE), dp(32), dp(SIDE), dp(24));
        mainColumn.setClipChildren(false);
        mainColumn.setClipToPadding(false);
        root.addView(mainColumn, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mainColumn.addView(buildHeader(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = dp(14);
        mainColumn.addView(body, bodyLp);

        View leftCard = buildControlsCard();
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.42f);
        leftLp.setMarginEnd(dp(18));
        body.addView(leftCard, leftLp);

        View rightCard = buildModelsCard();
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.58f);
        body.addView(rightCard, rightLp);

        return root;
    }

    private View buildHeader() {
        FrameLayout header = new FrameLayout(this);
        header.setClipChildren(false);
        header.setClipToPadding(false);
        header.setPadding(0, dp(4), dp(6), dp(4));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("Veronica", 34, palette.onSurface, 760, 48);
        title.setIncludeFontPadding(false);
        titles.addView(title);

        subtitleView = text("", 14, palette.onSurfaceVariant, 500, 24);
        subtitleView.setPadding(dp(2), dp(3), 0, 0);
        titles.addView(subtitleView);
        header.addView(titles, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));

        topTabs = new ButtonGroup(this, font(600, 24), palette,
                new String[]{"Recommended", "Free", "Paid", "Custom"},
                null,
                new boolean[]{true, true, true, false},
                index -> {
                    if (index == 3) {
                        customModelEntry(topTabs.button(3));
                    } else {
                        selectedTab = index;
                        visibleLimit = PAGE_SIZE;
                        topTabs.select(index);
                        renderModels();
                    }
                });
        topTabs.select(selectedTab);
        header.addView(topTabs, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL));
        return header;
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
        box.setPadding(dp(20), dp(18), dp(20), dp(18));
        box.setClipChildren(false);
        box.setClipToPadding(false);
        scroll.addView(box, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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

        activeBadgeView = makeBadge("FREE");
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.setMarginStart(dp(8));
        modelRow.addView(activeBadgeView, abLp);
        box.addView(modelRow, mrLp);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = dp(8);
        keyStatusView = makeStatusPill("");
        assistantStatusView = makeStatusPill("");
        locationPill = makeCompactPill("City: Auto", () -> locationEntry(locationPill));
        locationPill.setSingleLine(true);
        locationPill.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp2.setMarginStart(dp(8));
        LinearLayout.LayoutParams sp3 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sp3.setMarginStart(dp(8));
        statusRow.addView(keyStatusView);
        statusRow.addView(assistantStatusView, sp2);
        statusRow.addView(locationPill, sp3);
        box.addView(statusRow, srLp);

        testBannerView = text("", 13, palette.onSurface, 500, 24);
        testBannerView.setPadding(dp(12), dp(8), dp(12), dp(8));
        testBannerView.setMaxLines(3);
        testBannerView.setEllipsize(TextUtils.TruncateAt.END);
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setCornerRadius(dp(Focus.MEDIA));
        bannerBg.setColor(palette.containerHigh);
        testBannerView.setBackground(bannerBg);
        testBannerView.setVisibility(View.GONE);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.topMargin = dp(10);
        box.addView(testBannerView, tbLp);

        askButton = makeActionPill("Ask Veronica", true, () -> {
            if (!AssistantSetup.hasKey(this)) {
                showTestBanner("Add your OpenRouter key first.", false);
                keyEntry(askButton);
            } else if (AssistService.showAssistant()) {
                finish();
            } else if (AssistantSetup.selected(this)) {
                showTestBanner("Press your remote mic button to start listening.", true);
            } else {
                showTestBanner("Enable Gemini voice below (or press the remote mic).", false);
            }
        });
        LinearLayout.LayoutParams firstBtnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        firstBtnLp.topMargin = dp(12);
        box.addView(askButton, firstBtnLp);

        TextView testButton = makeActionPill("Test key & model", false, this::runConnectionTest);
        box.addView(testButton, actionLp());

        keyButton = makeActionPill("OpenRouter API key", false, () -> keyEntry(keyButton));
        box.addView(keyButton, actionLp());

        enableButton = makeActionPill("Enable Gemini voice", false, this::confirmEnableVoice);
        box.addView(enableButton, actionLp());

        restoreButton = makeActionPill("Restore previous assistant", false, () -> restoreVoice(restoreButton));
        box.addView(restoreButton, actionLp());

        return scroll;
    }

    private View buildModelsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(18), dp(12), dp(12));
        card.setClipChildren(false);
        card.setClipToPadding(false);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(Focus.CARD));
        cardBg.setColor(withAlpha(palette.container, 0xCC));
        card.setBackground(cardBg);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(dp(10), 0, dp(10), dp(8));
        headerRow.setClipChildren(false);
        headerRow.setClipToPadding(false);

        listHeaderView = text("Recommended models", 18, palette.onSurface, 700, 24);
        listHeaderView.setSingleLine(true);
        listHeaderView.setEllipsize(TextUtils.TruncateAt.END);
        headerRow.addView(listHeaderView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        filterPill = makeCompactPill("Filter", () -> filterModelsEntry(filterPill));
        filterPill.setVisibility(View.GONE);
        LinearLayout.LayoutParams fpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fpLp.setMarginStart(dp(10));
        headerRow.addView(filterPill, fpLp);
        card.addView(headerRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        modelScroll = new ScrollView(this);
        modelScroll.setVerticalScrollBarEnabled(false);
        modelScroll.setClipChildren(false);
        modelScroll.setClipToPadding(false);
        modelList = new LinearLayout(this);
        modelList.setOrientation(LinearLayout.VERTICAL);
        modelList.setClipChildren(false);
        modelList.setClipToPadding(false);
        // 10 dp horizontal padding keeps 1.03x focus scale and shadows clear of ScrollView bounds.
        modelList.setPadding(dp(10), dp(6), dp(10), dp(12));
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
                ? (selected ? "Ready · Press Ask Veronica or your remote mic" : "Key saved · Enable voice to use your remote mic")
                : "Add your OpenRouter key to enable Veronica");

        activeModelView.setText(model.isEmpty() ? "Auto (" + VoiceAgent.MODEL + ")" : model);
        styleBadge(activeBadgeView, isFree, false, false);

        styleStatusPill(keyStatusView, hasKey ? "✓ Key saved" : "Key missing", hasKey);
        styleStatusPill(assistantStatusView, selected ? "✓ Active" : "Off", selected);
        String city = VoiceLocation.savedLabel(this);
        locationPill.setText(city.isEmpty() ? "Set city" : city);
        keyButton.setText(hasKey ? "Change OpenRouter key" : "Add OpenRouter key");

        // Keep 4 buttons visible at once so the left card fits cleanly within 540 dp without clipping.
        enableButton.setVisibility(selected ? View.GONE : View.VISIBLE);
        restoreButton.setVisibility(selected ? View.VISIBLE : View.GONE);
    }

    private void renderModels() {
        modelRows.clear();
        modelList.removeAllViews();
        modelScroll.scrollTo(0, 0);
        String current = AssistantSetup.savedModel(this);

        if (selectedTab == TAB_RECOMMENDED) {
            filterPill.setVisibility(View.GONE);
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
        if (cachedCatalog == null) {
            filterPill.setVisibility(View.GONE);
            listHeaderView.setText(freeOnly ? "Live Free OpenRouter models" : "Live Paid OpenRouter models");
            TextView loading = text("Loading models from OpenRouter…", 15, palette.onSurfaceVariant, 500, 24);
            loading.setPadding(dp(8), dp(18), dp(8), dp(18));
            modelList.addView(loading);
            fetchCatalog();
            return;
        }

        filterPill.setVisibility(View.VISIBLE);
        filterPill.setText(filterQuery.isEmpty() ? "Filter" : "Filter: " + filterQuery);

        String needle = filterQuery.toLowerCase(Locale.ROOT);
        List<VoiceAgent.ModelInfo> filtered = new ArrayList<>();
        for (VoiceAgent.ModelInfo m : cachedCatalog) {
            if (m.free != freeOnly) continue;
            if (!needle.isEmpty()
                    && !m.id.toLowerCase(Locale.ROOT).contains(needle)
                    && !m.name.toLowerCase(Locale.ROOT).contains(needle)) {
                continue;
            }
            filtered.add(m);
        }

        listHeaderView.setText((freeOnly ? "Live Free models (" : "Live Paid models (") + filtered.size() + ")");
        if (filtered.isEmpty()) {
            TextView empty = text(filterQuery.isEmpty()
                            ? "No models matched this filter."
                            : "No models match \"" + filterQuery + "\".",
                    15, palette.onSurfaceVariant, 500, 24);
            empty.setPadding(dp(8), dp(18), dp(8), dp(12));
            modelList.addView(empty);
            if (!filterQuery.isEmpty()) {
                modelList.addView(makeActionPill("Clear filter", false, () -> {
                    filterQuery = "";
                    visibleLimit = PAGE_SIZE;
                    renderModels();
                }), actionLp());
            }
            return;
        }

        appendModelSlice(filtered, 0, Math.min(visibleLimit, filtered.size()), current);
    }

    private void appendModelSlice(List<VoiceAgent.ModelInfo> filtered, int from, int to, String current) {
        for (int i = from; i < to; i++) {
            VoiceAgent.ModelInfo m = filtered.get(i);
            modelList.addView(makeModelRow(m.name, m.id, m.id, m.free, m.id.equals(current)));
        }
        if (to < filtered.size()) appendShowMore(filtered, to);
    }

    private void appendShowMore(List<VoiceAgent.ModelInfo> filtered, int from) {
        int remaining = filtered.size() - from;
        TextView more = makeActionPill("Show more (" + remaining + " remaining)", false, null);
        more.setOnClickListener(v -> {
            int insertAt = modelList.indexOfChild(more);
            modelList.removeView(more);
            int nextTo = Math.min(from + PAGE_SIZE, filtered.size());
            visibleLimit = nextTo;
            View firstNew = null;
            String activeSlug = AssistantSetup.savedModel(this);
            for (int i = from; i < nextTo; i++) {
                VoiceAgent.ModelInfo m = filtered.get(i);
                View row = makeModelRow(m.name, m.id, m.id, m.free, m.id.equals(activeSlug));
                if (firstNew == null) firstNew = row;
                modelList.addView(row, insertAt++);
            }
            if (nextTo < filtered.size()) appendShowMore(filtered, nextTo);
            if (firstNew != null) firstNew.requestFocus();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        modelList.addView(more, lp);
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
                    refreshSummary();
                    if (selectedTab != TAB_RECOMMENDED) renderModels();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    loadingCatalog = false;
                    if (isFinishing() || isDestroyed()) return;
                    if (selectedTab != TAB_RECOMMENDED) {
                        modelRows.clear();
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
        row.setPadding(dp(16), dp(9), dp(16), dp(9));
        row.setFocusable(true);
        row.setClickable(true);
        int restRadius = dp(Focus.MEDIA);
        int focusRadius = dp(14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(restRadius);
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

        TextView badge = makeBadge(free ? "FREE" : "PAID");
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.setMarginStart(dp(10));
        row.addView(badge, bLp);

        RowHolder holder = new RowHolder(row, bg, titleView, subView, badge, title, slug, free, active);
        modelRows.add(holder);
        applyRowStyle(holder, false);

        row.setOnFocusChangeListener((v, focused) -> {
            v.animate().scaleX(focused ? 1.03f : 1f).scaleY(focused ? 1.03f : 1f)
                    .setInterpolator(Motion.FAST_SPATIAL).setDuration(Motion.FAST_SPATIAL_MS).start();
            v.setOutlineSpotShadowColor(palette.primary);
            v.setOutlineAmbientShadowColor(palette.primary);
            v.animate().translationZ(focused ? dp(8) : 0)
                    .setInterpolator(Motion.FAST_EFFECTS).setDuration(Motion.FAST_EFFECTS_MS).start();
            ObjectAnimator corners = ObjectAnimator.ofFloat(bg, "cornerRadius", bg.getCornerRadius(), focused ? focusRadius : restRadius)
                    .setDuration(Motion.FAST_SPATIAL_MS);
            corners.setInterpolator(Motion.FAST_SPATIAL);
            corners.start();
            applyRowStyle(holder, true);
        });
        row.setOnClickListener(v -> {
            try {
                AssistantSetup.saveModel(this, slug);
                refreshSummary();
                // Update active indicators in-place so D-pad focus and scroll position are preserved.
                for (RowHolder h : modelRows) {
                    boolean nowActive = h.slug.equals(slug);
                    if (h.active != nowActive) {
                        h.active = nowActive;
                        h.titleView.setText((nowActive ? "✓ " : "") + h.title);
                        applyRowStyle(h, true);
                    }
                }
                showTestBanner("Selected: " + (slug.isEmpty() ? "Auto (" + VoiceAgent.MODEL + ")" : slug), true);
            } catch (Exception error) {
                showTestBanner("Couldn't save model selection.", false);
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);
        return row;
    }

    private void applyRowStyle(RowHolder h, boolean animate) {
        boolean focused = h.row.hasFocus();
        int fill = focused ? palette.inverseSurface : h.active ? palette.primary : palette.containerHigh;
        int ink = focused ? palette.inverseOnSurface : h.active ? palette.onPrimary : palette.onSurface;
        int subInk = focused
                ? withAlpha(palette.inverseOnSurface, 0xBF)
                : h.active ? withAlpha(palette.onPrimary, 0xCC) : palette.onSurfaceVariant;
        h.titleView.setTextColor(ink);
        h.subView.setTextColor(subInk);
        styleBadge(h.badge, h.free, focused, h.active);
        animateFill(h.row, h.bg, fill, animate);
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
                    showTestBanner("✓ Connected (" + result.millis + " ms) · " + used, true);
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
        if (positive) {
            bg.setColor(palette.containerHigh);
            bg.setStroke(dp(1.25f), withAlpha(palette.primary, 0xA6));
            testBannerView.setTextColor(palette.onSurface);
        } else {
            bg.setColor(0xFF5C1E1E);
            bg.setStroke(dp(1.25f), 0x80FFB4AB);
            testBannerView.setTextColor(0xFFFFDAD6);
        }
        testBannerView.setVisibility(View.VISIBLE);
    }

    private void locationEntry(View returnFocusTo) {
        String current = VoiceLocation.savedLabel(this);
        showInputModal(
                "Home city",
                "Veronica uses this city for local weather and time-aware replies.",
                "e.g. Mumbai, Ahmedabad, Bengaluru",
                current,
                false,
                "Save",
                current.isEmpty() ? null : "Auto",
                returnFocusTo,
                (value, errorView, close) -> {
                    String city = value.trim();
                    if (city.isEmpty()) {
                        VoiceLocation.setHomeCity(this, "");
                        close.run();
                        refreshSummary();
                        showTestBanner("Location set to Auto.", true);
                        return;
                    }
                    errorView.setText("Looking up " + city + "…");
                    errorView.setVisibility(View.VISIBLE);
                    new Thread(() -> {
                        VoiceLocation.Place found = VoiceLocation.setHomeCity(this, city);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (found != null) {
                                close.run();
                                refreshSummary();
                                showTestBanner("✓ Location: " + found.label, true);
                            } else {
                                errorView.setText("Couldn't find that city. Check spelling and try again.");
                                errorView.setVisibility(View.VISIBLE);
                            }
                        });
                    }, "geocode-city").start();
                },
                close -> {
                    VoiceLocation.setHomeCity(this, "");
                    close.run();
                    refreshSummary();
                    showTestBanner("Location set to Auto.", true);
                });
    }

    private void customModelEntry(View returnFocusTo) {
        showInputModal(
                "Custom OpenRouter model",
                "Enter a provider/model slug (e.g. openrouter/free), or leave blank for Auto.",
                "provider/model",
                AssistantSetup.savedModel(this),
                false,
                "Save",
                "Use Auto",
                returnFocusTo,
                (value, errorView, close) -> {
                    String slug = value.trim();
                    if (!AssistantSetup.validModel(slug)) {
                        errorView.setText("Enter a provider/model slug or leave blank for Auto.");
                        errorView.setVisibility(View.VISIBLE);
                        return;
                    }
                    try {
                        AssistantSetup.saveModel(this, slug);
                        close.run();
                        refreshSummary();
                        renderModels();
                        showTestBanner("Saved model: " + (slug.isEmpty() ? "Auto" : slug), true);
                    } catch (Exception error) {
                        errorView.setText("Couldn't save model.");
                        errorView.setVisibility(View.VISIBLE);
                    }
                },
                close -> {
                    try {
                        AssistantSetup.saveModel(this, "");
                        close.run();
                        refreshSummary();
                        renderModels();
                        showTestBanner("Saved model: Auto", true);
                    } catch (Exception ignored) { }
                });
    }

    private void filterModelsEntry(View returnFocusTo) {
        showInputModal(
                "Filter models",
                "Match model name or provider slug (e.g. gemini, llama, qwen, deepseek).",
                "Search models",
                filterQuery,
                false,
                "Apply",
                filterQuery.isEmpty() ? null : "Clear",
                returnFocusTo,
                (value, errorView, close) -> {
                    filterQuery = value.trim();
                    visibleLimit = PAGE_SIZE;
                    close.run();
                    renderModels();
                },
                close -> {
                    filterQuery = "";
                    visibleLimit = PAGE_SIZE;
                    close.run();
                    renderModels();
                });
    }

    private void keyEntry(View returnFocusTo) {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        showInputModal(
                "OpenRouter API key",
                "Stored only on this TV. Spoken requests and TV context go through OpenRouter only when you ask.",
                "sk-or-v1-...",
                "",
                true,
                "Save",
                null,
                returnFocusTo,
                (value, errorView, close) -> {
                    if (!AssistantSetup.validKey(value)) {
                        errorView.setText("Enter one API key without spaces.");
                        errorView.setVisibility(View.VISIBLE);
                        return;
                    }
                    try {
                        AssistantSetup.saveKey(this, value);
                        close.run();
                        refreshSummary();
                        showTestBanner("OpenRouter key saved. Tap Test key & model to verify.", true);
                    } catch (Exception error) {
                        errorView.setText("Couldn't save key.");
                        errorView.setVisibility(View.VISIBLE);
                    }
                },
                null);
    }

    private void confirmEnableVoice() {
        if (!AssistantSetup.hasKey(this)) {
            showTestBanner("Add your OpenRouter key before enabling voice.", false);
            keyEntry(enableButton);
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

    private void restoreVoice(View returnFocusTo) {
        if (!AssistantSetup.selected(this)) {
            showTestBanner("Gemini is not currently selected.", true);
            return;
        }
        String previous = AssistantSetup.previousLabel(this);
        String msg = previous == null
                ? "This installation did not save a previous assistant. Open Android's default-app settings to pick one, or run assistant.sh <tv-ip> restore."
                : "Previous selection: " + previous + ".\n\nOpen Android's default-app settings, choose Digital assistant, then select it (or run assistant.sh <tv-ip> restore).";
        showConfirmModal(
                "Restore previous assistant",
                msg,
                "Open settings",
                returnFocusTo,
                () -> {
                    try {
                        startActivity(AssistantSetup.chooser(this));
                    } catch (Exception unavailable) {
                        showTestBanner("Assistant settings unavailable. Run: assistant.sh <tv-ip> restore", false);
                    }
                });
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

    // ---- Material 3 Expressive Modals (replacing unstyled system AlertDialog) ----

    private interface ModalSubmit {
        void onSubmit(String value, TextView errorView, Runnable close);
    }

    private interface ModalSecondary {
        void onSecondary(Runnable close);
    }

    private LinearLayout openModalCard(String title, String message, Runnable close) {
        dismissModalImmediate();
        mainColumn.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        modalScrim = new FrameLayout(this);
        modalScrim.setBackgroundColor(withAlpha(palette.surface, 0xD9));
        modalScrim.setClickable(true);
        modalScrim.setAlpha(0f);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(26), dp(24), dp(26), dp(24));
        card.setClipChildren(false);
        card.setClipToPadding(false);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(Focus.CARD));
        cardBg.setColor(palette.container);
        cardBg.setStroke(dp(1), withAlpha(palette.onSurfaceVariant, 0x33));
        card.setBackground(cardBg);

        card.addView(text(title, 22, palette.onSurface, 700, 24));
        TextView msgView = text(message, 14, palette.onSurfaceVariant, 450, 24);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = dp(6);
        card.addView(msgView, msgLp);

        modalCloseAction = close;
        modalScrim.setOnClickListener(v -> close.run());
        card.setOnClickListener(v -> { });
        return card;
    }

    private void presentModalCard(LinearLayout card) {
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(dp(460), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        modalScrim.addView(card, cardLp);
        root.addView(modalScrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        modalScrim.animate().alpha(1f).setDuration(Motion.DEFAULT_EFFECTS_MS).setInterpolator(Motion.DEFAULT_EFFECTS).start();
        card.animate().scaleX(1f).scaleY(1f).setDuration(Motion.DEFAULT_SPATIAL_MS).setInterpolator(Motion.DEFAULT_SPATIAL).start();
    }

    private void showInputModal(String title, String message, String hint, String initial, boolean secret,
                                String primaryLabel, String secondaryLabel, View returnFocusTo,
                                ModalSubmit onSubmit, ModalSecondary onSecondary) {
        final EditText input = new EditText(this);
        Runnable close = () -> {
            if (secret) input.getText().clear();
            InputMethodManager imm = getSystemService(InputMethodManager.class);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
            if (secret) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            closeModal(returnFocusTo);
        };
        LinearLayout card = openModalCard(title, message, close);

        FrameLayout inputBox = new FrameLayout(this);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setCornerRadius(dp(Focus.MEDIA));
        inputBg.setColor(palette.containerHigh);
        inputBg.setStroke(dp(1.5f), withAlpha(palette.onSurfaceVariant, 0x44));
        inputBox.setBackground(inputBg);
        inputBox.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ibLp.topMargin = dp(16);

        input.setBackground(null);
        input.setSingleLine(true);
        input.setTextColor(palette.onSurface);
        input.setHintTextColor(withAlpha(palette.onSurfaceVariant, 0x99));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setTypeface(font(500, 24));
        input.setHint(hint);
        input.setPadding(0, 0, 0, 0);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        if (secret) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            input.setSaveEnabled(false);
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            if (initial != null && !initial.isEmpty()) {
                input.setText(initial);
                input.setSelection(initial.length());
            }
        }
        input.setOnFocusChangeListener((v, focused) ->
                inputBg.setStroke(dp(focused ? 2f : 1.5f), focused ? palette.primary : withAlpha(palette.onSurfaceVariant, 0x44)));
        inputBox.addView(input, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(inputBox, ibLp);

        TextView errorView = text("", 13, 0xFFFFB4AB, 500, 24);
        errorView.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(8);
        card.addView(errorView, errLp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = dp(18);

        buttons.addView(makeModalPill("Cancel", false, close));
        if (secondaryLabel != null && onSecondary != null) {
            buttons.addView(new Space(this), new LinearLayout.LayoutParams(dp(10), 1));
            buttons.addView(makeModalPill(secondaryLabel, false, () -> onSecondary.onSecondary(close)));
        }
        buttons.addView(new Space(this), new LinearLayout.LayoutParams(dp(10), 1));
        buttons.addView(makeModalPill(primaryLabel, true, () -> onSubmit.onSubmit(input.getText().toString(), errorView, close)));

        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                onSubmit.onSubmit(input.getText().toString(), errorView, close);
                return true;
            }
            return false;
        });

        card.addView(buttons, btnRowLp);
        presentModalCard(card);
        input.requestFocus();
    }

    private void showConfirmModal(String title, String message, String primaryLabel, View returnFocusTo, Runnable onConfirm) {
        Runnable close = () -> closeModal(returnFocusTo);
        LinearLayout card = openModalCard(title, message, close);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = dp(20);

        buttons.addView(makeModalPill("Cancel", false, close));
        buttons.addView(new Space(this), new LinearLayout.LayoutParams(dp(10), 1));
        TextView confirmBtn = makeModalPill(primaryLabel, true, () -> {
            close.run();
            onConfirm.run();
        });
        buttons.addView(confirmBtn);
        card.addView(buttons, btnRowLp);

        presentModalCard(card);
        confirmBtn.requestFocus();
    }

    private void closeModal(View returnFocusTo) {
        final FrameLayout closing = modalScrim;
        modalScrim = null;
        modalCloseAction = null;
        mainColumn.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (returnFocusTo != null && returnFocusTo.isAttachedToWindow()) returnFocusTo.requestFocus();
        else if (askButton != null) askButton.requestFocus();
        if (closing != null) {
            closing.animate().alpha(0f).setDuration(Motion.FAST_EFFECTS_MS).setInterpolator(Motion.FAST_EFFECTS)
                    .setListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator animation) {
                            root.removeView(closing);
                        }
                    }).start();
        }
    }

    private void dismissModalImmediate() {
        if (modalScrim != null) {
            root.removeView(modalScrim);
            modalScrim = null;
        }
        modalCloseAction = null;
        mainColumn.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
    }

    // ---- Material 3 Expressive view helpers ----

    private TextView makePill(String label, float sp, int padH, int padV, float focusScale, boolean primary, int weight, Runnable onClick) {
        TextView btn = text(label, sp, primary ? palette.onPrimary : palette.onSurface, weight, 24);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));
        btn.setFocusable(true);
        btn.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        btn.setBackground(bg);

        Runnable style = () -> {
            boolean focused = btn.hasFocus();
            int fill = focused ? palette.inverseSurface : primary ? palette.primary : palette.containerHigh;
            int ink = focused ? palette.inverseOnSurface : primary ? palette.onPrimary : palette.onSurface;
            btn.setTextColor(ink);
            animateFill(btn, bg, fill, btn.isAttachedToWindow());
        };
        style.run();

        btn.setOnFocusChangeListener((v, focused) -> {
            v.animate().scaleX(focused ? focusScale : 1f).scaleY(focused ? focusScale : 1f)
                    .setInterpolator(Motion.FAST_SPATIAL).setDuration(Motion.FAST_SPATIAL_MS).start();
            v.setOutlineSpotShadowColor(palette.primary);
            v.setOutlineAmbientShadowColor(palette.primary);
            v.animate().translationZ(focused ? dp(6) : 0)
                    .setInterpolator(Motion.FAST_EFFECTS).setDuration(Motion.FAST_EFFECTS_MS).start();
            style.run();
        });
        if (onClick != null) btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    private TextView makeActionPill(String label, boolean primary, Runnable onClick) {
        return makePill(label, 14, 16, 10, 1.04f, primary, 650, onClick);
    }

    private TextView makeModalPill(String label, boolean primary, Runnable onClick) {
        return makePill(label, 14, 20, 10, 1.04f, primary, 650, onClick);
    }

    private TextView makeCompactPill(String label, Runnable onClick) {
        return makePill(label, 13, 14, 7, 1.05f, false, 600, onClick);
    }

    private LinearLayout.LayoutParams actionLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        return lp;
    }

    private TextView makeStatusPill(String label) {
        TextView pill = text(label, 12, palette.onSurfaceVariant, 560, 24);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        bg.setColor(palette.containerHigh);
        pill.setBackground(bg);
        return pill;
    }

    private void styleStatusPill(TextView pill, String label, boolean positive) {
        pill.setText(label);
        GradientDrawable bg = (GradientDrawable) pill.getBackground();
        bg.setColor(positive ? withAlpha(palette.primary, 0x26) : palette.containerHigh);
        pill.setTextColor(positive ? palette.primary : palette.onSurfaceVariant);
    }

    private TextView makeBadge(String label) {
        TextView badge = text(label, 11, palette.onSurface, 760, 24);
        badge.setLetterSpacing(0.08f);
        badge.setPadding(dp(9), dp(3), dp(9), dp(3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        badge.setBackground(bg);
        return badge;
    }

    private void styleBadge(TextView badge, boolean free, boolean rowFocused, boolean rowActive) {
        badge.setText(free ? "FREE" : "PAID");
        GradientDrawable bg = (GradientDrawable) badge.getBackground();
        if (rowFocused) {
            if (free) {
                bg.setColor(0x1F146C2E);
                badge.setTextColor(0xFF146C2E);
            } else {
                bg.setColor(withAlpha(palette.inverseOnSurface, 0x16));
                badge.setTextColor(palette.inverseOnSurface);
            }
        } else if (rowActive) {
            bg.setColor(withAlpha(palette.onPrimary, 0x22));
            badge.setTextColor(palette.onPrimary);
        } else if (free) {
            bg.setColor(0xFF1D3E28);
            badge.setTextColor(0xFF8BE2A3);
        } else {
            bg.setColor(withAlpha(palette.onSurfaceVariant, 0x22));
            badge.setTextColor(palette.onSurfaceVariant);
        }
    }

    private void animateFill(View view, GradientDrawable bg, int toColor, boolean animate) {
        ValueAnimator prev = viewAnimators.get(view);
        if (prev != null) prev.cancel();
        viewAnimators.remove(view);
        Integer current = viewFills.get(view);
        if (!animate || current == null || current == toColor || !view.isAttachedToWindow()) {
            bg.setColor(toColor);
            viewFills.put(view, toColor);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofArgb(current, toColor).setDuration(Motion.FAST_EFFECTS_MS);
        anim.setInterpolator(Motion.FAST_EFFECTS);
        anim.addUpdateListener(a -> {
            int color = (int) a.getAnimatedValue();
            viewFills.put(view, color);
            bg.setColor(color);
        });
        viewAnimators.put(view, anim);
        anim.start();
    }

    private boolean isLikelyFree(String slug) {
        if (slug == null || slug.isEmpty() || "openrouter/free".equals(slug)
                || "stealth/tinsel-alpha".equals(slug) || slug.endsWith(":free")) return true;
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
        return Fonts.get(this, weight, opsz);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private int dp(float value) {
        return Focus.dp(this, value);
    }
}

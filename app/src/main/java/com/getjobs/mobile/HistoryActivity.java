package com.getjobs.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HistoryActivity extends Activity {
    private static final int CREATE_CSV = 2001;
    private static final int PAGE_SIZE = 80;
    private static final String SOURCE_UNRECORDED = "__UNRECORDED__";

    private JobStore store;
    private AppSettings settings;
    private String filterPlatform;
    private String filterStatus;
    private String filterSource;
    private String filterQuery;
    private HistoryAdapter historyAdapter;
    private int loadedTotal;
    private final ExecutorService pageExecutor = Executors.newSingleThreadExecutor();
    private final List<Button> statusChipButtons = new ArrayList<>();
    private final List<Button> sourceChipButtons = new ArrayList<>();
    private TextView summaryTotalView;
    private TextView summaryStatusView;
    private RecyclerView recordsRecycler;
    private TextView emptyRecordsView;
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new JobStore(this);
        settings = new AppSettings(this);
        filterPlatform = getSharedPreferences(
                "history_filters", MODE_PRIVATE).getString("platform", "");
        filterStatus = getSharedPreferences(
                "history_filters", MODE_PRIVATE).getString("status", "");
        filterSource = getSharedPreferences(
                "history_filters", MODE_PRIVATE).getString("source", "");
        filterQuery = getSharedPreferences(
                "history_filters", MODE_PRIVATE).getString("query", "");
        setContentView(buildContent());
    }

    private View buildContent() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(UiDesign.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(UiDesign.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), dp(28));
        scroll.addView(root);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 0.9f));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("岗位记录", 24, UiDesign.TEXT, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button export = compactButton("导出 CSV");
        export.setOnClickListener(v -> exportCsv());
        header.addView(export);
        root.addView(header);

        LinearLayout filters = card();
        Spinner platformSpinner = new Spinner(this);
        String[] platformOptions = new String[Platform.values().length + 1];
        platformOptions[0] = "全部平台";
        for (int i = 0; i < Platform.values().length; i++) {
            platformOptions[i + 1] = Platform.values()[i].displayName;
        }
        ArrayAdapter<String> platformAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, platformOptions);
        platformAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        platformSpinner.setAdapter(platformAdapter);
        platformSpinner.setSelection(platformIndex(filterPlatform), false);
        platformSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String next = position == 0 ? "" : Platform.values()[position - 1].name();
                if (!next.equals(filterPlatform)) {
                    filterPlatform = next;
                    getSharedPreferences("history_filters", MODE_PRIVATE)
                            .edit().putString("platform", next).apply();
                    recreate();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        platformSpinner.setVisibility(View.GONE);
        filters.addView(platformSpinner);

        String[] statusOptions = {"全部", "已投递", "待处理", "已过滤",
                "结果未知", "投递失败"};
        HorizontalScrollView statusScroll = new HorizontalScrollView(this);
        statusScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout statusChips = new LinearLayout(this);
        statusChips.setOrientation(LinearLayout.HORIZONTAL);
        statusChipButtons.clear();
        for (String label : statusOptions) {
            String next = "全部".equals(label) ? "" : label;
            boolean selected = next.equals(filterStatus);
            Button chip = UiDesign.chip(this, label, selected);
            chip.setTag(next);
            chip.setOnClickListener(v -> {
                if (next.equals(filterStatus)) return;
                filterStatus = next;
                getSharedPreferences("history_filters", MODE_PRIVATE)
                        .edit().putString("status", next).apply();
                refreshStatusChipStyles();
                reloadHistoryData();
            });
            LinearLayout.LayoutParams chipParams =
                    new LinearLayout.LayoutParams(-2, dp(42));
            chipParams.setMargins(0, 0, dp(7), 0);
            statusChips.addView(chip, chipParams);
            statusChipButtons.add(chip);
        }
        statusScroll.addView(statusChips);
        filters.addView(statusScroll, topParams(8));

        String[] sourceOptions = {"全部来源", "首页推荐", "首页最新", "关键词搜索", "未记录"};
        HorizontalScrollView sourceScroll = new HorizontalScrollView(this);
        sourceScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout sourceChips = new LinearLayout(this);
        sourceChips.setOrientation(LinearLayout.HORIZONTAL);
        sourceChipButtons.clear();
        for (String label : sourceOptions) {
            String next = "全部来源".equals(label) ? ""
                    : "未记录".equals(label) ? SOURCE_UNRECORDED : label;
            Button chip = UiDesign.chip(this, label, next.equals(filterSource));
            chip.setTag(next);
            chip.setOnClickListener(v -> {
                if (next.equals(filterSource)) return;
                filterSource = next;
                getSharedPreferences("history_filters", MODE_PRIVATE)
                        .edit().putString("source", next).apply();
                refreshStatusChipStyles();
                reloadHistoryData();
            });
            LinearLayout.LayoutParams chipParams =
                    new LinearLayout.LayoutParams(-2, dp(42));
            chipParams.setMargins(0, 0, dp(7), 0);
            sourceChips.addView(chip, chipParams);
            sourceChipButtons.add(chip);
        }
        sourceScroll.addView(sourceChips);
        filters.addView(sourceScroll, topParams(8));

        EditText queryInput = new EditText(this);
        queryInput.setHint("搜索岗位、公司、来源或关键词，例如：agent");
        queryInput.setSingleLine(true);
        queryInput.setText(filterQuery);
        queryInput.setTextSize(14);
        queryInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        queryInput.setBackground(null);
        queryInput.setTextColor(UiDesign.TEXT);
        TextInputLayout queryWrapper = new TextInputLayout(this);
        queryWrapper.setHint("搜索岗位、公司、来源或关键词");
        queryWrapper.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        queryWrapper.setBoxBackgroundColor(UiDesign.SOFT);
        queryWrapper.setBoxStrokeColor(UiDesign.BORDER);
        queryWrapper.setBoxCornerRadii(dp(12), dp(12), dp(12), dp(12));
        queryWrapper.addView(queryInput, new LinearLayout.LayoutParams(-1, -2));
        filters.addView(queryWrapper, topParams(8));

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        Button applySearch = compactButton("搜索");
        applySearch.setOnClickListener(v -> applyHistoryQuery(
                queryInput.getText().toString().trim()));
        queryInput.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            applyHistoryQuery(queryInput.getText().toString().trim());
            return true;
        });
        Button clearSearch = compactButton("清空");
        clearSearch.setOnClickListener(v -> {
            queryInput.setText("");
            applyHistoryQuery("");
            queryInput.clearFocus();
        });
        searchRow.addView(applySearch, weightParams());
        searchRow.addView(clearSearch, weightParams());
        filters.addView(searchRow, topParams(6));
        root.addView(filters, topParams(10));

        List<JobStore.JobRow> rows = store.listFilteredPage(
                filterPlatform, filterStatus, filterSource, filterQuery, PAGE_SIZE, 0);
        JobStore.FilterStats stats = store.filterStats(
                filterPlatform, filterStatus, filterSource, filterQuery);
        int total = stats.total;
        int delivered = stats.delivered;
        int pending = stats.pending;
        int filtered = stats.filtered;
        int unknown = stats.unknown;
        int failed = stats.failed;

        LinearLayout summary = card();
        summaryTotalView = text("共 " + total + " 个岗位", 18,
                Color.rgb(0, 105, 92), true);
        summaryStatusView = text(
                "已投递 " + delivered + " · 待处理 " + pending
                        + " · 已过滤 " + filtered + " · 未知 " + unknown
                        + " · 失败 " + failed,
                14, Color.rgb(62, 80, 79), false);
        summary.addView(summaryTotalView);
        summary.addView(summaryStatusView, topParams(8));
        Button reopenFiltered = compactButton("按当前规则重评已过滤岗位");
        reopenFiltered.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("重新评估已过滤岗位")
                .setMessage("只会把“已过滤”改回“待处理”。已投递和结果未知的岗位不会受影响。")
                .setPositiveButton("开始重评", (dialog, which) -> {
                    int changed = store.reopenFiltered(Platform.BOSS.name(),
                            settings.accountLabel(Platform.BOSS));
                    Toast.makeText(this, "已重新排队 " + changed + " 个岗位",
                            Toast.LENGTH_LONG).show();
                    recreate();
                })
                .setNegativeButton("取消", null)
                .show());
        summary.addView(reopenFiltered, topParams(8));
        root.addView(summary, topParams(12));

        LinearLayout runDetails = card();
        boolean hasRunDetails = false;
        long sessionStarted = settings.sessionStartedAt();
        if (sessionStarted > 0L) {
            JobStore.SessionStats current = store.sessionStats(
                    Platform.BOSS.name(),
                    settings.accountLabel(Platform.BOSS), sessionStarted);
            runDetails.addView(text(String.format(Locale.CHINA,
                    "本次运行：共 %d · 已投递 %d · 待处理 %d · 已过滤 %d · 失败 %d",
                    current.total, current.delivered, current.pending,
                    current.filtered, current.failed),
                    14, Color.rgb(0, 105, 92), true), topParams(10));
            runDetails.addView(text("本次运行从 " + dateFormat.format(new Date(sessionStarted))
                    + " 开始；下方列表仍保留全部历史记录。", 13,
                    Color.rgb(91, 107, 106), false), topParams(5));
            hasRunDetails = true;
        }
        String topReasons = summarizeReasons(rows, 4);
        if (!topReasons.isBlank()) {
            runDetails.addView(text("主要未投原因\n" + topReasons, 13,
                    Color.rgb(133, 86, 35), false), topParams(10));
            hasRunDetails = true;
        }
        if (hasRunDetails) {
            Button toggleRun = compactButton("查看本轮概况与未投原因");
            runDetails.setVisibility(View.GONE);
            toggleRun.setOnClickListener(v -> {
                boolean show = runDetails.getVisibility() != View.VISIBLE;
                runDetails.setVisibility(show ? View.VISIBLE : View.GONE);
                toggleRun.setText(show ? "收起本轮概况" : "查看本轮概况与未投原因");
            });
            root.addView(toggleRun, topParams(8));
            root.addView(runDetails, topParams(8));
        }

        LinearLayout eventSection = new LinearLayout(this);
        eventSection.setOrientation(LinearLayout.VERTICAL);
        Button toggleLogs = compactButton("运行日志");
        toggleLogs.setOnClickListener(v -> {
            boolean show = eventSection.getVisibility() != View.VISIBLE;
            eventSection.setVisibility(show ? View.VISIBLE : View.GONE);
            toggleLogs.setText(show ? "收起日志" : "运行日志");
        });
        root.addView(toggleLogs, topParams(12));
        eventSection.setVisibility(View.GONE);
        eventSection.addView(text("最近任务事件", 20, Color.rgb(27, 50, 49), true), topParams(10));
        List<JobStore.TaskEvent> events = store.recentEvents(filterPlatform, 10);
        if (events.isEmpty()) {
            LinearLayout emptyEvents = card();
            emptyEvents.addView(text("暂无任务事件", 15, Color.rgb(72, 91, 90), false));
            eventSection.addView(emptyEvents, topParams(8));
        } else {
            LinearLayout eventBox = card();
            for (JobStore.TaskEvent event : events) {
                String prefix = dateFormat.format(new Date(event.createdAt)) + " · ";
                eventBox.addView(text(prefix + event.message, 13,
                        "success".equals(event.type)
                                ? Color.rgb(0, 112, 91) : Color.rgb(55, 73, 72), false),
                        topParams(6));
            }
            eventSection.addView(eventBox, topParams(8));
        }
        root.addView(eventSection);

        FrameLayout listHost = new FrameLayout(this);
        recordsRecycler = new RecyclerView(this);
        recordsRecycler.setLayoutManager(new LinearLayoutManager(this));
        recordsRecycler.setClipToPadding(false);
        recordsRecycler.setPadding(dp(20), dp(8), dp(20), dp(20));
        loadedTotal = total;
        historyAdapter = new HistoryAdapter(rows);
        recordsRecycler.setAdapter(historyAdapter);
        listHost.addView(recordsRecycler, new FrameLayout.LayoutParams(-1, -1));
        emptyRecordsView = text("暂无岗位记录\n开启只检查模式并运行一次后，识别结果会显示在这里。",
                15, Color.rgb(91, 107, 106), false);
        emptyRecordsView.setGravity(Gravity.CENTER);
        emptyRecordsView.setPadding(dp(24), dp(24), dp(24), dp(24));
        emptyRecordsView.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams emptyParams = new FrameLayout.LayoutParams(-1, -1);
        emptyParams.gravity = Gravity.CENTER;
        listHost.addView(emptyRecordsView, emptyParams);
        shell.addView(listHost, new LinearLayout.LayoutParams(-1, 0, 1.1f));

        LinearLayout navigation = UiDesign.navBar(this);
        String[] labels = {"工作台", "任务配置", "岗位记录", "我的"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_tune,
                R.drawable.ic_records, R.drawable.ic_person};
        for (int i = 0; i < labels.length; i++) {
            Button tab = UiDesign.navButton(this, labels[i], icons[i]);
            if (i == 2) {
                UiDesign.styleNavButton(this, tab, true);
            } else {
                UiDesign.styleNavButton(this, tab, false);
                final int page = i == 3 ? 2 : i;
                tab.setOnClickListener(v -> openMainPage(page));
            }
            navigation.addView(tab, new LinearLayout.LayoutParams(0, dp(58), 1f));
        }
        LinearLayout navContainer = new LinearLayout(this);
        navContainer.setPadding(dp(12), dp(6), dp(12), dp(10));
        navContainer.setBackgroundColor(UiDesign.BG);
        navContainer.addView(navigation, new LinearLayout.LayoutParams(-1, -2));
        shell.addView(navContainer, new LinearLayout.LayoutParams(-1, -2));
        return shell;
    }

    private void applyHistoryQuery(String next) {
        getSharedPreferences("history_filters", MODE_PRIVATE)
                .edit().putString("query", next == null ? "" : next.trim()).apply();
        filterQuery = next == null ? "" : next.trim();
        reloadHistoryData();
    }

    private void refreshStatusChipStyles() {
        for (Button button : statusChipButtons) {
            UiDesign.styleChip(button, String.valueOf(button.getTag()).equals(filterStatus));
        }
        for (Button button : sourceChipButtons) {
            UiDesign.styleChip(button, String.valueOf(button.getTag()).equals(filterSource));
        }
    }

    private void reloadHistoryData() {
        if (summaryTotalView != null) summaryTotalView.setText("正在加载岗位…");
        if (summaryStatusView != null) summaryStatusView.setText("正在更新筛选结果");
        pageExecutor.execute(() -> {
            List<JobStore.JobRow> next = store.listFilteredPage(
                    filterPlatform, filterStatus, filterSource, filterQuery, PAGE_SIZE, 0);
            JobStore.FilterStats stats = store.filterStats(
                    filterPlatform, filterStatus, filterSource, filterQuery);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (summaryTotalView != null) {
                    summaryTotalView.setText("共 " + stats.total + " 个岗位");
                }
                if (summaryStatusView != null) {
                    summaryStatusView.setText("已投递 " + stats.delivered
                            + " · 待处理 " + stats.pending
                            + " · 已过滤 " + stats.filtered
                            + " · 未知 " + stats.unknown
                            + " · 失败 " + stats.failed);
                }
                loadedTotal = stats.total;
                if (historyAdapter != null) historyAdapter.replaceRows(next, stats.total);
                if (emptyRecordsView != null) {
                    emptyRecordsView.setVisibility(next.isEmpty() ? View.VISIBLE : View.GONE);
                }
                if (recordsRecycler != null) recordsRecycler.scrollToPosition(0);
            });
        });
    }

    private void openMainPage(int page) {
        Intent intent = new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_PAGE, page)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private final class HistoryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_JOB = 0;
        private static final int TYPE_FOOTER = 1;

        private final List<JobStore.JobRow> rows = new ArrayList<>();
        private boolean loading;

        HistoryAdapter(List<JobStore.JobRow> initialRows) {
            if (initialRows != null) rows.addAll(initialRows);
        }

        @Override
        public int getItemViewType(int position) {
            return position < rows.size() ? TYPE_JOB : TYPE_FOOTER;
        }

        @Override
        public int getItemCount() {
            return rows.size() + (rows.size() < loadedTotal ? 1 : 0);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == TYPE_FOOTER) {
                Button button = compactButton("加载更多");
                button.setOnClickListener(v -> loadMore());
                return new FooterHolder(button);
            }
            FrameLayout container = new FrameLayout(HistoryActivity.this);
            container.setPadding(0, dp(10), 0, 0);
            return new JobHolder(container);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof FooterHolder) {
                FooterHolder footer = (FooterHolder) holder;
                footer.button.setEnabled(!loading);
                footer.button.setText(loading ? "加载中…" : "加载更多");
                return;
            }
            ((JobHolder) holder).bind(rows.get(position));
        }

        private void loadMore() {
            if (loading || rows.size() >= loadedTotal) return;
            loading = true;
            notifyItemChanged(rows.size());
            int offset = rows.size();
            pageExecutor.execute(() -> {
                List<JobStore.JobRow> next = store.listFilteredPage(
                        filterPlatform, filterStatus, filterSource, filterQuery,
                        PAGE_SIZE, offset);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    rows.addAll(next);
                    loading = false;
                    notifyDataSetChanged();
                });
            });
        }

        private void replaceRows(List<JobStore.JobRow> next, int total) {
            rows.clear();
            if (next != null) rows.addAll(next);
            loadedTotal = Math.max(0, total);
            loading = false;
            notifyDataSetChanged();
        }
    }

    private final class JobHolder extends RecyclerView.ViewHolder {
        private final FrameLayout container;

        JobHolder(FrameLayout container) {
            super(container);
            this.container = container;
        }

        void bind(JobStore.JobRow row) {
            container.removeAllViews();
            container.addView(jobCard(row), new FrameLayout.LayoutParams(-1, -2));
        }
    }

    private static final class FooterHolder extends RecyclerView.ViewHolder {
        final Button button;

        FooterHolder(Button button) {
            super(button);
            this.button = button;
        }
    }

    @Override
    protected void onDestroy() {
        pageExecutor.shutdownNow();
        super.onDestroy();
    }

    private View jobCard(JobStore.JobRow row) {
        MaterialCardView materialCard = new MaterialCardView(this);
        materialCard.setCardBackgroundColor(UiDesign.SURFACE);
        materialCard.setRadius(dp(16));
        materialCard.setStrokeColor(UiDesign.BORDER);
        materialCard.setStrokeWidth(dp(1));
        materialCard.setCardElevation(dp(1));
        materialCard.setUseCompatPadding(false);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        materialCard.addView(card, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(row.title, 17, Color.rgb(28, 49, 48), true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        TextView status = text(row.status, 13, statusColor(row.status), true);
        status.setPadding(dp(8), dp(4), dp(8), dp(4));
        status.setBackgroundColor(statusBackground(row.status));
        top.addView(status);
        card.addView(top);

        StringBuilder meta = new StringBuilder(row.platform);
        if (!row.accountLabel.isBlank()) {
            meta.append(" · ").append(row.accountLabel);
        }
        if (!row.company.isBlank()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(row.company);
        }
        if (!row.salary.isBlank()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(row.salary);
        }
        if (!row.experience.isBlank()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(row.experience);
        }
        if (!row.degree.isBlank()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(row.degree);
        }
        if (!row.hrActive.isBlank()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("HR ").append(row.hrActive);
        }
        if (meta.length() > 0) {
            card.addView(text(meta.toString(), 14, Color.rgb(75, 94, 93), false), topParams(6));
        }
        String source = row.source.isBlank() ? "未记录（旧数据）" : row.source;
        if (!row.searchKeyword.isBlank()) {
            source += " · 关键词：" + row.searchKeyword;
        }
        card.addView(text("来源：" + source, 12,
                Color.rgb(91, 107, 106), false), topParams(4));
        List<String> evidence = AiClient.evidenceLines(row.aiEvidence);
        List<String> gaps = AiClient.gapLines(row.aiGaps);
        if (row.aiScore > 0 || !evidence.isEmpty() || !gaps.isEmpty()) {
            String scoreText = row.aiScore > 0
                    ? "AI 匹配度 " + row.aiScore + " · " + matchLabel(row.aiScore)
                    : "AI 岗位分析";
            card.addView(text(scoreText, 13, Color.rgb(0, 105, 92), true), topParams(8));
            if (!evidence.isEmpty()) {
                card.addView(text("简历命中：" + joinLimited(evidence, 2, 64), 13,
                        Color.rgb(45, 78, 76), false), topParams(5));
            }
            if (!gaps.isEmpty()) {
                card.addView(text("能力缺口：" + joinLimited(gaps, 2, 56), 13,
                        Color.rgb(133, 86, 35), false), topParams(5));
            }
        }
        if (!row.reason.isBlank()) {
            card.addView(text("原因：" + row.reason, 13,
                    Color.rgb(133, 86, 35), false), topParams(6));
        }
        if (!row.aiGreeting.isBlank()) {
            card.addView(text("招呼语（" + greetingSourceLabel(row.aiGreetingSource)
                            + "）：" + row.aiGreeting,
                    13, Color.rgb(45, 78, 76), false), topParams(6));
        }
        String auditSummary = auditSummary(row.aiAudit);
        if (!auditSummary.isBlank()) {
            card.addView(text("AI审计：" + auditSummary, 12,
                    Color.rgb(91, 107, 106), false), topParams(5));
        }
        if (!row.imageStatus.isBlank()) {
            card.addView(text("图片简历：" + row.imageStatus, 13,
                    "待补发".equals(row.imageStatus)
                            ? Color.rgb(180, 62, 55) : Color.rgb(0, 105, 92), false),
                    topParams(6));
        }
        card.addView(text(dateFormat.format(new Date(row.updatedAt)),
                12, Color.rgb(128, 141, 140), false), topParams(8));
        return materialCard;
    }

    private static String matchLabel(int score) {
        if (score >= 80) return "强匹配";
        if (score >= 65) return "较匹配";
        if (score >= 50) return "基本匹配";
        return "弱匹配";
    }

    private static String greetingSourceLabel(String source) {
        if ("ai".equals(source)) return "AI生成";
        if ("local".equals(source)) return "本地证据";
        if ("legacy".equals(source)) return "兼容结果";
        return "历史默认模板";
    }

    private static String joinLimited(List<String> values, int count, int maxChars) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < Math.min(count, values.size()); i++) {
            String value = JobRules.safe(values.get(i)).trim();
            if (value.isBlank()) continue;
            if (value.length() > maxChars) value = value.substring(0, maxChars) + "…";
            if (result.length() > 0) result.append("；");
            result.append(value);
        }
        return result.toString();
    }

    private static String summarizeReasons(List<JobStore.JobRow> rows, int limit) {
        List<String> categories = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (JobStore.JobRow row : rows) {
            if (row.reason.isBlank() || "已投递".equals(row.status)) continue;
            String category = row.reason.trim();
            int separator = category.indexOf('：');
            if (separator <= 0) separator = category.indexOf(':');
            if (separator > 0) category = category.substring(0, separator).trim();
            int index = categories.indexOf(category);
            if (index >= 0) {
                counts.set(index, counts.get(index) + 1);
            } else {
                categories.add(category);
                counts.add(1);
            }
        }
        StringBuilder summary = new StringBuilder();
        for (int shown = 0; shown < Math.max(1, limit); shown++) {
            int maxIndex = -1;
            int maxCount = 0;
            for (int i = 0; i < counts.size(); i++) {
                if (counts.get(i) > maxCount) {
                    maxCount = counts.get(i);
                    maxIndex = i;
                }
            }
            if (maxIndex < 0) break;
            if (summary.length() > 0) summary.append(" · ");
            summary.append(categories.get(maxIndex)).append(" ").append(maxCount);
            counts.set(maxIndex, -1);
        }
        return summary.toString();
    }

    private void exportCsv() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/csv");
        intent.putExtra(Intent.EXTRA_TITLE, "boss-jobs-"
                + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(new Date())
                + ".csv");
        startActivityForResult(intent, CREATE_CSV);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != CREATE_CSV || resultCode != RESULT_OK
                || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IllegalStateException("无法打开导出文件");
            output.write(buildCsv().getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, "CSV 已导出", Toast.LENGTH_LONG).show();
        } catch (Exception error) {
            Toast.makeText(this, "导出失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String buildCsv() {
        StringBuilder csv = new StringBuilder();
        csv.append("平台,账号,来源,搜索关键词,更新时间,状态,岗位,公司,薪资,经验,学历,HR活跃,原因,"
                + "AI匹配度,简历证据,能力缺口,招呼语,招呼来源,AI审计,图片简历\n");
        SimpleDateFormat full = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
        for (JobStore.JobRow row : store.listFiltered(
                filterPlatform, filterStatus, filterSource, filterQuery)) {
            csv.append(csv(row.platform)).append(',')
                    .append(csv(row.accountLabel)).append(',')
                    .append(csv(row.source)).append(',')
                    .append(csv(row.searchKeyword)).append(',')
                    .append(csv(full.format(new Date(row.updatedAt)))).append(',')
                    .append(csv(row.status)).append(',')
                    .append(csv(row.title)).append(',')
                    .append(csv(row.company)).append(',')
                    .append(csv(row.salary)).append(',')
                    .append(csv(row.experience)).append(',')
                    .append(csv(row.degree)).append(',')
                    .append(csv(row.hrActive)).append(',')
                    .append(csv(row.reason)).append(',')
                    .append(row.aiScore).append(',')
                    .append(csv(row.aiEvidence)).append(',')
                    .append(csv(row.aiGaps)).append(',')
                    .append(csv(row.aiGreeting)).append(',')
                    .append(csv(row.aiGreetingSource)).append(',')
                    .append(csv(row.aiAudit)).append(',')
                    .append(csv(row.imageStatus)).append('\n');
        }
        return csv.toString();
    }

    private static String csv(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private static String auditSummary(String raw) {
        if (JobRules.safe(raw).isBlank()) return "";
        try {
            JSONObject root = new JSONObject(raw);
            JSONObject primary = root.optJSONObject("primary");
            if (primary != null) {
                String left = validationSummary("主", primary);
                String right = validationSummary("备", root.optJSONObject("fallback"));
                return (left + (right.isBlank() ? "" : "；" + right)).trim();
            }
            return validationSummary("", root);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String validationSummary(String label, JSONObject audit) {
        if (audit == null || audit.length() == 0) return "";
        StringBuilder summary = new StringBuilder(label);
        if (audit.optBoolean("providerFailure")) summary.append("接口失败");
        JSONObject strict = audit.optJSONObject("strict");
        JSONObject lenient = audit.optJSONObject("lenient");
        String reason = "";
        if (lenient != null && !lenient.optBoolean("accepted")) {
            reason = JobRules.safe(lenient.optString("reason"));
        } else if (strict != null) {
            reason = JobRules.safe(strict.optString("reason"));
        }
        if (reason.isBlank()) {
            reason = JobRules.safe(audit.optString("error"));
        }
        if (!reason.isBlank()) {
            if (summary.length() > 0) summary.append(' ');
            summary.append(reason);
        }
        int length = lenient == null ? strict == null ? 0
                : strict.optInt("length", 0) : lenient.optInt("length", 0);
        if (length > 0) summary.append("（").append(length).append("字）");
        return summary.toString().trim();
    }

    private LinearLayout card() {
        return UiDesign.card(this);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        return UiDesign.text(this, value, size, color, bold);
    }

    private Button compactButton(String value) {
        Button button = UiDesign.secondaryButton(this, value);
        button.setTextSize(14);
        button.setMinHeight(dp(42));
        button.setMinimumHeight(dp(42));
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        return button;
    }

    private int statusColor(String status) {
        if ("已投递".equals(status)) return Color.rgb(0, 105, 92);
        if ("投递失败".equals(status)) return Color.rgb(180, 62, 55);
        if ("结果未知".equals(status)) return Color.rgb(152, 94, 22);
        if ("已过滤".equals(status)) return Color.rgb(145, 92, 33);
        return Color.rgb(53, 89, 118);
    }

    private int statusBackground(String status) {
        if ("已投递".equals(status)) return Color.rgb(225, 244, 239);
        if ("投递失败".equals(status)) return Color.rgb(252, 232, 230);
        if ("结果未知".equals(status)) return Color.rgb(255, 245, 225);
        if ("已过滤".equals(status)) return Color.rgb(250, 240, 220);
        return Color.rgb(230, 239, 247);
    }

    private static int countStatus(List<JobStore.JobRow> rows, String status) {
        int count = 0;
        for (JobStore.JobRow row : rows) {
            if (status.equals(row.status)) count++;
        }
        return count;
    }

    private static int platformIndex(String platform) {
        if (platform == null || platform.isBlank()) return 0;
        for (int i = 0; i < Platform.values().length; i++) {
            if (Platform.values()[i].name().equals(platform)) return i + 1;
        }
        return 0;
    }

    private static int statusIndex(String status) {
        if (status == null || status.isBlank()) return 0;
        String[] statuses = {"已投递", "待处理", "已过滤", "结果未知", "投递失败"};
        for (int i = 0; i < statuses.length; i++) {
            if (statuses[i].equals(status)) return i + 1;
        }
        return 0;
    }

    private LinearLayout.LayoutParams topParams(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topDp);
        return params;
    }

    private LinearLayout.LayoutParams weightParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.setMargins(dp(4), dp(4), dp(4), dp(4));
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

package com.getjobs.mobile;

import android.Manifest;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends ComponentActivity {
    static final String EXTRA_PAGE = "page";
    static final int PRIMARY_ACTION_START = 0;
    static final int PRIMARY_ACTION_ACCESSIBILITY = 1;
    static final int PRIMARY_ACTION_BOSS = 2;
    static final int PRIMARY_ACTION_CONFIG = 3;
    private static final int PICK_RESUME_IMAGE = 3001;
    private static final int PICK_RESUME_TEXT = 3002;
    private static final int REQUEST_NOTIFICATIONS = 3003;
    private static final String[] EXPERIENCE_OPTIONS = {
            "不限", "在校生", "应届生", "1年以内", "1-3年", "3-5年", "5-10年", "10年以上"
    };
    private static final String[] DEGREE_OPTIONS = {
            "不限", "大专", "本科", "硕士", "博士"
    };
    private static final String[] JOB_SOURCE_OPTIONS = {
            "首页推荐", "首页最新", "关键词搜索", "首页推荐后搜索"
    };
    private static final String[] BOSS_JOB_TYPE_OPTIONS = {
            "不限", "实习", "校招"
    };
    private static final String[] BOSS_SALARY_OPTIONS = {
            "不限", "3K以下", "3-5K", "5-10K", "10-20K", "20-50K", "50K以上"
    };
    private static final String[] BOSS_ACTIVE_OPTIONS = {
            "不限", "今日活跃", "3日内活跃", "本周活跃", "本月活跃"
    };
    private static final String[] SCHEDULE_MODE_OPTIONS = {
            "持续运行（对齐网页版）", "按固定间隔", "每天一次"
    };
    private AppSettings settings;
    private JobStore store;
    private RunStatusViewModel runViewModel;
    private TextView statusView;
    private TextView actionHintView;
    private TextView serviceView;
    private TextView stepView;
    private TextView currentStepView;
    private TextView planView;
    private TextView sessionView;
    private TextView quotaView;
    private TextView reasonView;
    private TextView eventView;
    private TextView nextRunView;
    private TextView filterView;
    private TextView historyView;
    private LinearLayout recentContainer;
    private LinearLayout eventContainer;
    private Button primaryActionButton;
    private TextView modeView;
    private Switch latestFirst;
    private Spinner jobSource;
    private TextView sourceHelp;
    private Spinner bossJobType;
    private Spinner bossSalaryBand;
    private Button experienceFilter;
    private Button degreeFilter;
    private Spinner bossActiveFilter;
    private EditText salaryMin;
    private EditText salaryMax;
    private Switch dryRun;
    private Switch notifyEnabled;
    private EditText dailyLimit;
    private EditText hourlyLimit;
    private EditText maxJobs;
    private EditText batchGreetSize;
    private EditText batchRestMin;
    private EditText batchRestMax;
    private EditText direction;
    private Switch strictInternshipConversion;
    private EditText jobBlacklist;
    private EditText companyBlacklist;
    private EditText hrBlacklist;
    private EditText greeting;
    private EditText resume;
    private Switch aiEnabled;
    private Switch allowInsecureAi;
    private EditText aiBase;
    private EditText aiKey;
    private EditText aiModel;
    private EditText aiPrompt;
    private AiWorkbenchPanel primaryWorkbench, fallbackWorkbench;
    private EditText aiFallbackBase;
    private EditText aiFallbackKey;
    private EditText aiFallbackModel;
    private EditText webhookUrl;
    private EditText accountLabel;
    private EditText searchKeywords;
    private EditText searchCity;
    private EditText graduationYear;
    private EditText onsiteCities;
    private Switch scheduleEnabled;
    private Spinner scheduleMode;
    private EditText scheduleInterval;
    private EditText scheduleTime;
    private EditText scheduleWindowStart;
    private EditText scheduleWindowEnd;
    private TextView scheduleNextStatus;
    private Platform selectedPlatform;
    private TextView resumeImageStatus;
    private Switch sendImageResume;
    private boolean formReady;
    private final ScrollView[] pages = new ScrollView[3];
    private final Button[] tabButtons = new Button[3];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new AppSettings(this);
        if (!settings.onboardingCompleted()) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        store = new JobStore(this);
        selectedPlatform = Platform.BOSS;
        settings.setActivePlatform(selectedPlatform);
        if (settings.isRunning() && settings.sessionStartedAt() <= 0L) {
            settings.startSession(System.currentTimeMillis());
        }
        if (settings.scheduleEnabled()) ScheduleManager.scheduleNext(this);
        setContentView(buildContent());
        runViewModel = new ViewModelProvider(this).get(RunStatusViewModel.class);
        runViewModel.snapshot().observe(this, this::renderRunSnapshot);
        showPage(getIntent().getIntExtra(EXTRA_PAGE, 0));
        requestNotificationPermission();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        showPage(intent.getIntExtra(EXTRA_PAGE, 0));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (runViewModel != null) runViewModel.start();
        refreshStatus();
    }

    @Override
    protected void onPause() {
        if (runViewModel != null) runViewModel.stop();
        super.onPause();
    }

    private View buildContent() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiDesign.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));

        TextView title = text("求职新岗助手", 24, UiDesign.TEXT, true);
        root.addView(title);
        TextView subtitle = text(
                "手机独立运行 · BOSS App 最新岗位 · 本地记录与限额",
                13, UiDesign.TEXT_SECONDARY, false);
        subtitle.setPadding(0, dp(4), 0, dp(18));
        root.addView(subtitle);

        LinearLayout statusCard = card();
        statusView = text("正在准备", 22, UiDesign.PRIMARY_DARK, true);
        actionHintView = text("正在检查运行环境", 14, UiDesign.TEXT_SECONDARY, false);
        actionHintView.setPadding(0, dp(6), 0, 0);
        statusCard.addView(statusView);
        statusCard.addView(actionHintView);

        modeView = text("", 12, UiDesign.WARNING, true);
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.addView(modeView, new LinearLayout.LayoutParams(-2, -2));
        statusCard.addView(modeRow, topParams(8));
        currentStepView = text("当前步骤：尚未开始", 14, UiDesign.TEXT, true);
        currentStepView.setPadding(0, dp(8), 0, 0);
        statusCard.addView(currentStepView);
        LinearLayout planRow = new LinearLayout(this);
        planRow.setGravity(Gravity.CENTER_VERTICAL);
        planView = text("当前方案：加载中", 13, UiDesign.TEXT_SECONDARY, false);
        planView.setMaxLines(3);
        planRow.addView(planView, new LinearLayout.LayoutParams(0, -2, 1f));
        Button editPlan = UiDesign.ghostButton(this, "编辑方案");
        editPlan.setOnClickListener(v -> showPlanEditorSheet());
        planRow.addView(editPlan, new LinearLayout.LayoutParams(dp(112), dp(38)));
        statusCard.addView(planRow, topParams(8));
        primaryActionButton = button("开始检查岗位", Color.rgb(0, 150, 112));
        primaryActionButton.setOnClickListener(v -> handlePrimaryAction());
        statusCard.addView(primaryActionButton, topParams(12));

        sessionView = text("本次运行：暂无数据", 13, UiDesign.TEXT, false);
        quotaView = text("额度：加载中", 12, UiDesign.TEXT_SECONDARY, false);
        LinearLayout metrics = UiDesign.softPanel(this);
        metrics.addView(sessionView);
        metrics.addView(quotaView, topParams(6));
        statusCard.addView(metrics, topParams(12));

        eventView = text("最近运行", 16, Color.rgb(27, 50, 49), true);
        eventView.setPadding(0, dp(14), 0, 0);
        statusCard.addView(eventView);
        eventContainer = new LinearLayout(this);
        eventContainer.setOrientation(LinearLayout.VERTICAL);
        statusCard.addView(eventContainer);

        serviceView = text("正在检查运行环境", 13, Color.rgb(67, 85, 84), false);
        stepView = text("当前步骤：尚未开始", 13, Color.rgb(45, 66, 65), false);
        nextRunView = text("调度：未开启", 13, Color.rgb(67, 85, 84), false);
        reasonView = text("筛选原因：暂无", 13, Color.rgb(91, 107, 106), false);
        filterView = text("筛选：加载中", 13, Color.rgb(67, 85, 84), false);
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.addView(serviceView);
        details.addView(stepView, topParams(7));
        details.addView(nextRunView, topParams(7));
        details.addView(reasonView, topParams(7));
        details.addView(filterView, topParams(7));
        View detailsSection = collapsibleSection("运行详情", details, false);
        statusCard.addView(detailsSection, topParams(12));

        historyView = text("最近结果", 16, Color.rgb(27, 50, 49), true);
        historyView.setPadding(0, dp(12), 0, 0);
        statusCard.addView(historyView);
        recentContainer = new LinearLayout(this);
        recentContainer.setOrientation(LinearLayout.VERTICAL);
        statusCard.addView(recentContainer);
        root.addView(statusCard);

        LinearLayout quickActions = new LinearLayout(this);
        quickActions.setOrientation(LinearLayout.HORIZONTAL);
        quickActions.setPadding(0, dp(12), 0, dp(8));
        Button boss = UiDesign.ghostButton(this, "打开 BOSS");
        boss.setOnClickListener(v -> openTargetApp());
        Button access = UiDesign.ghostButton(this, "无障碍设置");
        access.setOnClickListener(v -> openAccessibilitySettings());
        quickActions.addView(boss, weightParams());
        quickActions.addView(access, weightParams());
        root.addView(quickActions);

        LinearLayout platformCard = card();
        Spinner platformSpinner = new Spinner(this);
        String[] labels = {"BOSS直聘（当前支持）"};
        ArrayAdapter<String> platformAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, labels);
        platformAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        platformSpinner.setAdapter(platformAdapter);
        platformSpinner.setSelection(0, false);
        platformSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedPlatform = Platform.BOSS;
                settings.setActivePlatform(selectedPlatform);
                if (!selectedPlatform.implemented && settings.isRunning()) {
                    settings.setRunning(false);
                    settings.setStatus("切换平台后已停止任务；该平台尚未接入");
                }
                if (formReady) loadPlatformForm();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        platformCard.addView(platformSpinner);
        accountLabel = addInput(platformCard, "当前账号档案名",
                settings.accountLabel(selectedPlatform), false, 1);
        Button switchAccount = button("切换/加载账号配置", Color.rgb(45, 99, 122));
        switchAccount.setOnClickListener(v -> switchAccountProfile());
        platformCard.addView(switchAccount, topParams(6));
        platformCard.addView(text(
                "切换前先保存当前账号；新账号首次使用会加载默认规则。",
                13, Color.rgb(91, 107, 106), false), topParams(6));
        scheduleEnabled = new Switch(this);
        scheduleEnabled.setText("启用自动定时任务");
        scheduleEnabled.setChecked(settings.scheduleEnabled());
        platformCard.addView(scheduleEnabled, topParams(8));
        scheduleMode = addOptionSpinner(platformCard, "启动方式",
                SCHEDULE_MODE_OPTIONS,
                scheduleModeLabel(settings.scheduleMode()));
        scheduleInterval = addInput(platformCard, "固定间隔（分钟，10-1440）",
                String.valueOf(settings.scheduleIntervalMinutes()), false, 1);
        scheduleTime = addInput(platformCard, "每日启动时间（HH:mm）",
                settings.scheduleTime(), false, 1);
        scheduleWindowStart = addInput(platformCard, "固定间隔运行开始时间（HH:mm）",
                settings.scheduleWindowStart(), false, 1);
        scheduleWindowEnd = addInput(platformCard, "固定间隔运行结束时间（HH:mm）",
                settings.scheduleWindowEnd(), false, 1);
        Button exactAlarm = button("允许精确闹钟", Color.rgb(45, 99, 122));
        exactAlarm.setOnClickListener(v -> openExactAlarmSettings());
        platformCard.addView(exactAlarm, topParams(6));
        scheduleNextStatus = text("定时启动：未安排", 13,
                Color.rgb(91, 107, 106), false);
        platformCard.addView(scheduleNextStatus, topParams(6));
        platformCard.addView(text(
                "当前只有 BOSS 模块具备手机自动化闭环。其他平台会在完成页面校准后开放。",
                13, Color.rgb(91, 107, 106), false), topParams(8));
        platformCard.addView(text(
                "持续运行时会保持屏幕常亮，避免自动锁屏导致点击中断；建议连接电源。",
                13, Color.rgb(133, 86, 35), false), topParams(6));
        View platformSection = collapsibleSection("平台与自动任务", platformCard, false);
        platformSection.setTag("config");
        root.addView(platformSection, topParams(10));

        LinearLayout filters = card();
        jobSource = addOptionSpinner(filters, "岗位来源",
                JOB_SOURCE_OPTIONS, settings.jobSource(selectedPlatform).label);
        jobSource.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateSourceFields();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        sourceHelp = text("", 13, Color.rgb(91, 107, 106), false);
        filters.addView(sourceHelp, topParams(6));
        searchKeywords = addInput(filters, "自动搜索关键词（逗号或换行分隔，每轮轮换）",
                settings.searchKeywords(selectedPlatform), false, 2);
        searchCity = addInput(filters, "目标城市队列（留空或填全国则不干预，可逗号/换行分隔）",
                settings.searchCity(selectedPlatform), false, 1);
        graduationYear = addInput(filters, "毕业年份（用于硬性届别校验）",
                String.valueOf(settings.graduationYear(selectedPlatform)), false, 1);
        onsiteCities = addInput(filters, "可接受线下面试城市（逗号分隔，全国搜索不等于全国投递）",
                settings.onsiteCities(selectedPlatform), false, 2);
        latestFirst = new Switch(this);
        latestFirst.setText("关键词搜索结果使用“最新优先”");
        latestFirst.setTextSize(16);
        latestFirst.setChecked(settings.latestFirst(selectedPlatform));
        filters.addView(latestFirst, topParams(8));
        filters.addView(text(
                "以下筛选会原样同步到 BOSS，并核对实际筛选数量。",
                13, Color.rgb(91, 107, 106), false), topParams(6));
        bossJobType = addOptionSpinner(filters, "BOSS 职位类型",
                BOSS_JOB_TYPE_OPTIONS, settings.bossJobType(selectedPlatform));
        bossSalaryBand = addOptionSpinner(filters, "BOSS 薪资档位",
                BOSS_SALARY_OPTIONS, settings.bossSalaryBand(selectedPlatform));
        LinearLayout salaryRow = new LinearLayout(this);
        salaryRow.setOrientation(LinearLayout.HORIZONTAL);
        salaryRow.setGravity(Gravity.CENTER_VERTICAL);
        salaryMin = smallInput("校招最低 K", String.valueOf(settings.salaryMin()));
        salaryMax = smallInput("校招最高 K", String.valueOf(settings.salaryMax()));
        salaryRow.addView(text("校招最低 K", 14, Color.rgb(45, 66, 65), true));
        salaryRow.addView(salaryMin, weightParams());
        salaryRow.addView(text("校招最高 K", 14, Color.rgb(45, 66, 65), true));
        salaryRow.addView(salaryMax, weightParams());
        filters.addView(salaryRow, topParams(6));
        experienceFilter = addMultiSelectButton(filters, "工作经验",
                EXPERIENCE_OPTIONS, settings.experienceFilters(selectedPlatform));
        degreeFilter = addMultiSelectButton(filters, "学历要求",
                DEGREE_OPTIONS, settings.degreeFilters(selectedPlatform));
        bossActiveFilter = addOptionSpinner(filters, "BOSS 活跃度",
                BOSS_ACTIVE_OPTIONS, settings.bossActiveFilter(selectedPlatform));
        filters.addView(text(
                "多个关键词会在持续任务的不同轮次自动轮换。"
                        + "首页推荐使用推荐筛选，关键词搜索使用搜索结果筛选；"
                        + "BOSS 搜索不提供活跃度筛选时，由详情页本地校验。"
                        + "BOSS 没有自定义薪资档时，由项目按校招 8-15K、实习日薪不低于200元复核。",
                13, Color.rgb(91, 107, 106), false), topParams(8));
        View filterSection = collapsibleSection("搜索与筛选（高级）", filters, false);
        filterSection.setTag("config");
        root.addView(filterSection, topParams(10));
        updateSourceFields();

        LinearLayout guide = card();
        guide.addView(text("使用顺序", 18, Color.rgb(28, 49, 48), true));
        guide.addView(text(
                "1. 选择首页推荐、关键词搜索或两者都扫，并配置原生筛选。\n"
                        + "2. 回到本页点击“开始投递”，助手会自动切回 BOSS。\n"
                        + "3. 助手按筛选条件检查岗位，从列表当前优先位置开始处理。\n"
                        + "4. 遇到验证码、登录失效或未知页面会自动停止。\n"
                        + "5. 第一版建议先小批量运行，并检查实际投递结果。",
                14, Color.rgb(60, 79, 78), false));
        View guideSection = collapsibleSection("使用说明", guide, false);
        guideSection.setTag("config");
        root.addView(guideSection, topParams(10));

        LinearLayout rules = card();
        direction = addInput(rules, "目标方向", settings.targetDirection(), false, 3);
        strictInternshipConversion = new Switch(this);
        strictInternshipConversion.setText("严格模式：实习未写转正则本地过滤");
        strictInternshipConversion.setTextSize(16);
        strictInternshipConversion.setChecked(settings.strictInternshipConversion());
        rules.addView(strictInternshipConversion, topParams(6));
        rules.addView(text(
                "关闭时，未写明转正的实习岗仍会交给 AI 判断；开启后直接在本地过滤。",
                13, Color.rgb(91, 107, 106), false), topParams(4));
        jobBlacklist = addInput(rules, "岗位黑名单关键词",
                settings.jobBlacklistRaw(), false, 2);
        companyBlacklist = addInput(rules, "公司黑名单",
                settings.companyBlacklistRaw(), false, 2);
        hrBlacklist = addInput(rules, "招聘者黑名单",
                settings.hrBlacklistRaw(), false, 2);
        greeting = addInput(rules, "AI 语气参考（可选，不直接发送）",
                settings.defaultGreeting(), false, 3);
        resume = addInput(rules, "供 AI 使用的简历（PDF/DOCX/TXT/Markdown/HTML 导入）",
                settings.resumeText(), false, 5);
        Button importResumeText = button("导入简历文件（PDF/DOCX/TXT/Markdown/HTML）",
                Color.rgb(45, 99, 122));
        importResumeText.setOnClickListener(v -> pickResumeText());
        rules.addView(importResumeText, topParams(6));
        rules.addView(text(
                "支持 PDF 文字层、DOCX、TXT、Markdown 和 HTML；扫描版 PDF 或旧版 .doc 需先转换。",
                13, Color.rgb(91, 107, 106), false), topParams(5));
        resumeImageStatus = text("图片简历：未选择", 13,
                Color.rgb(91, 107, 106), false);
        rules.addView(resumeImageStatus, topParams(10));
        Button pickImage = button("选择图片简历", Color.rgb(45, 99, 122));
        pickImage.setOnClickListener(v -> pickResumeImage());
        rules.addView(pickImage, topParams(6));
        sendImageResume = new Switch(this);
        sendImageResume.setText("沟通后自动发送图片简历");
        sendImageResume.setChecked(settings.sendImageResume());
        rules.addView(sendImageResume, topParams(6));
        View rulesSection = collapsibleSection("求职规则", rules, false);
        rulesSection.setTag("config");
        root.addView(rulesSection, topParams(10));

        LinearLayout limits = card();
        dryRun = new Switch(this);
        dryRun.setText("只检查，不点击“立即沟通”");
        dryRun.setTextSize(16);
        dryRun.setChecked(settings.dryRun());
        limits.addView(dryRun);
        LinearLayout limitRow = new LinearLayout(this);
        limitRow.setOrientation(LinearLayout.HORIZONTAL);
        dailyLimit = smallInput("每日", String.valueOf(settings.dailyLimit()));
        hourlyLimit = smallInput("每小时", String.valueOf(settings.hourlyLimit()));
        maxJobs = smallInput("每批上限", String.valueOf(settings.maxJobsPerRun()));
        limitRow.addView(dailyLimit, weightParams());
        limitRow.addView(hourlyLimit, weightParams());
        limitRow.addView(maxJobs, weightParams());
        limits.addView(limitRow);
        LinearLayout batchRow = new LinearLayout(this);
        batchRow.setOrientation(LinearLayout.HORIZONTAL);
        batchGreetSize = smallInput("批次岗位数", String.valueOf(settings.batchGreetSize()));
        batchRestMin = smallInput("最短休息秒", String.valueOf(settings.batchRestMinSeconds()));
        batchRestMax = smallInput("最长休息秒", String.valueOf(settings.batchRestMaxSeconds()));
        batchRow.addView(batchGreetSize, weightParams());
        batchRow.addView(batchRestMin, weightParams());
        batchRow.addView(batchRestMax, weightParams());
        limits.addView(batchRow, topParams(6));
        limits.addView(text(
                "持续模式达到每批上限后休息，固定间隔/每日模式则结束本轮。"
                        + "达到每日或每小时上限后按当前模式等待或停止。"
                        + "每两个岗位之间会等待，页面异常不会无限点击。",
                13, Color.rgb(91, 107, 106), false), topParams(8));
        View limitsSection = collapsibleSection("节奏与限额", limits, false);
        limitsSection.setTag("config");
        root.addView(limitsSection, topParams(10));

        LinearLayout aiCard = card();
        aiCard.addView(text("肥鱼白饭店 API · 作者运营，非必选\n"
                + "提供 AI 模型 API 接入，可前往肥鱼白饭店注册账号、查看可用模型及价格，并创建自己的 API Key。",
                13, Color.rgb(91, 107, 106), false));
        for (String label : new String[]{"访问肥鱼白饭店", "注册并获取 API Key"}) {
            Button site = button(label, Color.rgb(45, 99, 122));
            site.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://api.chatnest.top"))));
            aiCard.addView(site, topParams(6));
        }

        aiEnabled = new Switch(this);
        aiEnabled.setText("启用 AI 初筛与个性化招呼");
        aiEnabled.setTextSize(16);
        aiEnabled.setChecked(settings.aiEnabled());
        aiCard.addView(aiEnabled);
        aiBase = addInput(aiCard, "OpenAI 兼容 Base URL（默认 HTTPS，HTTP 需开启下方开关）",
                settings.apiBase(), false, 1);
        allowInsecureAi = new Switch(this);
        allowInsecureAi.setText("允许不安全 HTTP（仅可信局域网/本地代理）");
        allowInsecureAi.setTextSize(16);
        allowInsecureAi.setChecked(settings.allowInsecureAi());
        aiCard.addView(allowInsecureAi, topParams(6));
        aiKey = addInput(aiCard, "API Key（仅保存在本机）", settings.apiKey(), true, 1);
        aiModel = addInput(aiCard, "模型名称", settings.apiModel(), false, 1);
        aiPrompt = addInput(aiCard,
                "AI 提示词（可选，5 个 %s：简历、关键词、岗位名、JD、语气参考）",
                settings.aiPrompt(), false, 6);
        aiFallbackBase = addInput(aiCard, "备用 Base URL（可选）",
                settings.fallbackApiBase(), false, 1);
        aiFallbackKey = addInput(aiCard, "备用 API Key（可选）",
                settings.fallbackApiKey(), true, 1);
        aiFallbackModel = addInput(aiCard, "备用模型名称（可选）",
                settings.fallbackApiModel(), false, 1);
        EditText previewTitle = addInput(aiCard, "预览岗位名（仅样本，不投递）", "", false, 1);
        EditText previewCompany = addInput(aiCard, "预览公司样本", "", false, 1);
        EditText previewSalary = addInput(aiCard, "预览薪资样本", "", false, 1);
        EditText previewJd = addInput(aiCard, "预览岗位描述样本（不会打开 BOSS）", "", false, 4);
        java.util.function.Supplier<java.util.Map<String,String>> previewForm = () -> {
            java.util.Map<String,String> values = new java.util.HashMap<>();
            values.put("resume", resume.getText().toString()); values.put("prompt", aiPrompt.getText().toString());
            values.put("reference", greeting.getText().toString()); values.put("keyword",searchKeywords.getText().toString());
            values.put("direction",direction.getText().toString()); values.put("title",previewTitle.getText().toString());
            values.put("company",previewCompany.getText().toString()); values.put("salary",previewSalary.getText().toString());
            values.put("jd",previewJd.getText().toString()); return values;
        };
        EditText[] previewInputs = {resume,aiPrompt,greeting,searchKeywords,direction,previewTitle,previewCompany,previewSalary,previewJd};
        primaryWorkbench = new AiWorkbenchPanel(this, aiCard, "主", aiBase,aiKey,aiModel,
                previewForm, () -> allowInsecureAi.isChecked(), previewInputs);
        fallbackWorkbench = new AiWorkbenchPanel(this, aiCard, "备用", aiFallbackBase,aiFallbackKey,aiFallbackModel,
                previewForm, () -> allowInsecureAi.isChecked(), previewInputs);
        aiCard.addView(text(
                "AI 先提取 JD 要求与简历原文证据，再基于证据生成 45-70 字招呼语。"
                        + "未通过证据校验的岗位会记入待处理，不会回退固定模板。"
                        + "默认拒绝 HTTP；只有开启上方开关后才允许 HTTP 明文传输。",
                13, Color.rgb(91, 107, 106), false), topParams(8));
        View aiSection = collapsibleSection("AI 筛选与招呼（可选）", aiCard, false);
        aiSection.setTag("mine");
        root.addView(aiSection, topParams(10));

        LinearLayout notifyCard = card();
        notifyEnabled = new Switch(this);
        notifyEnabled.setText("启用企业微信通知");
        notifyEnabled.setTextSize(16);
        notifyEnabled.setChecked(settings.notifyEnabled());
        notifyCard.addView(notifyEnabled);
        webhookUrl = addInput(notifyCard, "企业微信机器人 Webhook",
                settings.webhookUrl(), false, 1);
        Button testNotify = button("发送测试通知", Color.rgb(45, 99, 122));
        testNotify.setOnClickListener(v -> {
            saveSettings();
            WeChatNotifier.sendAsync(this, "求职助手测试通知",
                    "如果你看到这条消息，通知配置已生效。");
        });
        notifyCard.addView(testNotify, topParams(8));
        notifyCard.addView(text(
                "只通知任务开始、停止和异常；不会发送 Cookie、API Key 或简历全文。",
                13, Color.rgb(91, 107, 106), false), topParams(8));
        View notifySection = collapsibleSection("任务通知", notifyCard, false);
        notifySection.setTag("mine");
        root.addView(notifySection, topParams(10));

        Button save = button("保存全部设置", Color.rgb(44, 99, 96));
        save.setTag("config");
        save.setOnClickListener(v -> saveSettings());
        root.addView(save, topParams(16));

        TextView footer = text(
                "仅在用户已登录的 BOSS App 中操作。验证码、人脸识别和安全校验必须由用户本人完成。",
                12, Color.rgb(114, 128, 127), false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(20), 0, 0);
        footer.setTag("mine");
        root.addView(footer);
        formReady = true;
        loadPlatformForm();
        return buildTabbedShell(root);
    }

    private void loadPlatformForm() {
        if (selectedPlatform == null) return;
        direction.setText(settings.targetDirection(selectedPlatform));
        salaryMin.setText(String.valueOf(settings.salaryMin(selectedPlatform)));
        salaryMax.setText(String.valueOf(settings.salaryMax(selectedPlatform)));
        strictInternshipConversion.setChecked(settings.strictInternshipConversion());
        jobBlacklist.setText(settings.jobBlacklistRaw(selectedPlatform));
        companyBlacklist.setText(settings.companyBlacklistRaw(selectedPlatform));
        hrBlacklist.setText(settings.hrBlacklistRaw(selectedPlatform));
        greeting.setText(settings.defaultGreeting(selectedPlatform));
        resume.setText(settings.resumeText(selectedPlatform));
        sendImageResume.setChecked(settings.sendImageResume());
        dailyLimit.setText(String.valueOf(settings.dailyLimit(selectedPlatform)));
        hourlyLimit.setText(String.valueOf(settings.hourlyLimit(selectedPlatform)));
        maxJobs.setText(String.valueOf(settings.maxJobsPerRun(selectedPlatform)));
        batchGreetSize.setText(String.valueOf(settings.batchGreetSize(selectedPlatform)));
        batchRestMin.setText(String.valueOf(settings.batchRestMinSeconds(selectedPlatform)));
        batchRestMax.setText(String.valueOf(settings.batchRestMaxSeconds(selectedPlatform)));
        dryRun.setChecked(settings.dryRun(selectedPlatform));
        accountLabel.setText(settings.accountLabel(selectedPlatform));
        scheduleEnabled.setChecked(settings.scheduleEnabled());
        scheduleMode.setSelection(indexOf(SCHEDULE_MODE_OPTIONS,
                scheduleModeLabel(settings.scheduleMode())), false);
        scheduleInterval.setText(String.valueOf(settings.scheduleIntervalMinutes()));
        scheduleTime.setText(settings.scheduleTime());
        scheduleWindowStart.setText(settings.scheduleWindowStart());
        scheduleWindowEnd.setText(settings.scheduleWindowEnd());
        searchKeywords.setText(settings.searchKeywords(selectedPlatform));
        searchCity.setText(settings.searchCity(selectedPlatform));
        graduationYear.setText(String.valueOf(settings.graduationYear(selectedPlatform)));
        onsiteCities.setText(settings.onsiteCities(selectedPlatform));
        latestFirst.setChecked(settings.latestFirst(selectedPlatform));
        jobSource.setSelection(indexOf(JOB_SOURCE_OPTIONS,
                settings.jobSource(selectedPlatform).label), false);
        bossJobType.setSelection(indexOf(BOSS_JOB_TYPE_OPTIONS,
                settings.bossJobType(selectedPlatform)), false);
        bossSalaryBand.setSelection(indexOf(BOSS_SALARY_OPTIONS,
                settings.bossSalaryBand(selectedPlatform)), false);
        experienceFilter.setText(selectedSummary(settings.experienceFilters(selectedPlatform)));
        experienceFilter.setTag(settings.experienceFilters(selectedPlatform));
        degreeFilter.setText(selectedSummary(settings.degreeFilters(selectedPlatform)));
        degreeFilter.setTag(settings.degreeFilters(selectedPlatform));
        bossActiveFilter.setSelection(indexOf(BOSS_ACTIVE_OPTIONS,
                settings.bossActiveFilter(selectedPlatform)), false);
        refreshResumeImageStatus();
        refreshFilterSummary();
    }

    private void switchAccountProfile() {
        String label = accountLabel.getText().toString().trim();
        if (label.isEmpty()) {
            Toast.makeText(this, "账号档案名不能为空", Toast.LENGTH_SHORT).show();
            return;
        }
        settings.setAccountLabel(selectedPlatform, label);
        loadPlatformForm();
        refreshStatus();
        Toast.makeText(this, "已加载账号配置：" + label, Toast.LENGTH_SHORT).show();
    }

    private void pickResumeImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, PICK_RESUME_IMAGE);
    }

    private void pickResumeText() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, ResumeImporter.MIME_TYPES);
        startActivityForResult(intent, PICK_RESUME_TEXT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == PICK_RESUME_TEXT) {
            importResumeText(uri);
            return;
        }
        if (requestCode != PICK_RESUME_IMAGE) return;
        String mime = getContentResolver().getType(uri);
        String extension = "jpg";
        if ("image/png".equals(mime)) extension = "png";
        else if ("image/webp".equals(mime)) extension = "webp";
        File target = new File(getFilesDir(), "resume-image." + extension);
        try (InputStream input = getContentResolver().openInputStream(uri);
             FileOutputStream output = new FileOutputStream(target)) {
            if (input == null) throw new IllegalStateException("无法读取图片");
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) output.write(buffer, 0, read);
            settings.setResumeImagePath(target.getAbsolutePath());
            refreshResumeImageStatus();
            Toast.makeText(this, "图片简历已保存到本机", Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            Toast.makeText(this, "保存图片简历失败：" + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void importResumeText(Uri uri) {
        Toast.makeText(this, "正在解析简历，请稍候", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            ResumeImporter.Result result = ResumeImporter.importUri(this, uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!result.success) {
                    Toast.makeText(this, result.error, Toast.LENGTH_LONG).show();
                    return;
                }
                resume.setText(result.text);
                String message = result.displayName + " 已导入，共 " + result.text.length() + " 字";
                if (!result.warning.isBlank()) message += "；" + result.warning;
                message += "。请点击保存。";
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            });
        }, "resume-import").start();
    }

    private void refreshResumeImageStatus() {
        if (resumeImageStatus == null) return;
        File file = new File(settings.resumeImagePath());
        if (file.isFile()) {
            resumeImageStatus.setText(String.format(Locale.CHINA,
                    "图片简历：%s（%d KB）", file.getName(),
                    Math.max(1, file.length() / 1024)));
        } else {
            resumeImageStatus.setText("图片简历：未选择");
        }
    }

    private void requestStartAssistant() {
        String issue = setupIssue();
        if (!issue.isBlank()) {
            Toast.makeText(this, issue, Toast.LENGTH_LONG).show();
            handlePrimaryAction();
            return;
        }
        if (settings.scheduleEnabled()) {
            startAssistant();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("选择运行方式")
                .setItems(new String[]{"只运行一轮", "持续运行并自动休息", "按当前计划运行"},
                        (dialog, which) -> {
                            if (which == 0) {
                                scheduleEnabled.setChecked(false);
                            } else if (which == 1) {
                                scheduleEnabled.setChecked(true);
                                scheduleMode.setSelection(0, false);
                            } else {
                                scheduleEnabled.setChecked(true);
                            }
                            startAssistant();
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void startAssistant() {
        if (settings.isRunning()) {
            Toast.makeText(this, "任务已经在运行", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!selectedPlatform.implemented) {
            Toast.makeText(this, selectedPlatform.displayName
                    + "模块尚未完成，当前只能启动 BOSS", Toast.LENGTH_LONG).show();
            return;
        }
        if (!isAccessibilityEnabled()) {
            Toast.makeText(this, "请先开启无障碍服务", Toast.LENGTH_LONG).show();
            openAccessibilitySettings();
            return;
        }
        String sourceLabel = spinnerValue(jobSource);
        boolean usesSearch = "关键词搜索".equals(sourceLabel)
                || "首页推荐后搜索".equals(sourceLabel);
        if (usesSearch && searchKeywords.getText().toString().trim().isEmpty()) {
            Toast.makeText(this, "关键词搜索模式必须填写搜索关键词",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (!saveSettings()) return;
        settings.setLatestApplied(false);
        settings.startSession(System.currentTimeMillis());
        settings.setRunning(true);
        settings.setStatus("正在启动，等待 BOSS 页面");
        settings.setStep("切换到 BOSS 岗位列表");
        openTargetApp();
        WeChatNotifier.sendAsync(this, "求职助手已启动",
                "平台：" + selectedPlatform.displayName + "\n账号："
                        + settings.accountLabel(selectedPlatform) + "\n模式："
                        + (settings.dryRun() ? "只检查" : "实际沟通"));
        Toast.makeText(this,
                "已开始，助手会自动打开 BOSS 并持续运行；无需手动切页",
                Toast.LENGTH_LONG).show();
        refreshStatus();
    }

    private void stopAssistant() {
        settings.setRunning(false);
        settings.setStatus("已停止");
        settings.setStep("用户手动停止");
        if (ScheduleManager.MODE_CONTINUOUS.equals(settings.scheduleMode())
                && settings.scheduleEnabled()) {
            settings.setScheduleEnabled(false);
            ScheduleManager.cancel(this);
            scheduleEnabled.setChecked(false);
        } else if (settings.scheduleEnabled()) {
            ScheduleManager.scheduleNext(this);
        }
        refreshStatus();
        WeChatNotifier.sendAsync(this, "求职助手已停止", "用户手动停止任务");
        Toast.makeText(this, "投递任务已停止", Toast.LENGTH_SHORT).show();
    }

    private boolean saveSettings() {
        if (primaryWorkbench != null && (!primaryWorkbench.keyIsConfirmed() || !fallbackWorkbench.keyIsConfirmed())) {
            Toast.makeText(this, "请先确认主、备用 Key 分别对应当前服务地址；未保存任何设置。", Toast.LENGTH_LONG).show();
            return false;
        }

        try {
            settings.setSalaryRange(
                    Integer.parseInt(salaryMin.getText().toString().trim()),
                    Integer.parseInt(salaryMax.getText().toString().trim()));
            settings.setLimits(
                    Integer.parseInt(dailyLimit.getText().toString().trim()),
                    Integer.parseInt(hourlyLimit.getText().toString().trim()),
                    Integer.parseInt(maxJobs.getText().toString().trim()));
            settings.setGraduationYear(selectedPlatform,
                    Integer.parseInt(graduationYear.getText().toString().trim()));
            settings.setBatchPacing(
                    Integer.parseInt(batchGreetSize.getText().toString().trim()),
                    Integer.parseInt(batchRestMin.getText().toString().trim()),
                    Integer.parseInt(batchRestMax.getText().toString().trim()));
            settings.setAccountLabel(selectedPlatform,
                    accountLabel.getText().toString());
            boolean scheduleOn = scheduleEnabled.isChecked();
            int scheduleModePosition = Math.max(0,
                    Math.min(2, scheduleMode.getSelectedItemPosition()));
            boolean continuousMode = scheduleModePosition == 0;
            boolean dailyMode = scheduleModePosition == 2;
            if (scheduleOn && dailyMode
                    && !ScheduleManager.isValid(scheduleTime.getText().toString())) {
                Toast.makeText(this, "每日启动时间必须是 HH:mm",
                        Toast.LENGTH_LONG).show();
                return false;
            }
            if (scheduleOn && !continuousMode && !dailyMode
                    && !ScheduleManager.isValidInterval(
                    scheduleInterval.getText().toString())) {
                Toast.makeText(this, "固定间隔必须是 10-1440 分钟",
                        Toast.LENGTH_LONG).show();
                return false;
            }
            if (scheduleOn && !continuousMode && !dailyMode
                    && (!ScheduleManager.isValid(scheduleWindowStart.getText().toString())
                    || !ScheduleManager.isValid(scheduleWindowEnd.getText().toString()))) {
                Toast.makeText(this, "运行时间必须是 HH:mm", Toast.LENGTH_LONG).show();
                return false;
            }
            settings.setScheduleMode(continuousMode ? ScheduleManager.MODE_CONTINUOUS
                    : dailyMode ? ScheduleManager.MODE_DAILY : ScheduleManager.MODE_INTERVAL);
            settings.setScheduleIntervalMinutes(
                    Integer.parseInt(scheduleInterval.getText().toString().trim()));
            settings.setScheduleTime(
                    ScheduleManager.normalize(scheduleTime.getText().toString()));
            settings.setScheduleWindowStart(
                    ScheduleManager.normalize(scheduleWindowStart.getText().toString()));
            settings.setScheduleWindowEnd(
                    ScheduleManager.normalize(scheduleWindowEnd.getText().toString()));
            ScheduleManager.apply(this, scheduleOn);
            settings.setSearchKeywords(selectedPlatform,
                    searchKeywords.getText().toString());
            settings.setSearchCity(selectedPlatform,
                    searchCity.getText().toString());
            settings.setOnsiteCities(selectedPlatform,
                    onsiteCities.getText().toString());
            settings.setLatestFirst(selectedPlatform, latestFirst.isChecked());
            int sourcePosition = Math.max(0, jobSource.getSelectedItemPosition());
            settings.setJobSource(selectedPlatform,
                    JobSource.values()[Math.min(sourcePosition, JobSource.values().length - 1)]);
            settings.setApplyNativeFilters(selectedPlatform, true);
            settings.setBossJobType(selectedPlatform, spinnerValue(bossJobType));
            settings.setBossSalaryBand(selectedPlatform, spinnerValue(bossSalaryBand));
            settings.setExperienceFilters(selectedPlatform, (List<String>) experienceFilter.getTag());
            settings.setDegreeFilters(selectedPlatform, (List<String>) degreeFilter.getTag());
            settings.setBossActiveFilter(selectedPlatform, spinnerValue(bossActiveFilter));
            settings.setTargetDirection(direction.getText().toString());
            settings.setStrictInternshipConversion(
                    strictInternshipConversion.isChecked());
            settings.setJobBlacklistRaw(jobBlacklist.getText().toString());
            settings.setCompanyBlacklistRaw(companyBlacklist.getText().toString());
            settings.setHrBlacklistRaw(hrBlacklist.getText().toString());
            settings.setDefaultGreeting(greeting.getText().toString());
            settings.setResumeText(resume.getText().toString());
            settings.setSendImageResume(sendImageResume.isChecked());
            settings.setAiEnabled(aiEnabled.isChecked());
            settings.setAllowInsecureAi(allowInsecureAi.isChecked());
            settings.setDryRun(dryRun.isChecked());
            settings.setNotifyEnabled(notifyEnabled.isChecked());
            settings.setWebhookUrl(webhookUrl.getText().toString());
            settings.setAiConfig(aiBase.getText().toString(),
                    aiKey.getText().toString(), aiModel.getText().toString(),
                    aiFallbackBase.getText().toString(),
                    aiFallbackKey.getText().toString(),
                    aiFallbackModel.getText().toString());
            settings.setAiPrompt(aiPrompt.getText().toString());
            Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
            refreshStatus();
            return true;
        } catch (NumberFormatException error) {
            Toast.makeText(this, "薪资、毕业年份和限额必须是数字", Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void refreshStatus() {
        if (statusView == null) return;
        boolean running = settings.isRunning();
        String rawStatus = settings.status();
        String setupIssue = setupIssue();
        boolean hasFailure = containsFailure(rawStatus);

        if (running) {
            statusView.setText(settings.dryRun(selectedPlatform)
                    ? "正在自动检查" : "正在自动投递");
            statusView.setTextColor(UiDesign.PRIMARY_DARK);
            setActionHint("保持 BOSS 在前台；可从通知栏媒体控制一键停止。",
                    UiDesign.TEXT_SECONDARY);
        } else if (!setupIssue.isBlank()) {
            statusView.setText("需要处理");
            statusView.setTextColor(UiDesign.WARNING);
            setActionHint(setupIssue, UiDesign.WARNING);
        } else if (hasFailure) {
            statusView.setText("上次运行未完成");
            statusView.setTextColor(UiDesign.DANGER);
            setActionHint(rawStatus, UiDesign.DANGER);
        } else {
            statusView.setText("可以开始");
            statusView.setTextColor(UiDesign.PRIMARY_DARK);
            setActionHint(settings.dryRun(selectedPlatform)
                            ? "建议先以只检查模式运行一轮，确认筛选结果后再实际沟通。"
                            : "当前为实际沟通模式，开始后会向 HR 发送招呼语。",
                    settings.dryRun(selectedPlatform)
                            ? UiDesign.TEXT_SECONDARY : UiDesign.WARNING);
        }

        serviceView.setText("平台：" + settings.activePlatform().displayName
                + " · 无障碍：" + (isAccessibilityEnabled() ? "已开启" : "未开启")
                + " · 账号：" + settings.accountLabel(settings.activePlatform())
                + " · " + (settings.dryRun(settings.activePlatform()) ? "只检查" : "实际沟通")
                + " · 来源：" + activeSourceSummary());
        String currentStep = settings.step();
        stepView.setText("当前步骤：" + currentStep);
        if (currentStepView != null) {
            currentStepView.setText("当前步骤：" + currentStep);
            currentStepView.setTextColor(running ? UiDesign.PRIMARY_DARK : UiDesign.TEXT);
        }
        if (planView != null) planView.setText(activePlanSummary());
        refreshScheduleStatus();
        refreshFilterSummary();

        if (primaryActionButton != null) {
            primaryActionButton.setText(running ? "停止任务"
                    : setupIssue.isBlank()
                    ? (settings.dryRun(selectedPlatform) ? "开始检查岗位" : "开始自动投递")
                    : setupIssue.contains("无障碍") ? "开启无障碍"
                    : setupIssue.contains("BOSS") ? "打开 BOSS" : "检查配置");
            primaryActionButton.setBackground(UiDesign.rounded(
                    running ? UiDesign.DANGER : UiDesign.PRIMARY, dp(12)));
        }
        if (modeView != null) {
            boolean dryRun = settings.dryRun(selectedPlatform);
            modeView.setText(dryRun
                    ? "只检查模式 · 不会发送消息"
                    : "实际沟通模式 · 会发送招呼语");
            modeView.setTextColor(dryRun ? UiDesign.PRIMARY_DARK : UiDesign.WARNING);
            modeView.setPadding(dp(10), dp(5), dp(10), dp(5));
            modeView.setBackground(UiDesign.rounded(
                    dryRun ? UiDesign.PRIMARY_SOFT : UiDesign.WARNING_SOFT, dp(99)));
        }
        if (runViewModel != null) runViewModel.refreshNow();
    }

    private void setActionHint(String value, int color) {
        if (actionHintView == null) return;
        actionHintView.setText(value);
        actionHintView.setTextColor(color);
    }

    private String setupIssue() {
        if (!isBossInstalled()) return "尚未安装 BOSS 直聘，请先安装后再运行";
        if (!isAccessibilityEnabled()) return "无障碍服务未开启，助手无法读取 BOSS 页面";
        if (settings.aiEnabled()) {
            if (!settings.aiConfigurationComplete()) {
                return "AI 已开启，但 Base URL、API Key 或模型名称不完整";
            }
            String base = settings.apiBase();
            if (!base.startsWith("https://") && !settings.allowInsecureAi()) {
                return "AI 接口当前不是 HTTPS。请修改地址，或仅在可信环境下允许 HTTP";
            }
            if (settings.resumeText(selectedPlatform).isBlank()) {
                return "AI 已开启，但尚未导入简历。请导入简历或关闭 AI";
            }
        }
        return "";
    }

    private boolean isBossInstalled() {
        try {
            getPackageManager().getPackageInfo(Platform.BOSS.packageName, 0);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_NOTIFICATIONS);
    }

    private void handlePrimaryAction() {
        if (settings.isRunning()) {
            stopAssistant();
            return;
        }
        String issue = setupIssue();
        if (!issue.isBlank()) {
            switch (primaryActionForIssue(issue)) {
                case PRIMARY_ACTION_ACCESSIBILITY:
                    openAccessibilitySettings();
                    break;
                case PRIMARY_ACTION_BOSS:
                    openTargetApp();
                    break;
                default:
                    showPage(2);
                    Toast.makeText(this, issue, Toast.LENGTH_LONG).show();
            }
            return;
        }
        requestStartAssistant();
    }

    static int primaryActionForIssue(String issue) {
        String value = issue == null ? "" : issue;
        if (value.isBlank()) return PRIMARY_ACTION_START;
        if (value.contains("无障碍")) return PRIMARY_ACTION_ACCESSIBILITY;
        if (value.contains("BOSS")) return PRIMARY_ACTION_BOSS;
        return PRIMARY_ACTION_CONFIG;
    }

    private void renderRunSnapshot(RunStatusViewModel.Snapshot snapshot) {
        if (snapshot == null || selectedPlatform == null) return;
        JobStore.SessionStats stats = snapshot.session;
        sessionView.setText(String.format(Locale.CHINA,
                "本次运行：共 %d · 已投递 %d · 待处理 %d · 已过滤 %d · 失败 %d",
                stats.total, stats.delivered, stats.pending, stats.filtered, stats.failed));
        quotaView.setText(String.format(Locale.CHINA,
                "额度：今日 %d / %d（余 %d）· 本小时 %d / %d（余 %d）",
                snapshot.daily, snapshot.dailyLimit,
                Math.max(0, snapshot.dailyLimit - snapshot.daily),
                snapshot.hourly, snapshot.hourlyLimit,
                Math.max(0, snapshot.hourlyLimit - snapshot.hourly)));
        if (currentStepView != null) {
            currentStepView.setText("当前步骤：" + snapshot.step);
            currentStepView.setTextColor(snapshot.running
                    ? UiDesign.PRIMARY_DARK : UiDesign.TEXT);
        }

        List<JobStore.ReasonCount> reasons = snapshot.reasons;
        if (reasons.isEmpty()) {
            reasonView.setText("筛选原因：本次运行暂无");
        } else {
            StringBuilder summary = new StringBuilder("筛选原因：");
            for (int i = 0; i < reasons.size(); i++) {
                if (i > 0) summary.append(" · ");
                summary.append(reasons.get(i).reason).append(" ").append(reasons.get(i).count);
            }
            reasonView.setText(summary.toString());
        }

        List<JobStore.TaskEvent> events = snapshot.events;
        if (eventView != null) {
            eventView.setText(events.isEmpty() ? "最近运行 · 暂无事件"
                    : "最近运行");
        }
        if (eventContainer != null) {
            eventContainer.removeAllViews();
            SimpleDateFormat eventTime = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);
            for (JobStore.TaskEvent event : events) {
                String message = JobRules.safe(event.message).trim().replace('\n', ' ');
                if (message.length() > 110) message = message.substring(0, 110) + "…";
                int color = "warning".equals(event.type) || "error".equals(event.type)
                        ? UiDesign.WARNING : Color.rgb(45, 64, 63);
                TextView item = text(eventTime.format(new Date(event.createdAt))
                        + "  " + message, 12, color, false);
                item.setMaxLines(2);
                item.setPadding(0, dp(5), 0, dp(5));
                eventContainer.addView(item);
            }
        }

        List<String> recent = snapshot.recentRows;
        int historyCount = snapshot.historyCount;
        historyView.setText(recent.isEmpty()
                ? "本次岗位记录暂无 · 历史库 " + historyCount + " 条"
                : "最近结果 · 历史库 " + historyCount + " 条");
        if (recentContainer != null) {
            recentContainer.removeAllViews();
            for (String row : recent) {
                TextView item = text(row, 13, Color.rgb(45, 64, 63), false);
                item.setPadding(dp(10), dp(9), dp(10), dp(9));
                GradientDrawable background = new GradientDrawable();
                background.setColor(Color.rgb(245, 249, 248));
                background.setCornerRadius(dp(10));
                background.setStroke(dp(1), Color.rgb(220, 230, 228));
                item.setBackground(background);
                recentContainer.addView(item, topParams(6));
            }
        }
    }

    private static boolean containsFailure(String value) {
        String text = value == null ? "" : value;
        return text.contains("失败") || text.contains("异常")
                || text.contains("未开启") || text.contains("登录失效")
                || text.contains("验证码");
    }

    private void refreshFilterSummary() {
        if (filterView == null || selectedPlatform == null) return;
        JobSource source = settings.jobSource(selectedPlatform);
        String order;
        if (source == JobSource.HOME_RECOMMEND) {
            order = "推荐流";
        } else if (source == JobSource.HOME_LATEST) {
            order = "最新流";
        } else if (source == JobSource.SEARCH) {
            order = settings.latestFirst(selectedPlatform) ? "搜索最新" : "搜索综合";
        } else {
            order = "推荐流 → 搜索最新";
        }
        filterView.setText("筛选：" + source.label + " · " + order
                + "\nBOSS：" + settings.bossSalaryBand(selectedPlatform)
                + " / " + settings.experienceFilter(selectedPlatform)
                + " / " + selectedSummary(settings.experienceFilters(selectedPlatform))
                + " / " + settings.degreeFilter(selectedPlatform)
                + " / " + selectedSummary(settings.degreeFilters(selectedPlatform))
                + " / " + settings.bossActiveFilter(selectedPlatform));
    }

    private String activeSourceSummary() {
        JobSource source = settings.jobSource(selectedPlatform);
        String value = source.label;
        if (source == JobSource.SEARCH || source == JobSource.RECOMMEND_AND_SEARCH) {
            String keywords = JobRules.safe(settings.searchKeywords(selectedPlatform)).trim();
            int boundary = keywords.length();
            for (String separator : new String[]{",", "，", "\n", "\r"}) {
                int index = keywords.indexOf(separator);
                if (index >= 0) boundary = Math.min(boundary, index);
            }
            if (boundary > 0) {
                String first = keywords.substring(0, boundary).trim();
                if (!first.isBlank()) value += " · " + first;
            }
        }
        return value;
    }

    private String activePlanSummary() {
        String city = JobRules.safe(settings.searchCity(selectedPlatform)).trim();
        int cityBoundary = city.length();
        for (String separator : new String[]{",", "，", "\n", "\r"}) {
            int index = city.indexOf(separator);
            if (index >= 0) cityBoundary = Math.min(cityBoundary, index);
        }
        if (cityBoundary > 0) city = city.substring(0, cityBoundary).trim();
        if (city.isBlank()) city = "城市未设置";
        if (city.isBlank()) city = "全国（不干预）";
        String salary = settings.bossSalaryBand(selectedPlatform);
        if (salary.isBlank() || "不限".equals(salary)) {
            salary = settings.salaryMin() + "–" + settings.salaryMax() + "K";
        }
        return "当前方案：" + activeSourceSummary() + "\n"
                + city + " · " + salary + " · "
                + settings.experienceFilter(selectedPlatform) + " · "
                + selectedSummary(settings.experienceFilters(selectedPlatform)) + " · "
                + settings.degreeFilter(selectedPlatform) + " · "
                + selectedSummary(settings.degreeFilters(selectedPlatform)) + " · "
                + (settings.dryRun(selectedPlatform) ? "只检查" : "实际沟通");
    }

    private void showPlanEditorSheet() {
        if (selectedPlatform == null) return;
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(12), dp(20), dp(24));
        sheet.setBackgroundColor(UiDesign.BG);
        sheet.addView(text("编辑投递方案", 22, UiDesign.TEXT, true));
        sheet.addView(text("只修改这次自动任务需要的来源和筛选，AI、通知等低频设置仍在完整配置页。",
                13, UiDesign.TEXT_SECONDARY, false), topParams(6));

        Spinner source = addOptionSpinner(sheet, "岗位来源", JOB_SOURCE_OPTIONS,
                settings.jobSource(selectedPlatform).label);
        EditText keywords = addInput(sheet,
                "搜索关键词（逗号或换行分隔）",
                settings.searchKeywords(selectedPlatform), false, 2);
        EditText city = addInput(sheet, "目标城市（留空则不干预城市）",
                settings.searchCity(selectedPlatform), false, 1);
        Spinner salary = addOptionSpinner(sheet, "BOSS 薪资档位",
                BOSS_SALARY_OPTIONS, settings.bossSalaryBand(selectedPlatform));
        Button experience = addMultiSelectButton(sheet, "工作经验",
                EXPERIENCE_OPTIONS, settings.experienceFilters(selectedPlatform));
        Button degree = addMultiSelectButton(sheet, "学历要求",
                DEGREE_OPTIONS, settings.degreeFilters(selectedPlatform));
        Spinner active = addOptionSpinner(sheet, "BOSS 活跃度",
                BOSS_ACTIVE_OPTIONS, settings.bossActiveFilter(selectedPlatform));
        Spinner jobType = addOptionSpinner(sheet, "职位类型",
                BOSS_JOB_TYPE_OPTIONS, settings.bossJobType(selectedPlatform));

        SwitchMaterial latest = new SwitchMaterial(this);
        latest.setText("搜索结果使用“最新优先”");
        latest.setChecked(settings.latestFirst(selectedPlatform));
        sheet.addView(latest, topParams(12));
        SwitchMaterial dry = new SwitchMaterial(this);
        dry.setText("只检查，不发送招呼语");
        dry.setChecked(settings.dryRun(selectedPlatform));
        sheet.addView(dry, topParams(8));

        View keywordWrapper = keywords.getTag() instanceof View
                ? (View) keywords.getTag() : keywords;
        Runnable updateVisibility = () -> {
            int position = Math.max(0, source.getSelectedItemPosition());
            JobSource value = JobSource.values()[Math.min(position,
                    JobSource.values().length - 1)];
            boolean usesSearch = value == JobSource.SEARCH
                    || value == JobSource.RECOMMEND_AND_SEARCH;
            keywordWrapper.setVisibility(usesSearch ? View.VISIBLE : View.GONE);
            latest.setVisibility(usesSearch ? View.VISIBLE : View.GONE);
        };
        source.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateVisibility.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        updateVisibility.run();

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button advanced = UiDesign.ghostButton(this, "更多设置");
        advanced.setOnClickListener(v -> {
            dialog.dismiss();
            showPage(1);
        });
        Button save = UiDesign.primaryButton(this, "保存方案");
        save.setOnClickListener(v -> {
            int sourcePosition = Math.max(0, source.getSelectedItemPosition());
            settings.setJobSource(selectedPlatform, JobSource.values()[Math.min(
                    sourcePosition, JobSource.values().length - 1)]);
            settings.setSearchKeywords(selectedPlatform, keywords.getText().toString());
            settings.setSearchCity(selectedPlatform, city.getText().toString());
            settings.setBossSalaryBand(selectedPlatform, spinnerValue(salary));
            settings.setExperienceFilters(selectedPlatform, (List<String>) experience.getTag());
            settings.setDegreeFilters(selectedPlatform, (List<String>) degree.getTag());
            settings.setBossActiveFilter(selectedPlatform, spinnerValue(active));
            settings.setBossJobType(selectedPlatform, spinnerValue(jobType));
            settings.setLatestFirst(selectedPlatform, latest.isChecked());
            settings.setDryRun(selectedPlatform, dry.isChecked());
            loadPlatformForm();
            refreshStatus();
            if (runViewModel != null) runViewModel.refreshNow();
            dialog.dismiss();
            Toast.makeText(this, "投递方案已保存", Toast.LENGTH_SHORT).show();
        });
        actions.addView(advanced, weightParams());
        actions.addView(save, weightParams());
        sheet.addView(actions, topParams(16));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(sheet);
        dialog.setContentView(scroll);
        dialog.show();
    }

    private void updateSourceFields() {
        if (jobSource == null || searchKeywords == null || searchCity == null
                || latestFirst == null || sourceHelp == null) return;
        int position = jobSource.getSelectedItemPosition();
        JobSource[] sources = JobSource.values();
        if (position < 0 || position >= sources.length) position = sources.length - 1;
        JobSource source = sources[position];
        boolean usesSearch = source == JobSource.SEARCH
                || source == JobSource.RECOMMEND_AND_SEARCH;
        setInputVisible(searchKeywords, usesSearch);
        setInputVisible(searchCity, true);
        latestFirst.setVisibility(usesSearch ? View.VISIBLE : View.GONE);
        if (source == JobSource.HOME_RECOMMEND) {
            sourceHelp.setText("助手会自动切换目标城市，并把下方选项原样应用到 BOSS 首页推荐筛选。");
        } else if (source == JobSource.HOME_LATEST) {
            sourceHelp.setText("助手会读取 BOSS 首页的“最新”岗位流；关键词搜索项已隐藏。");
        } else if (source == JobSource.SEARCH) {
            sourceHelp.setText("仅扫描关键词搜索结果；城市、最新优先和 BOSS 原生筛选会生效。");
        } else {
            sourceHelp.setText("先扫描首页推荐，推荐流结束后再切换到关键词搜索。");
        }
    }

    private void setInputVisible(EditText input, boolean visible) {
        if (input.getTag() instanceof View) {
            ((View) input.getTag()).setVisibility(visible ? View.VISIBLE : View.GONE);
            return;
        }
        ViewGroup parent = input.getParent() instanceof ViewGroup
                ? (ViewGroup) input.getParent() : null;
        if (parent != null) {
            int index = parent.indexOfChild(input);
            if (index > 0) {
                parent.getChildAt(index - 1).setVisibility(
                        visible ? View.VISIBLE : View.GONE);
            }
        }
        input.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void refreshScheduleStatus() {
        if (scheduleNextStatus == null) return;
        if (!settings.scheduleEnabled()) {
            scheduleNextStatus.setText("定时启动：已关闭");
            if (nextRunView != null) {
                nextRunView.setText("调度：未开启；当前只运行一轮");
            }
            return;
        }
        long nextAt = settings.scheduleNextAt();
        if (nextAt <= 0L) {
            scheduleNextStatus.setText("定时启动：等待系统安排");
            if (nextRunView != null) nextRunView.setText("调度：持续运行已开启");
            return;
        }
        String formatted = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                .format(new Date(nextAt));
        String scheduleMode = settings.scheduleMode();
        String mode;
        boolean continuous = ScheduleManager.MODE_CONTINUOUS.equals(scheduleMode);
        if (ScheduleManager.MODE_CONTINUOUS.equals(scheduleMode)) {
            mode = "持续运行；扫描轮次之间随机休息 10-15 分钟";
        } else if (ScheduleManager.MODE_DAILY.equals(scheduleMode)) {
            mode = "每天 " + settings.scheduleTime();
        } else {
            mode = "每 " + settings.scheduleIntervalMinutes() + " 分钟（"
                    + settings.scheduleWindowStart() + "-"
                    + settings.scheduleWindowEnd() + "）";
        }
        String exact = "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager alarmManager =
                    (AlarmManager) getSystemService(ALARM_SERVICE);
            exact = alarmManager != null && alarmManager.canScheduleExactAlarms()
                    ? " · 精确" : " · 非精确";
        }
        String nextLabel = continuous ? "恢复看护：" : "下次启动：";
        scheduleNextStatus.setText(mode + exact + "\n" + nextLabel + formatted
                + "（手机需保持解锁或到点后手动解锁）");
        if (nextRunView != null) {
            nextRunView.setText(continuous
                    ? "调度：持续运行 · 系统看护 " + formatted
                    + " · 当前步骤显示本轮剩余休息时间"
                    : "调度：" + mode + exact + " · 下次 " + formatted);
        }
    }

    private static String scheduleModeLabel(String mode) {
        if (ScheduleManager.MODE_DAILY.equals(mode)) return "每天一次";
        if (ScheduleManager.MODE_INTERVAL.equals(mode)) return "按固定间隔";
        return "持续运行（对齐网页版）";
    }

    private boolean isAccessibilityEnabled() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName component = new ComponentName(this, BossAccessibilityService.class);
        return enabled.contains(component.flattenToString())
                || enabled.contains(getPackageName() + "/.BossAccessibilityService");
    }

    private void openAccessibilitySettings() {
        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        try {
            startActivity(intent);
            Toast.makeText(this, "在无障碍列表中找到“求职新岗助手”并开启",
                    Toast.LENGTH_LONG).show();
        } catch (Exception error) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Toast.makeText(this, "当前 Android 版本不需要单独授权精确闹钟",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception error) {
            Toast.makeText(this, "请在系统设置中允许“闹钟和提醒”",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void openTargetApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(selectedPlatform.packageName);
        if (launch == null) {
            Toast.makeText(this, "无法启动" + selectedPlatform.displayName
                    + "，请确认应用已安装且可正常启动", Toast.LENGTH_LONG).show();
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        startActivity(launch);
    }

    private EditText addInput(LinearLayout parent, String label, String value,
                              boolean password, int lines) {
        EditText input = new EditText(this);
        input.setText(value);
        input.setTextSize(14);
        input.setSingleLine(lines <= 1);
        input.setMinLines(lines);
        input.setGravity(lines > 1 ? Gravity.TOP | Gravity.START : Gravity.CENTER_VERTICAL);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackground(null);
        input.setTextColor(UiDesign.TEXT);
        input.setHintTextColor(UiDesign.HINT);
        if (password) {
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        } else if (lines > 1) {
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        }
        TextInputLayout wrapper = new TextInputLayout(this);
        wrapper.setHint(label);
        wrapper.setHintTextColor(ColorStateList.valueOf(UiDesign.TEXT_SECONDARY));
        wrapper.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        wrapper.setBoxBackgroundColor(UiDesign.SOFT);
        wrapper.setBoxStrokeColor(UiDesign.BORDER);
        wrapper.setBoxCornerRadii(dp(12), dp(12), dp(12), dp(12));
        if (password) wrapper.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        wrapper.addView(input, new LinearLayout.LayoutParams(-1, -2));
        input.setTag(wrapper);
        parent.addView(wrapper, topParams(12));
        return input;
    }

    private Button addMultiSelectButton(LinearLayout parent, String label,
                                        String[] options, List<String> initial) {
        Button btn = new Button(this);
        btn.setText(selectedSummary(initial));
        btn.setTextSize(14);
        btn.setTextColor(Color.rgb(45, 66, 65));
        btn.setAllCaps(false);
        btn.setBackground(UiDesign.ghostButton(this, label).getBackground());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(text(label, 14, Color.rgb(45, 66, 65), true));
        row.addView(btn, weightParams());
        parent.addView(row, topParams(6));
        btn.setOnClickListener(v -> {
            boolean[] checked = new boolean[options.length];
            for (int i = 0; i < options.length; i++) {
                checked[i] = initial.contains(options[i]);
            }
            new AlertDialog.Builder(this)
                    .setTitle(label)
                    .setMultiChoiceItems(options, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                    .setPositiveButton("确定", (dialog, which) -> {
                        List<String> selected = new ArrayList<>();
                        for (int i = 0; i < options.length; i++) {
                            if (checked[i]) selected.add(options[i]);
                        }
                        btn.setText(selectedSummary(selected));
                        btn.setTag(selected);
                    })
                    .setNegativeButton("取消", null)
                    .show();
        });
        btn.setTag(initial);
        return btn;
    }

    private String selectedSummary(List<String> selected) {
        if (selected == null || selected.isEmpty()) return "不限";
        return String.join(", ", selected);
    }

    private Spinner addOptionSpinner(LinearLayout parent, String label,
                                     String[] options, String selected) {
        parent.addView(text(label, 13, UiDesign.TEXT, true), topParams(12));
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(0, indexOf(options, selected)), false);
        parent.addView(spinner, topParams(5));
        return spinner;
    }

    private static int indexOf(String[] options, String selected) {
        String value = selected == null ? "" : selected.trim();
        for (int i = 0; i < options.length; i++) {
            if (options[i].equals(value)) return i;
        }
        return 0;
    }

    private static String spinnerValue(Spinner spinner) {
        Object value = spinner == null ? null : spinner.getSelectedItem();
        return value == null ? "不限" : value.toString();
    }

    private EditText smallInput(String hint, String value) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setText(value);
        input.setTextSize(14);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        UiDesign.setInputStyle(input);
        return input;
    }

    private LinearLayout card() {
        return UiDesign.card(this);
    }

    private View collapsibleSection(String title, View content, boolean expanded) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), dp(12), dp(14), dp(12));
        header.setBackground(UiDesign.rounded(UiDesign.PRIMARY_SOFT, dp(12)));
        TextView titleView = text(title, 15, UiDesign.TEXT, true);
        header.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView toggle = text(expanded ? "收起" : "展开", 12,
                UiDesign.PRIMARY, true);
        header.addView(toggle);
        section.addView(header);

        content.setVisibility(expanded ? View.VISIBLE : View.GONE);
        section.addView(content, topParams(4));
        View.OnClickListener listener = v -> {
            boolean show = content.getVisibility() != View.VISIBLE;
            content.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? "收起" : "展开");
        };
        header.setOnClickListener(listener);
        return section;
    }

    private View buildTabbedShell(LinearLayout builtRoot) {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(UiDesign.BG);

        FrameLayout host = new FrameLayout(this);
        shell.addView(host, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout workspaceContent = pageContent();
        LinearLayout configContent = pageContent();
        configContent.addView(pageHeading("任务配置", "设置岗位来源、筛选条件和运行节奏"));
        LinearLayout mineContent = pageContent();
        mineContent.addView(pageHeading("我的", "AI、通知、权限与本机配置"));

        pages[0] = wrapPage(workspaceContent);
        pages[1] = wrapPage(configContent);
        pages[2] = wrapPage(mineContent);
        for (ScrollView page : pages) host.addView(page);

        java.util.List<View> children = new java.util.ArrayList<>();
        for (int i = 0; i < builtRoot.getChildCount(); i++) {
            children.add(builtRoot.getChildAt(i));
        }
        for (View child : children) {
            builtRoot.removeView(child);
            Object tag = child.getTag();
            LinearLayout target = "config".equals(tag) ? configContent
                    : "mine".equals(tag) ? mineContent : workspaceContent;
            target.addView(child);
        }

        Button rerunSetup = button("重新运行配置向导", Color.rgb(45, 99, 122));
        rerunSetup.setOnClickListener(v -> {
            if (settings.isRunning()) {
                Toast.makeText(this, "请先停止任务，再重新运行配置向导",
                        Toast.LENGTH_LONG).show();
                return;
            }
            startActivity(new Intent(this, OnboardingActivity.class));
        });
        mineContent.addView(rerunSetup, topParams(16));

        Button saveMine = button("保存全部设置", Color.rgb(44, 99, 96));
        saveMine.setOnClickListener(v -> saveSettings());
        mineContent.addView(saveMine, topParams(8));

        LinearLayout navigation = UiDesign.navBar(this);
        String[] labels = {"工作台", "任务配置", "岗位记录", "我的"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_tune,
                R.drawable.ic_records, R.drawable.ic_person};
        for (int i = 0; i < labels.length; i++) {
            Button tab = UiDesign.navButton(this, labels[i], icons[i]);
            if (i == 2) {
                tab.setOnClickListener(v ->
                        startActivity(new Intent(this, HistoryActivity.class)));
            } else {
                final int pageIndex = i == 3 ? 2 : i;
                tabButtons[pageIndex] = tab;
                tab.setOnClickListener(v -> showPage(pageIndex));
            }
            UiDesign.styleNavButton(this, tab, i == 0);
            navigation.addView(tab,
                    new LinearLayout.LayoutParams(0, dp(58), 1f));
        }
        LinearLayout navContainer = new LinearLayout(this);
        navContainer.setPadding(dp(12), dp(6), dp(12), dp(10));
        navContainer.setBackgroundColor(UiDesign.BG);
        navContainer.addView(navigation, new LinearLayout.LayoutParams(-1, -2));
        shell.addView(navContainer, new LinearLayout.LayoutParams(-1, -2));
        return shell;
    }

    private LinearLayout pageContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(28));
        content.setBackgroundColor(UiDesign.BG);
        return content;
    }

    private ScrollView wrapPage(LinearLayout content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    private View pageHeading(String title, String subtitle) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.addView(text(title, 24, UiDesign.TEXT, true));
        TextView description = text(subtitle, 13,
                UiDesign.TEXT_SECONDARY, false);
        description.setPadding(0, dp(4), 0, dp(16));
        header.addView(description);
        return header;
    }

    private void showPage(int index) {
        if (index < 0 || index >= pages.length || pages[index] == null) return;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            if (tabButtons[i] != null) {
                UiDesign.styleNavButton(this, tabButtons[i], i == index);
            }
        }
    }

    private TextView text(String value, int size, int color, boolean bold) {
        return UiDesign.text(this, value, size, color, bold);
    }

    private Button button(String value, int color) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(16), dp(10), dp(16), dp(10));
        button.setBackground(UiDesign.rounded(color, dp(12)));
        return button;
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

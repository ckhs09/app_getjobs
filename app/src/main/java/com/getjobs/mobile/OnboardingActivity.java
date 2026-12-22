package com.getjobs.mobile;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.textfield.TextInputLayout;

import java.util.Calendar;
import java.util.Locale;

public class OnboardingActivity extends Activity {
    private static final int PICK_RESUME = 4001;

    private AppSettings settings;
    private int step;
    private LinearLayout content;
    private TextView progressView;
    private TextView titleView;
    private TextView descriptionView;
    private TextView errorView;
    private Button backButton;
    private Button nextButton;

    private String directionValue = "";
    private String cityValue = "";
    private String resumeValue = "";
    private String resumeLabel = "尚未导入简历";
    private int graduationYearValue;
    private int salaryMinValue;
    private int salaryMaxValue;
    private boolean dryRunValue = true;
    private boolean loginConfirmed;
    private boolean firstSetup;
    private boolean resumeImporting;

    private EditText directionInput;
    private EditText cityInput;
    private EditText yearInput;
    private EditText salaryMinInput;
    private EditText salaryMaxInput;
    private EditText resumeInput;
    private Switch loginSwitch;
    private RadioButton onlyCheckOption;
    private RadioButton actualSendOption;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new AppSettings(this);
        settings.setActivePlatform(Platform.BOSS);
        boolean returningUser = settings.onboardingCompleted();
        firstSetup = !returningUser;
        directionValue = returningUser ? settings.targetDirection(Platform.BOSS) : "";
        cityValue = returningUser ? settings.searchCity(Platform.BOSS) : "";
        resumeValue = settings.resumeText(Platform.BOSS);
        graduationYearValue = returningUser
                ? settings.graduationYear(Platform.BOSS)
                : Calendar.getInstance().get(Calendar.YEAR) + 1;
        salaryMinValue = settings.salaryMin(Platform.BOSS);
        salaryMaxValue = settings.salaryMax(Platform.BOSS);
        dryRunValue = settings.dryRun(Platform.BOSS);
        if (!resumeValue.isBlank()) {
            resumeLabel = "已载入现有简历 · " + resumeValue.length() + " 字";
        }
        setContentView(buildShell());
        renderStep();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (content != null && step == 2) renderStep();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_RESUME || resultCode != RESULT_OK
                || data == null || data.getData() == null) return;
        importResumeAsync(data.getData());
    }

    @Override
    public void onBackPressed() {
        if (step > 0) {
            goBack();
            return;
        }
        super.onBackPressed();
    }

    private void importResumeAsync(Uri uri) {
        if (resumeImporting) return;
        resumeImporting = true;
        resumeLabel = "正在解析简历，请稍候…";
        renderStep();
        nextButton.setEnabled(false);
        new Thread(() -> {
            ResumeImporter.Result result = ResumeImporter.importUri(this, uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                resumeImporting = false;
                nextButton.setEnabled(true);
                if (!result.success) {
                    resumeLabel = resumeValue.isBlank() ? "尚未导入简历" : "当前简历 · "
                            + resumeValue.length() + " 字";
                    renderStep();
                    showError(result.error);
                    return;
                }
                resumeValue = result.text;
                resumeLabel = result.displayName + " · 已提取 " + result.text.length() + " 字";
                if (!result.warning.isBlank()) resumeLabel += " · " + result.warning;
                renderStep();
            });
        }, "resume-import").start();
    }

    private View buildShell() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(UiDesign.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(22), dp(24), dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView brand = text("求职新岗助手", 22, UiDesign.TEXT, true);
        root.addView(brand);
        TextView welcome = text("先完成必要设置，再安全地试运行", 13,
                UiDesign.TEXT_SECONDARY, false);
        welcome.setPadding(0, dp(4), 0, dp(18));
        root.addView(welcome);

        progressView = text("", 12, UiDesign.PRIMARY_DARK, true);
        progressView.setPadding(dp(10), dp(5), dp(10), dp(5));
        progressView.setBackground(UiDesign.rounded(UiDesign.PRIMARY_SOFT, dp(99)));
        LinearLayout progressRow = new LinearLayout(this);
        progressRow.setOrientation(LinearLayout.HORIZONTAL);
        progressRow.addView(progressView, new LinearLayout.LayoutParams(-2, -2));
        root.addView(progressRow);

        titleView = text("", 24, UiDesign.TEXT, true);
        titleView.setPadding(0, dp(12), 0, 0);
        root.addView(titleView);

        descriptionView = text("", 14, UiDesign.TEXT_SECONDARY, false);
        descriptionView.setPadding(0, dp(6), 0, dp(16));
        root.addView(descriptionView);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content, new LinearLayout.LayoutParams(-1, -2));

        errorView = text("", 13, UiDesign.DANGER, true);
        errorView.setVisibility(View.GONE);
        errorView.setPadding(dp(12), dp(10), dp(12), dp(10));
        errorView.setBackground(UiDesign.rounded(UiDesign.DANGER_SOFT, dp(10)));
        root.addView(errorView);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setPadding(dp(12), dp(10), dp(12), dp(12));
        bottom.setBackgroundColor(Color.WHITE);

        backButton = UiDesign.ghostButton(this, "上一步");
        backButton.setOnClickListener(v -> goBack());
        bottom.addView(backButton, weightParams());

        nextButton = UiDesign.primaryButton(this, "下一步");
        nextButton.setOnClickListener(v -> goNext());
        bottom.addView(nextButton, weightParams());
        shell.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        return shell;
    }

    private void renderStep() {
        content.removeAllViews();
        errorView.setVisibility(View.GONE);
        progressView.setText(String.format(Locale.CHINA, "第 %d 步 / 共 4 步", step + 1));
        backButton.setVisibility(step == 0 ? View.GONE : View.VISIBLE);
        nextButton.setText(step == 3 ? "完成设置" : "下一步");

        if (step == 0) renderGoals();
        else if (step == 1) renderResume();
        else if (step == 2) renderEnvironment();
        else renderSafety();
    }

    private void renderGoals() {
        titleView.setText("先告诉我们你想找什么");
        descriptionView.setText("这些信息决定岗位筛选范围，之后仍可在任务配置中修改。");

        LinearLayout card = card();
        directionInput = addInput(card, "求职方向", directionValue,
                "例如：AI 应用工程师、Java 后端、前端开发", false, 2);
        cityInput = addInput(card, "目标城市", cityValue, "例如：杭州（可选，留空不干预城市）", false, 1);
        yearInput = addInput(card, "毕业年份", String.valueOf(graduationYearValue),
                "例如：2027", true, 1);

        LinearLayout salaryRow = new LinearLayout(this);
        salaryRow.setOrientation(LinearLayout.HORIZONTAL);
        salaryRow.setGravity(Gravity.CENTER_VERTICAL);
        salaryMinInput = smallNumberInput(String.valueOf(salaryMinValue), "最低 K");
        salaryMaxInput = smallNumberInput(String.valueOf(salaryMaxValue), "最高 K");
        salaryRow.addView(text("校招月薪", 14, Color.rgb(45, 66, 65), true));
        salaryRow.addView(salaryMinInput, weightParams());
        salaryRow.addView(text("—", 14, Color.rgb(91, 107, 106), false));
        salaryRow.addView(salaryMaxInput, weightParams());
        salaryRow.addView(text("K", 14, Color.rgb(91, 107, 106), true));
        card.addView(salaryRow, topParams(12));
        content.addView(card);
    }

    private void renderResume() {
        titleView.setText("导入简历");
        descriptionView.setText("支持 PDF、DOCX、TXT、Markdown、HTML。文件只在本机解析，不会上传。");

        LinearLayout card = card();
        TextView status = text(resumeLabel, 13, Color.rgb(0, 105, 92), true);
        card.addView(status);

        resumeInput = new EditText(this);
        resumeInput.setText(resumeValue);
        resumeInput.setHint("粘贴简历文本，或从文件导入");
        resumeInput.setTextSize(14);
        resumeInput.setSingleLine(false);
        resumeInput.setMinLines(9);
        resumeInput.setGravity(Gravity.TOP | Gravity.START);
        resumeInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        UiDesign.setInputStyle(resumeInput);
        resumeInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        card.addView(resumeInput, topParams(10));

        Button pick = button("选择简历文件", Color.rgb(45, 99, 122));
        pick.setOnClickListener(v -> pickResume());
        card.addView(pick, topParams(10));
        TextView note = text("可以跳过。但 AI 匹配和个性化招呼需要简历内容。", 13,
                Color.rgb(133, 86, 35), false);
        note.setPadding(0, dp(8), 0, 0);
        card.addView(note);
        content.addView(card);
    }

    private void renderEnvironment() {
        titleView.setText("检查运行环境");
        descriptionView.setText("助手只能在已登录的 BOSS App 中读取岗位并执行操作。");

        boolean bossInstalled = isBossInstalled();
        boolean accessibility = isAccessibilityEnabled();
        LinearLayout card = card();
        addCheckRow(card, bossInstalled, "已安装 BOSS", "未安装 BOSS");
        addCheckRow(card, accessibility, "无障碍服务已开启", "无障碍服务未开启");
        addCheckRow(card, loginConfirmed, "已确认登录 BOSS", "请确认已在 BOSS 中登录");

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button bossButton = button(bossInstalled ? "打开 BOSS" : "安装 BOSS",
                bossInstalled ? Color.rgb(30, 105, 170) : Color.rgb(133, 86, 35));
        bossButton.setOnClickListener(v -> {
            if (bossInstalled) openBoss();
            else openBossStore();
        });
        actions.addView(bossButton, weightParams());

        Button accessButton = button(accessibility ? "无障碍已开启" : "去开启无障碍",
                accessibility ? Color.rgb(0, 121, 107) : Color.rgb(205, 76, 65));
        accessButton.setEnabled(!accessibility);
        accessButton.setOnClickListener(v -> openAccessibilitySettings());
        actions.addView(accessButton, weightParams());
        card.addView(actions, topParams(12));

        loginSwitch = new Switch(this);
        loginSwitch.setText("我已在 BOSS 中登录当前账号");
        loginSwitch.setTextSize(15);
        loginSwitch.setChecked(loginConfirmed);
        loginSwitch.setOnCheckedChangeListener((buttonView, checked) -> {
            loginConfirmed = checked;
            renderStep();
        });
        card.addView(loginSwitch, topParams(12));
        content.addView(card);
    }

    private void renderSafety() {
        titleView.setText("选择第一次运行方式");
        descriptionView.setText("推荐先只检查岗位，不向 HR 发送任何消息。确认结果正确后，再开启实际沟通。");

        LinearLayout summary = card();
        summary.addView(text("你的设置", 18, Color.rgb(28, 49, 48), true));
        summary.addView(text("方向：" + directionValue, 14, Color.rgb(62, 80, 79), false),
                topParams(8));
        String cityLabel = cityValue.isBlank() ? "城市：不干预" : "城市：" + cityValue;
        summary.addView(text(cityLabel + " · 届别：" + graduationYearValue
                + " · 校招薪资：" + salaryMinValue + "-" + salaryMaxValue + "K",
                14, Color.rgb(62, 80, 79), false), topParams(5));
        summary.addView(text(resumeValue.isBlank()
                ? "简历：未导入（AI 匹配不可用）"
                : "简历：已导入 " + resumeValue.length() + " 字",
                14, resumeValue.isBlank() ? Color.rgb(133, 86, 35)
                        : Color.rgb(0, 105, 92), false), topParams(5));
        content.addView(summary);

        LinearLayout safety = card();
        safety.addView(text("本次运行", 18, Color.rgb(28, 49, 48), true));
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        onlyCheckOption = new RadioButton(this);
        onlyCheckOption.setId(View.generateViewId());
        onlyCheckOption.setText("只检查 3 个岗位（推荐）");
        onlyCheckOption.setTextSize(16);
        actualSendOption = new RadioButton(this);
        actualSendOption.setId(View.generateViewId());
        actualSendOption.setText("实际发送招呼语");
        actualSendOption.setTextSize(16);
        group.addView(onlyCheckOption);
        group.addView(actualSendOption);
        group.check(dryRunValue ? onlyCheckOption.getId() : actualSendOption.getId());
        safety.addView(group, topParams(8));
        safety.addView(text("实际沟通会向 HR 发送消息。首次使用建议先选择只检查。", 13,
                Color.rgb(133, 86, 35), false), topParams(8));
        content.addView(safety, topParams(10));
    }

    private void goNext() {
        if (!captureStep()) return;
        if (step == 0) {
            String issue = validateGoals();
            if (!issue.isBlank()) {
                showError(issue);
                return;
            }
        } else if (step == 2) {
            if (!isBossInstalled()) {
                showError("请先安装 BOSS 直聘");
                return;
            }
            if (!isAccessibilityEnabled()) {
                showError("请先开启无障碍服务");
                return;
            }
            if (!loginConfirmed) {
                showError("请先在 BOSS 中登录，并勾选登录确认");
                return;
            }
        }
        if (step < 3) {
            step++;
            renderStep();
            return;
        }
        finishOnboarding();
    }

    private void goBack() {
        if (!captureStep()) return;
        if (step == 0) return;
        step--;
        renderStep();
    }

    private boolean captureStep() {
        errorView.setVisibility(View.GONE);
        if (step == 0) {
            directionValue = directionInput.getText().toString().trim();
            cityValue = cityInput.getText().toString().trim();
            try {
                graduationYearValue = Integer.parseInt(yearInput.getText().toString().trim());
                salaryMinValue = Integer.parseInt(salaryMinInput.getText().toString().trim());
                salaryMaxValue = Integer.parseInt(salaryMaxInput.getText().toString().trim());
            } catch (NumberFormatException error) {
                showError("毕业年份和薪资必须是数字");
                return false;
            }
        } else if (step == 1) {
            resumeValue = resumeInput.getText().toString().trim();
            if (!resumeValue.isBlank()) {
                resumeLabel = "当前简历 · " + resumeValue.length() + " 字";
            }
        } else if (step == 2) {
            loginConfirmed = loginSwitch != null && loginSwitch.isChecked();
        } else {
            dryRunValue = onlyCheckOption == null || onlyCheckOption.isChecked();
        }
        return true;
    }

    private String validateGoals() {
        if (directionValue.isBlank()) return "请填写求职方向";
        if (cityValue.isBlank()) return "请填写目标城市";
        // 城市允许留空，留空表示不干预 BOSS 城市选择
        if (graduationYearValue < 2000 || graduationYearValue > 2100) {
            return "毕业年份需要在 2000-2100 之间";
        }
        if (salaryMinValue <= 0 || salaryMaxValue < salaryMinValue) {
            return "校招月薪范围不正确";
        }
        return "";
    }

    private void finishOnboarding() {
        settings.setActivePlatform(Platform.BOSS);
        settings.setTargetDirection(Platform.BOSS, directionValue);
        settings.setSearchCity(Platform.BOSS, cityValue);
        settings.setOnsiteCities(Platform.BOSS, cityValue);
        settings.setGraduationYear(Platform.BOSS, graduationYearValue);
        settings.setSalaryRange(Platform.BOSS, salaryMinValue, salaryMaxValue);
        settings.setResumeText(Platform.BOSS, resumeValue);
        settings.setDryRun(Platform.BOSS, dryRunValue);
        if (firstSetup) {
            settings.setLimits(settings.dailyLimit(Platform.BOSS),
                    settings.hourlyLimit(Platform.BOSS), 3);
        }
        settings.setStatus("设置已完成，等待试运行");
        settings.setStep("建议先运行只检查任务");
        settings.setOnboardingCompleted(true);
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void pickResume() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, ResumeImporter.MIME_TYPES);
        startActivityForResult(intent, PICK_RESUME);
    }

    private boolean isBossInstalled() {
        try {
            getPackageManager().getPackageInfo(Platform.BOSS.packageName, 0);
            return true;
        } catch (Exception ignored) {
            return false;
        }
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
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception error) {
            Toast.makeText(this, "无法打开无障碍设置，请在系统设置中手动开启",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void openBoss() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(Platform.BOSS.packageName);
        if (launch == null) {
            Toast.makeText(this, "无法启动 BOSS", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(launch);
    }

    private void openBossStore() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + Platform.BOSS.packageName)));
        } catch (Exception error) {
            Toast.makeText(this, "请先在应用市场安装 BOSS 直聘", Toast.LENGTH_LONG).show();
        }
    }

    private void addCheckRow(LinearLayout parent, boolean passed, String ok, String fail) {
        TextView row = text((passed ? "✓ " : "○ ") + (passed ? ok : fail), 15,
                passed ? Color.rgb(0, 105, 92) : Color.rgb(133, 86, 35), passed);
        parent.addView(row, topParams(8));
    }

    private EditText addInput(LinearLayout parent, String label, String value, String hint,
                              boolean number, int lines) {
        EditText input = new EditText(this);
        input.setText(value);
        input.setTextSize(15);
        input.setSingleLine(lines <= 1);
        input.setMinLines(lines);
        input.setGravity(lines > 1 ? Gravity.TOP | Gravity.START : Gravity.CENTER_VERTICAL);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackground(null);
        input.setTextColor(UiDesign.TEXT);
        input.setInputType(number ? InputType.TYPE_CLASS_NUMBER
                : InputType.TYPE_CLASS_TEXT | (lines > 1 ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        TextInputLayout wrapper = new TextInputLayout(this);
        wrapper.setHint(hint.isBlank() ? label : label + " · " + hint);
        wrapper.setHintTextColor(ColorStateList.valueOf(UiDesign.TEXT_SECONDARY));
        wrapper.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        wrapper.setBoxBackgroundColor(UiDesign.SOFT);
        wrapper.setBoxStrokeColor(UiDesign.BORDER);
        wrapper.setBoxCornerRadii(dp(12), dp(12), dp(12), dp(12));
        wrapper.addView(input, new LinearLayout.LayoutParams(-1, -2));
        parent.addView(wrapper, topParams(12));
        return input;
    }

    private EditText smallNumberInput(String value, String hint) {
        EditText input = new EditText(this);
        input.setText(value);
        input.setHint(hint);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        UiDesign.setInputStyle(input);
        return input;
    }

    private LinearLayout card() {
        return UiDesign.card(this);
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

    private void showError(String message) {
        errorView.setText(message);
        errorView.setVisibility(View.VISIBLE);
    }

    private LinearLayout.LayoutParams topParams(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topDp);
        return params;
    }

    private LinearLayout.LayoutParams weightParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.setMargins(dp(5), dp(4), dp(5), dp(4));
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

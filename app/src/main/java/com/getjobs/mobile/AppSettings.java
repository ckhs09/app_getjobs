package com.getjobs.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

final class AppSettings {
    static final String PREFS = "boss_mobile_prefs";
    static final String KEY_RUNNING = "running";
    static final String KEY_STATUS = "status";
    static final String KEY_STEP = "current_step";
    static final String KEY_LATEST_APPLIED = "latest_applied";
    static final String KEY_SESSION_STARTED_AT = "session_started_at";
    static final String KEY_ONBOARDING_COMPLETED = "onboarding_completed_v1";
    private static final String KEY_ACCOUNT_MIGRATION = "account_profiles_migrated_v1";
    private static final String LEGACY_HR_WHITELIST =
            "刚刚活跃,今日活跃,3日内活跃,本周活跃,本月活跃";
    private static final String DEFAULT_HR_WHITELIST =
            "刚刚活跃,今日活跃,3日内活跃,本周活跃,本月活跃,在线";
    private static final String DEFAULT_SEARCH_KEYWORDS =
            "AI应用工程师,大模型应用,agent";
    private static final String LEGACY_SEARCH_KEYWORDS = "淘天27届";
    private static final String LEGACY_DEFAULT_GREETING =
            "您好，我对这个 AI 应用岗位很感兴趣，具备 Agent/RAG 和后端应用相关实践经验，希望进一步沟通。";
    private static final String[] ACCOUNT_KEYS = {
            "target_direction", "salary_min", "salary_max",
            "daily_limit", "hourly_limit", "max_jobs_per_run",
            "batch_greet_size", "batch_rest_min_seconds", "batch_rest_max_seconds",
            "hr_whitelist", "job_blacklist", "company_blacklist", "hr_blacklist",
            "default_greeting", "resume_text", "strict_internship_conversion", "dry_run",
            "search_keywords", "search_city", "latest_first",
            "experience_filter", "degree_filter",
            "job_source", "apply_native_filters", "boss_job_type",
            "boss_salary_band", "boss_active_filter",
            "graduation_year", "onsite_cities",
            "resume_image_path", "send_image_resume"
    };

    private final SharedPreferences prefs;

    AppSettings(Context context) {
        this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE));
    }

    // Package-private seam for local preference-preservation tests; no device required.
    AppSettings(SharedPreferences preferences) {
        prefs = preferences;
        migrateLegacySettings();
        migrateDefaultHrWhitelist();
        migrateLegacySearchKeywords();
        migrateLegacyDefaultGreeting();
    }

    boolean isRunning() {
        return prefs.getBoolean(KEY_RUNNING, false);
    }

    void setRunning(boolean running) {
        prefs.edit().putBoolean(KEY_RUNNING, running).apply();
    }

    String status() {
        return prefs.getString(KEY_STATUS, "等待开始");
    }

    void setStatus(String status) {
        prefs.edit().putString(KEY_STATUS, status == null ? "" : status).apply();
    }

    String step() {
        return prefs.getString(KEY_STEP, "尚未开始");
    }

    void setStep(String step) {
        prefs.edit().putString(KEY_STEP, step == null ? "" : step).apply();
    }

    boolean onboardingCompleted() {
        if (prefs.contains(KEY_ONBOARDING_COMPLETED)) {
            return prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false);
        }
        // 老版本没有引导标记。已有用户配置时直接视为完成，避免升级后被强制重置。
        return prefs.contains(platformKey(activePlatform(), "target_direction"))
                || prefs.contains(platformKey(activePlatform(), "resume_text"))
                || prefs.contains(platformKey(activePlatform(), "search_city"))
                || prefs.contains(platformKey(activePlatform(), "dry_run"));
    }

    void setOnboardingCompleted(boolean completed) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply();
    }

    boolean aiConfigurationComplete() {
        return !JobRules.safe(apiBase()).isBlank()
                && !JobRules.safe(apiKey()).isBlank()
                && !JobRules.safe(apiModel()).isBlank();
    }

    boolean isLatestApplied() {
        return prefs.getBoolean(KEY_LATEST_APPLIED, false);
    }

    void setLatestApplied(boolean applied) {
        prefs.edit().putBoolean(KEY_LATEST_APPLIED, applied).apply();
    }

    long sessionStartedAt() {
        return prefs.getLong(KEY_SESSION_STARTED_AT, 0L);
    }

    void startSession(long startedAt) {
        prefs.edit().putLong(KEY_SESSION_STARTED_AT,
                Math.max(1L, startedAt)).apply();
    }

    String targetDirection() {
        return targetDirection(activePlatform());
    }

    String targetDirection(Platform platform) {
        return prefs.getString(platformKey(platform, "target_direction"),
                "AI 应用工程师，重点 Agent、RAG、大模型应用开发和后端应用");
    }

    void setTargetDirection(String value) {
        setTargetDirection(activePlatform(), value);
    }

    void setTargetDirection(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "target_direction"), value).apply();
    }

    int salaryMin() {
        return salaryMin(activePlatform());
    }

    int salaryMin(Platform platform) {
        return prefs.getInt(platformKey(platform, "salary_min"), 8);
    }

    int salaryMax() {
        return salaryMax(activePlatform());
    }

    int salaryMax(Platform platform) {
        return prefs.getInt(platformKey(platform, "salary_max"), 20);
    }

    void setSalaryRange(int min, int max) {
        setSalaryRange(activePlatform(), min, max);
    }

    void setSalaryRange(Platform platform, int min, int max) {
        int safeMin = Math.max(1, min);
        int safeMax = Math.max(safeMin, max);
        prefs.edit()
                .putInt(platformKey(platform, "salary_min"), safeMin)
                .putInt(platformKey(platform, "salary_max"), safeMax)
                .apply();
    }

    int dailyLimit() {
        return dailyLimit(activePlatform());
    }

    int dailyLimit(Platform platform) {
        return prefs.getInt(platformKey(platform, "daily_limit"), 70);
    }

    int hourlyLimit() {
        return hourlyLimit(activePlatform());
    }

    int hourlyLimit(Platform platform) {
        return prefs.getInt(platformKey(platform, "hourly_limit"), 9);
    }

    int maxJobsPerRun() {
        return maxJobsPerRun(activePlatform());
    }

    int maxJobsPerRun(Platform platform) {
        return prefs.getInt(platformKey(platform, "max_jobs_per_run"), 40);
    }

    void setLimits(int daily, int hourly, int maxJobs) {
        setLimits(activePlatform(), daily, hourly, maxJobs);
    }

    void setLimits(Platform platform, int daily, int hourly, int maxJobs) {
        prefs.edit()
                .putInt(platformKey(platform, "daily_limit"), Math.max(1, daily))
                .putInt(platformKey(platform, "hourly_limit"), Math.max(1, hourly))
                .putInt(platformKey(platform, "max_jobs_per_run"), Math.max(1, maxJobs))
                .apply();
    }

    int batchGreetSize() {
        return batchGreetSize(activePlatform());
    }

    int batchGreetSize(Platform platform) {
        return prefs.getInt(platformKey(platform, "batch_greet_size"), 8);
    }

    int batchRestMinSeconds() {
        return batchRestMinSeconds(activePlatform());
    }

    int batchRestMinSeconds(Platform platform) {
        return prefs.getInt(platformKey(platform, "batch_rest_min_seconds"), 90);
    }

    int batchRestMaxSeconds() {
        return batchRestMaxSeconds(activePlatform());
    }

    int batchRestMaxSeconds(Platform platform) {
        return prefs.getInt(platformKey(platform, "batch_rest_max_seconds"), 240);
    }

    void setBatchPacing(int size, int minSeconds, int maxSeconds) {
        setBatchPacing(activePlatform(), size, minSeconds, maxSeconds);
    }

    void setBatchPacing(Platform platform, int size, int minSeconds, int maxSeconds) {
        int safeSize = Math.max(1, size);
        int safeMin = Math.max(10, minSeconds);
        int safeMax = Math.max(safeMin, maxSeconds);
        prefs.edit()
                .putInt(platformKey(platform, "batch_greet_size"), safeSize)
                .putInt(platformKey(platform, "batch_rest_min_seconds"), safeMin)
                .putInt(platformKey(platform, "batch_rest_max_seconds"), safeMax)
                .apply();
    }

    String hrWhitelistRaw() {
        return hrWhitelistRaw(activePlatform());
    }

    String hrWhitelistRaw(Platform platform) {
        return prefs.getString(platformKey(platform, "hr_whitelist"),
                DEFAULT_HR_WHITELIST);
    }

    void setHrWhitelistRaw(String value) {
        setHrWhitelistRaw(activePlatform(), value);
    }

    void setHrWhitelistRaw(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "hr_whitelist"), value).apply();
    }

    List<String> hrWhitelist() {
        return splitCsv(hrWhitelistRaw());
    }

    String jobBlacklistRaw() {
        return jobBlacklistRaw(activePlatform());
    }

    String jobBlacklistRaw(Platform platform) {
        return prefs.getString(platformKey(platform, "job_blacklist"),
                "销售,客服,主播,带货,产品经理,产品运营,美术,原画");
    }

    void setJobBlacklistRaw(String value) {
        setJobBlacklistRaw(activePlatform(), value);
    }

    void setJobBlacklistRaw(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "job_blacklist"), value).apply();
    }

    String companyBlacklistRaw() {
        return companyBlacklistRaw(activePlatform());
    }

    String companyBlacklistRaw(Platform platform) {
        return prefs.getString(platformKey(platform, "company_blacklist"), "");
    }

    void setCompanyBlacklistRaw(String value) {
        setCompanyBlacklistRaw(activePlatform(), value);
    }

    void setCompanyBlacklistRaw(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "company_blacklist"), value).apply();
    }

    String hrBlacklistRaw() {
        return hrBlacklistRaw(activePlatform());
    }

    String hrBlacklistRaw(Platform platform) {
        return prefs.getString(platformKey(platform, "hr_blacklist"), "");
    }

    void setHrBlacklistRaw(String value) {
        setHrBlacklistRaw(activePlatform(), value);
    }

    void setHrBlacklistRaw(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "hr_blacklist"), value).apply();
    }

    List<String> jobBlacklist() {
        return splitLines(jobBlacklistRaw());
    }

    List<String> companyBlacklist() {
        return splitLines(companyBlacklistRaw());
    }

    List<String> hrBlacklist() {
        return splitLines(hrBlacklistRaw());
    }

    String defaultGreeting() {
        return defaultGreeting(activePlatform());
    }

    String defaultGreeting(Platform platform) {
        return prefs.getString(platformKey(platform, "default_greeting"), "");
    }

    private void migrateLegacyDefaultGreeting() {
        for (Platform platform : Platform.values()) {
            String key = platformKey(platform, "default_greeting");
            if (LEGACY_DEFAULT_GREETING.equals(prefs.getString(key, ""))) {
                prefs.edit().remove(key).apply();
            }
        }
    }

    void setDefaultGreeting(String value) {
        setDefaultGreeting(activePlatform(), value);
    }

    void setDefaultGreeting(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "default_greeting"), value).apply();
    }

    String resumeText() {
        return resumeText(activePlatform());
    }

    String resumeText(Platform platform) {
        return prefs.getString(platformKey(platform, "resume_text"), "");
    }

    void setResumeText(String value) {
        setResumeText(activePlatform(), value);
    }

    void setResumeText(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "resume_text"), value).apply();
    }

    boolean strictInternshipConversion() {
        return prefs.getBoolean(platformKey(activePlatform(),
                "strict_internship_conversion"), false);
    }

    void setStrictInternshipConversion(boolean strict) {
        prefs.edit().putBoolean(platformKey(activePlatform(),
                "strict_internship_conversion"), strict).apply();
    }

    boolean aiEnabled() {
        return prefs.getBoolean("ai_enabled", false);
    }

    void setAiEnabled(boolean enabled) {
        prefs.edit().putBoolean("ai_enabled", enabled).apply();
    }

    boolean dryRun() {
        return dryRun(activePlatform());
    }

    boolean dryRun(Platform platform) {
        return prefs.getBoolean(platformKey(platform, "dry_run"), true);
    }

    void setDryRun(boolean dryRun) {
        setDryRun(activePlatform(), dryRun);
    }

    void setDryRun(Platform platform, boolean dryRun) {
        prefs.edit().putBoolean(platformKey(platform, "dry_run"), dryRun).apply();
    }

    Platform activePlatform() {
        return Platform.fromName(prefs.getString("active_platform", Platform.BOSS.name()));
    }

    void setActivePlatform(Platform platform) {
        prefs.edit().putString("active_platform",
                (platform == null ? Platform.BOSS : platform).name()).apply();
    }

    String accountLabel() {
        return accountLabel(activePlatform());
    }

    String accountLabel(Platform platform) {
        return prefs.getString(platformKey(platform, "account_label"), "默认账号");
    }

    void setAccountLabel(String value) {
        setAccountLabel(activePlatform(), value);
    }

    void setAccountLabel(Platform platform, String value) {
        String safe = value == null ? "" : value.trim();
        prefs.edit().putString(platformKey(platform, "account_label"),
                safe.isEmpty() ? "默认账号" : safe).apply();
    }

    String searchKeywords() {
        return searchKeywords(activePlatform());
    }

    String searchKeywords(Platform platform) {
        return prefs.getString(platformKey(platform, "search_keywords"),
                DEFAULT_SEARCH_KEYWORDS);
    }

    void setSearchKeywords(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "search_keywords"),
                value == null ? "" : value.trim()).apply();
    }

    String searchCity() {
        return searchCity(activePlatform());
    }

    String searchCity(Platform platform) {
        return prefs.getString(platformKey(platform, "search_city"), "");
    }

    List<String> searchCities() {
        return searchCities(activePlatform());
    }

    List<String> searchCities(Platform platform) {
        return JobRules.splitCities(searchCity(platform));
    }

    void setSearchCity(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "search_city"),
                value == null ? "" : value.trim()).apply();
    }

    int graduationYear() {
        return graduationYear(activePlatform());
    }

    int graduationYear(Platform platform) {
        return prefs.getInt(platformKey(platform, "graduation_year"), 2027);
    }

    void setGraduationYear(Platform platform, int value) {
        prefs.edit().putInt(platformKey(platform, "graduation_year"),
                Math.max(2000, Math.min(2100, value))).apply();
    }

    String onsiteCities() {
        return onsiteCities(activePlatform());
    }

    String onsiteCities(Platform platform) {
        return prefs.getString(platformKey(platform, "onsite_cities"), "");
    }

    void setOnsiteCities(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "onsite_cities"),
                value == null ? "" : value.trim()).apply();
    }

    boolean latestFirst() {
        return latestFirst(activePlatform());
    }

    boolean latestFirst(Platform platform) {
        return prefs.getBoolean(platformKey(platform, "latest_first"), true);
    }

    void setLatestFirst(Platform platform, boolean enabled) {
        prefs.edit().putBoolean(platformKey(platform, "latest_first"), enabled).apply();
    }

    JobSource jobSource() {
        return jobSource(activePlatform());
    }

    JobSource jobSource(Platform platform) {
        return JobSource.fromName(
                prefs.getString(platformKey(platform, "job_source"),
                        JobSource.RECOMMEND_AND_SEARCH.name()));
    }

    void setJobSource(Platform platform, JobSource source) {
        prefs.edit().putString(platformKey(platform, "job_source"),
                (source == null ? JobSource.RECOMMEND_AND_SEARCH : source).name()).apply();
    }

    boolean applyNativeFilters() {
        return applyNativeFilters(activePlatform());
    }

    boolean applyNativeFilters(Platform platform) {
        return prefs.getBoolean(platformKey(platform, "apply_native_filters"), true);
    }

    void setApplyNativeFilters(Platform platform, boolean enabled) {
        prefs.edit().putBoolean(platformKey(platform, "apply_native_filters"), enabled).apply();
    }

    String bossJobType() {
        return bossJobType(activePlatform());
    }

    String bossJobType(Platform platform) {
        return prefs.getString(platformKey(platform, "boss_job_type"), "不限");
    }

    void setBossJobType(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "boss_job_type"),
                safeFilterValue(value)).apply();
    }

    String bossSalaryBand() {
        return bossSalaryBand(activePlatform());
    }

    String bossSalaryBand(Platform platform) {
        return prefs.getString(platformKey(platform, "boss_salary_band"), "不限");
    }

    void setBossSalaryBand(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "boss_salary_band"),
                safeFilterValue(value)).apply();
    }

    int[] bossSalaryRange(Platform platform) {
        String band = bossSalaryBand(platform);
        if ("3K以下".equals(band)) return new int[]{0, 3};
        if ("3-5K".equals(band)) return new int[]{3, 5};
        if ("5-10K".equals(band)) return new int[]{5, 10};
        if ("10-20K".equals(band)) return new int[]{10, 20};
        if ("20-50K".equals(band)) return new int[]{20, 50};
        if ("50K以上".equals(band)) return new int[]{50, 1000};
        return null;
    }

    String bossActiveFilter() {
        return bossActiveFilter(activePlatform());
    }

    String bossActiveFilter(Platform platform) {
        return prefs.getString(platformKey(platform, "boss_active_filter"), "不限");
    }

    void setBossActiveFilter(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "boss_active_filter"),
                safeFilterValue(value)).apply();
    }

    String experienceFilter() {
        return experienceFilter(activePlatform());
    }

    String experienceFilter(Platform platform) {
        return prefs.getString(platformKey(platform, "experience_filter"), "不限");
    }

    void setExperienceFilter(Platform platform, String value) {
        String safe = JobRules.safe(value);
        prefs.edit().putString(platformKey(platform, "experience_filter"),
                safe.isEmpty() ? "不限" : safe).apply();
    }

    List<String> experienceFilters() {
        return experienceFilters(activePlatform());
    }

    List<String> experienceFilters(Platform platform) {
        String raw = prefs.getString(platformKey(platform, "experience_filter"), "不限");
        if (raw.isBlank() || "不限".equals(raw)) return List.of();
        return splitCsv(raw);
    }

    void setExperienceFilters(Platform platform, List<String> values) {
        String joined = values == null || values.isEmpty() ? "不限"
                : String.join(",", values);
        prefs.edit().putString(platformKey(platform, "experience_filter"), joined).apply();
    }

    String degreeFilter() {
        return degreeFilter(activePlatform());
    }

    String degreeFilter(Platform platform) {
        return prefs.getString(platformKey(platform, "degree_filter"), "不限");
    }

    void setDegreeFilter(Platform platform, String value) {
        prefs.edit().putString(platformKey(platform, "degree_filter"),
                safeFilterValue(value)).apply();
    }

    List<String> degreeFilters() {
        return degreeFilters(activePlatform());
    }

    List<String> degreeFilters(Platform platform) {
        String raw = prefs.getString(platformKey(platform, "degree_filter"), "不限");
        if (raw.isBlank() || "不限".equals(raw)) return List.of();
        return splitCsv(raw);
    }

    void setDegreeFilters(Platform platform, List<String> values) {
        String joined = values == null || values.isEmpty() ? "不限"
                : String.join(",", values);
        prefs.edit().putString(platformKey(platform, "degree_filter"), joined).apply();
    }

    boolean notifyEnabled() {
        return prefs.getBoolean("notify_enabled", false);
    }

    void setNotifyEnabled(boolean enabled) {
        prefs.edit().putBoolean("notify_enabled", enabled).apply();
    }

    String webhookUrl() {
        return SecurePreferences.get(prefs, "notify_webhook", "");
    }

    void setWebhookUrl(String value) {
        SecurePreferences.put(prefs.edit(), "notify_webhook", value).apply();
    }

    String resumeImagePath() {
        return prefs.getString(
                platformKey(activePlatform(), "resume_image_path"), "");
    }

    void setResumeImagePath(String path) {
        prefs.edit().putString(
                platformKey(activePlatform(), "resume_image_path"),
                path == null ? "" : path).apply();
    }

    boolean sendImageResume() {
        return prefs.getBoolean(
                platformKey(activePlatform(), "send_image_resume"), false);
    }

    void setSendImageResume(boolean enabled) {
        prefs.edit().putBoolean(
                platformKey(activePlatform(), "send_image_resume"), enabled).apply();
    }

    boolean scheduleEnabled() {
        return prefs.getBoolean("schedule_enabled", false);
    }

    void setScheduleEnabled(boolean enabled) {
        prefs.edit().putBoolean("schedule_enabled", enabled).apply();
    }

    String scheduleTime() {
        String value = prefs.getString("schedule_time", "08:30");
        return ScheduleManager.isValid(value) ? value.trim() : "08:30";
    }

    void setScheduleTime(String value) {
        prefs.edit().putString("schedule_time",
                value == null ? "08:30" : value.trim()).apply();
    }

    String scheduleMode() {
        String value = prefs.getString("schedule_mode", "continuous");
        if ("daily".equalsIgnoreCase(value)) return "daily";
        if ("interval".equalsIgnoreCase(value)) return "interval";
        return "continuous";
    }

    void setScheduleMode(String value) {
        prefs.edit().putString("schedule_mode",
                value == null ? "interval" : value.trim()).apply();
    }

    int scheduleIntervalMinutes() {
        return prefs.getInt("schedule_interval_minutes", 30);
    }

    void setScheduleIntervalMinutes(int value) {
        prefs.edit().putInt("schedule_interval_minutes",
                Math.max(10, Math.min(1440, value))).apply();
    }

    String scheduleWindowStart() {
        String value = prefs.getString("schedule_window_start", "08:00");
        return ScheduleManager.isValid(value) ? value.trim() : "08:00";
    }

    void setScheduleWindowStart(String value) {
        prefs.edit().putString("schedule_window_start",
                value == null ? "08:00" : value.trim()).apply();
    }

    String scheduleWindowEnd() {
        String value = prefs.getString("schedule_window_end", "23:00");
        return ScheduleManager.isValid(value) ? value.trim() : "23:00";
    }

    void setScheduleWindowEnd(String value) {
        prefs.edit().putString("schedule_window_end",
                value == null ? "23:00" : value.trim()).apply();
    }

    long scheduleNextAt() {
        return prefs.getLong("schedule_next_at", 0L);
    }

    void setScheduleNextAt(long value) {
        prefs.edit().putLong("schedule_next_at", value).apply();
    }

    String apiBase() {
        if (prefs.contains("ai_base_url")) return prefs.getString("ai_base_url", "");
        // An old saved key with no address must never be silently sent to a new default service.
        if (prefs.contains("ai_api_key") || prefs.contains("ai_api_key__encrypted")) return "";
        return "https://api.chatnest.top/v1";
    }

    boolean allowInsecureAi() {
        return prefs.getBoolean("ai_allow_insecure_http", false);
    }

    void setAllowInsecureAi(boolean allow) {
        prefs.edit().putBoolean("ai_allow_insecure_http", allow).apply();
    }

    String apiKey() {
        return SecurePreferences.get(prefs, "ai_api_key", "");
    }

    String apiModel() {
        return prefs.getString("ai_model", "");
    }

    String aiPrompt() {
        return prefs.getString("ai_prompt", "");
    }

    void setAiPrompt(String prompt) {
        prefs.edit().putString("ai_prompt",
                prompt == null ? "" : prompt.trim()).apply();
    }

    String fallbackApiBase() {
        return prefs.getString("ai_fallback_base_url", "");
    }

    String fallbackApiKey() {
        return SecurePreferences.get(prefs, "ai_fallback_api_key", "");
    }

    String fallbackApiModel() {
        return prefs.getString("ai_fallback_model", "");
    }

    void setAiConfig(String baseUrl, String apiKey, String model) {
        setAiConfig(baseUrl, apiKey, model,
                fallbackApiBase(), fallbackApiKey(), fallbackApiModel());
    }

    void setAiConfig(String baseUrl, String apiKey, String model,
                     String fallbackBaseUrl, String fallbackApiKey, String fallbackModel) {
        SharedPreferences.Editor editor = prefs.edit()
                .putString("ai_base_url", baseUrl == null ? "" : baseUrl.trim())
                .putString("ai_model", model == null ? "" : model.trim())
                .putString("ai_fallback_base_url",
                        fallbackBaseUrl == null ? "" : fallbackBaseUrl.trim())
                .putString("ai_fallback_model",
                        fallbackModel == null ? "" : fallbackModel.trim());
        SecurePreferences.put(editor, "ai_api_key", apiKey);
        SecurePreferences.put(editor, "ai_fallback_api_key", fallbackApiKey);
        editor.apply();
    }

    private static List<String> splitCsv(String raw) {
        List<String> values = new ArrayList<>();
        if (raw == null) return values;
        for (String value : raw.split("[,，]")) {
            String trimmed = value.trim();
            if (!trimmed.isEmpty()) values.add(trimmed);
        }
        return values;
    }

    private static List<String> splitLines(String raw) {
        List<String> values = new ArrayList<>();
        if (raw == null) return values;
        for (String value : raw.split("[\\n,，]")) {
            String trimmed = value.trim();
            if (!trimmed.isEmpty()) values.add(trimmed);
        }
        return values;
    }

    private static String safeFilterValue(String value) {
        String safe = JobRules.safe(value);
        return safe.isEmpty() ? "不限" : safe;
    }

    private String platformKey(Platform platform, String key) {
        Platform value = platform == null ? Platform.BOSS : platform;
        String base = basePlatformKey(value, key);
        if ("account_label".equals(key)) return base;
        String account = prefs.getString(
                basePlatformKey(value, "account_label"), "默认账号");
        return profileKey(base, account);
    }

    private static String basePlatformKey(Platform platform, String key) {
        return platform == Platform.BOSS ? key : "platform_" + platform.name() + "_" + key;
    }

    private static String profileKey(String base, String account) {
        String label = JobRules.safe(account);
        if (label.isEmpty()) label = "默认账号";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(label.getBytes(StandardCharsets.UTF_8));
            StringBuilder suffix = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                suffix.append(String.format("%02x", hash[i]));
            }
            return base + "__account_" + suffix;
        } catch (Exception ignored) {
            return base + "__account_" + Integer.toHexString(label.hashCode());
        }
    }

    private void migrateLegacySettings() {
        if (prefs.getBoolean(KEY_ACCOUNT_MIGRATION, false)) return;
        SharedPreferences.Editor editor = null;
        for (Platform platform : Platform.values()) {
            String account = prefs.getString(
                    basePlatformKey(platform, "account_label"), "默认账号");
            for (String key : ACCOUNT_KEYS) {
                String legacy = basePlatformKey(platform, key);
                String scoped = profileKey(legacy, account);
                if (prefs.contains(scoped) || !prefs.contains(legacy)) continue;
                Object value = prefs.getAll().get(legacy);
                if (editor == null) editor = prefs.edit();
                if (value instanceof String) {
                    editor.putString(scoped, (String) value);
                } else if (value instanceof Integer) {
                    editor.putInt(scoped, (Integer) value);
                } else if (value instanceof Long) {
                    editor.putLong(scoped, (Long) value);
                } else if (value instanceof Boolean) {
                    editor.putBoolean(scoped, (Boolean) value);
                }
            }
        }
        if (editor == null) editor = prefs.edit();
        editor.putBoolean(KEY_ACCOUNT_MIGRATION, true).apply();
    }

    private void migrateDefaultHrWhitelist() {
        SharedPreferences.Editor editor = null;
        for (Platform platform : Platform.values()) {
            String key = platformKey(platform, "hr_whitelist");
            if (!prefs.contains(key)) continue;
            if (!LEGACY_HR_WHITELIST.equals(prefs.getString(key, ""))) continue;
            if (editor == null) editor = prefs.edit();
            editor.putString(key, DEFAULT_HR_WHITELIST);
        }
        if (editor != null) editor.apply();
    }

    private void migrateLegacySearchKeywords() {
        String marker = platformKey(activePlatform(), "search_keywords_old_project_v1");
        if (prefs.getBoolean(marker, false)) return;
        String key = platformKey(activePlatform(), "search_keywords");
        String current = prefs.getString(key, DEFAULT_SEARCH_KEYWORDS);
        SharedPreferences.Editor editor = prefs.edit();
        if (!prefs.contains(key) || current.isBlank()
                || LEGACY_SEARCH_KEYWORDS.equals(current.trim())) {
            editor.putString(key, DEFAULT_SEARCH_KEYWORDS);
        }
        editor.putBoolean(marker, true).apply();
    }
}

package com.getjobs.mobile;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.Rect;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BossAccessibilityService extends AccessibilityService {
    private static final String BOSS_PACKAGE = "com.hpbr.bosszhipin";
    private static final String TAG = "BossAssistant";
    private static final String ACTION_STOP_RUN = "com.getjobs.mobile.action.STOP_RUN";
    private static final String RUN_NOTIFICATION_CHANNEL = "job_assistant_active_run";
    private static final int RUN_NOTIFICATION_ID = 7401;
    private static final long INSPECT_DELAY_MS = 1_200L;
    private static final long MIN_INSPECT_INTERVAL_MS = 2_200L;
    private static final long ACTION_DELAY_MS = 1500L;
    private static final long DETAIL_STABLE_MS = 1200L;
    private static final int DETAIL_DWELL_MIN_MS = 2500;
    private static final int DETAIL_DWELL_JITTER_MS = 1500;
    private static final long CHAT_OPEN_TIMEOUT_MS = 25_000L;
    private static final long MESSAGE_CONFIRM_TIMEOUT_MS = 25_000L;
    private static final long SOURCE_SCAN_TIMEOUT_MS = 20L * 60L * 1000L;
    private static final long AI_REQUEST_TIMEOUT_MS = 240_000L;
    private static final int MAX_LIST_SWIPES_PER_SOURCE = 120;
    private static final int MAX_ACTIONS_PER_RUN = 500;

    private static final int MAX_HOME_RECOMMEND_PER_TYPE = 8;

    private static final int MAX_SEARCH_JOBS_PER_ROUND = 10;
    private static final long SEARCH_PAGE_TIMEOUT_MS = 20_000L;

    private enum State {
        SCANNING, WAITING_SEARCH, WAITING_CITY, WAITING_DETAIL, WAITING_AI,
        WAITING_DELIVERY, WAITING_GREETING, WAITING_CHAT,
        WAITING_NATIVE_FILTER,
        WAITING_IMAGE_LAUNCH, WAITING_IMAGE_MENU, WAITING_IMAGE_GALLERY,
        WAITING_IMAGE_CONFIRM, RETURNING, RESTING
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<String> sessionCardKeys = new HashSet<>();
    private final List<String> searchKeywordQueue = new ArrayList<>();

    private AppSettings settings;
    private JobStore store;
    private AiClient aiClient;
    private WindowManager windowManager;
    private LinearLayout panel;
    private LinearLayout panelControls;
    private TextView panelStatus;
    private WindowManager.LayoutParams panelParams;
    private boolean panelExpanded;
    private boolean controlReceiverRegistered;
    private String lastNotificationSignature = "";
    private MediaSession runMediaSession;
    private final BroadcastReceiver controlReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && ACTION_STOP_RUN.equals(intent.getAction())) {
                stopSafely("用户手动停止");
            }
        }
    };
    private PowerManager.WakeLock wakeLock;
    private String lastInspectDiagnostic = "";
    private String lastPageDiagnostic = "";

    private State state = State.SCANNING;
    private boolean inspectScheduled;
    private boolean aiBusy;
    private int aiRequestGeneration;
    private boolean pendingAiApproved;
    private boolean imageBusy;
    private boolean greetingAttempted;
    private boolean sendAndChatAttempted;
    private boolean deliveryTextConfirmed;
    private boolean detailExpanded;
    private int deliveryButtonMisses;
    private boolean imageFlowStarted;
    private boolean observedRunning;
    private long aiUnavailableUntil;
    private int unknownSamples;
    private long unknownSinceMs;
    private int mainTabRecoveryAttempts;
    private int actions;
    private int processedJobs;
    private int emptyScrolls;
    private int listSwipes;
    private int latestRecoverySwipes;
    private boolean latestResetForRun;
    private boolean searchAppliedForRun;
    private boolean searchSubmitted;
    private boolean searchLatestApplied;
    private long searchSortRequestedAt;
    private int searchLatestTapCount;
    private boolean cityAppliedForRun;
    private boolean citySearchEntered;
    private boolean cityConfirmClicked;
    private int cityPhase;
    private long cityLookupStartedAt;
    private int cityEntryRecoveryAttempts;
    private boolean searchPhaseStarted;
    private int homeRecommendInternClicked;
    private int homeRecommendNonInternClicked;
    private int searchRoundProcessed;
    private int searchActivationAttempts;
    private boolean homeSourceReady;
    private boolean homeExhausted;
    private boolean homeNativeFilterApplied;
    private boolean searchNativeFilterApplied;
    private boolean nativeFilterVerified;
    private int nativeFilterVerifyAttempts;
    private boolean nativeFilterIsSearch;
    private String appliedNativeFilterFingerprint = "";
    private long appliedNativeFilterAt;
    private int nativeFilterStep;
    private int nativeFilterMisses;
    private int nativeFilterEntryRetries;
    private long nativeFilterStartedAt;
    private long nativeFilterLastMissAt;
    private String nativeFilterPendingCategory = "";
    private boolean nativeFilterCategoryRequested;
    private final NativeFilterRecovery nativeFilterRecovery = new NativeFilterRecovery();
    private final Set<String> nativeFilterSelectedValues = new HashSet<>();
    private int sessionDelivered;
    private int roundDelivered;
    private int roundFiltered;
    private int roundFailed;
    private int roundUnknown;
    private int consecutiveEmptyRounds;
    private boolean roundSummarySent;
    private boolean quotaWarningSent;
    private boolean restPending;
    private long runStartedAt;
    private boolean continuousCycleRestart;
    private boolean recoveryWait;
    private long restUntil;
    private int recoverableWaitCount;
    private int unknownRecoveryAttempts;
    private String handledIdentity = "";
    private String pendingIdentity = "";
    private String pendingTitle = "";
    private String pendingCompany = "";
    private String pendingSalary = "";
    private String pendingHrActive = "";
    private String pendingJd = "";
    private String pendingGreeting = "";
    private String pendingGreetingSource = "";
    private String currentListTitle = "";
    private String currentListCompany = "";
    private String currentListSalary = "";
    private String currentListActive = "";
    private long chatOpenedAt;
    private long detailOpenedAt;
    private String detailObservationKey = "";
    private long detailObservationSince;
    private int detailDwellMs;
    private long deliverySentAt;
    private long imagePickerStartedAt;
    private long searchStartedAt;
    private long sourceScanStartedAt;
    private int searchKeywordCursor = -1;
    private String currentSearchKeyword = "";
    private final List<String> searchCityQueue = new ArrayList<>();
    private int searchCityCursor = -1;
    private String currentSearchCity = "";
    private long cityStartedAt;
    private long lastInspectAt;
    private long nonBossForegroundSince;

    private final Runnable periodicTick = new Runnable() {
        @Override
        public void run() {
            inspectActiveWindow();
            updatePanel();
            handler.postDelayed(this, 2_500L);
        }
    };

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        settings = new AppSettings(this);
        store = new JobStore(this);
        aiClient = new AiClient(settings);
        aiClient.seedRecentGreetings(store.recentGreetings(
                settings.activePlatform().name(), settings.accountLabel(), 20));
        createRunNotificationChannel();
        registerControlReceiver();
        if (settings.isRunning() && settings.sessionStartedAt() <= 0L) {
            settings.startSession(System.currentTimeMillis());
        }
        updateWakeLock(settings.isRunning());
        handler.post(periodicTick);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        if (!BOSS_PACKAGE.contentEquals(event.getPackageName())) return;
        scheduleInspect();
    }

    @Override
    public void onInterrupt() {
        stopSafely("无障碍服务被系统中断");
    }

    @Override
    public void onDestroy() {
        releaseWakeLock();
        handler.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        removePanel();
        unregisterControlReceiver();
        cancelRunNotification();
        releaseRunMediaSession();
        super.onDestroy();
    }

    private void scheduleInspect() {
        if (inspectScheduled) return;
        inspectScheduled = true;
        long earliest = lastInspectAt + MIN_INSPECT_INTERVAL_MS;
        long delay = Math.max(INSPECT_DELAY_MS, earliest - System.currentTimeMillis());
        handler.postDelayed(() -> {
            inspectScheduled = false;
            inspectActiveWindow();
        }, delay);
    }

    private void inspectActiveWindow() {
        long inspectNow = System.currentTimeMillis();
        if (inspectNow - lastInspectAt < 250L) return;
        lastInspectAt = inspectNow;
        if (settings == null) return;
        AccessibilityNodeInfo foreground = getRootInActiveWindow();
        String foregroundPackage = foreground == null || foreground.getPackageName() == null
                ? "" : foreground.getPackageName().toString();
        if (settings.isRunning() && isSystemShadeExpanded()) {
            nonBossForegroundSince = 0L;
            settings.setStep("通知栏已打开，BOSS 自动化暂停");
            handler.postDelayed(this::inspectActiveWindow, 1000L);
            return;
        }
        String diagnostic = state + "|" + foregroundPackage + "|"
                + (settings.isRunning() ? "running" : "stopped");
        if (!diagnostic.equals(lastInspectDiagnostic)) {
            lastInspectDiagnostic = diagnostic;
            Log.i(TAG, "inspect state=" + state + " fg=" + foregroundPackage
                    + " running=" + settings.isRunning() + " step=" + settings.step());
        }
        if (getPackageName().equals(foregroundPackage)) {
            nonBossForegroundSince = 0L;
            if (!shouldPauseForAssistantForeground(settings.isRunning(), true)) {
                observedRunning = false;
                if (settings.step().contains("助手页面已打开")) {
                    settings.setStep(settings.status());
                }
                // 未运行时不能写“暂停”步骤，也不能吞掉到点的定时启动。
                maybeStartScheduledRun();
                return;
            }
            settings.setStep("助手页面已打开，BOSS 操作暂停；返回 BOSS 后继续");
            handler.postDelayed(this::inspectActiveWindow, 1500L);
            return;
        }
        if (settings.activePlatform() != Platform.BOSS) {
            if (settings.isRunning()) {
                stopSafely("当前平台尚未接入，BOSS 服务已停止");
            }
            return;
        }
        if (!settings.isRunning() && maybeStartScheduledRun()) return;
        if (settings.isRunning() && !observedRunning) {
            resetSession();
            observedRunning = true;
            settings.setStatus("任务状态恢复，重新进入 BOSS 首页岗位流");
            setStep("正在返回 BOSS 首页岗位流");
            launchBoss();
            handler.postDelayed(this::inspectActiveWindow, 1600L);
            return;
        }
        observedRunning = settings.isRunning();
        updateWakeLock(settings.isRunning());
        if (!settings.isRunning()) {
            restPending = false;
            return;
        }
        if (restPending) {
            startBatchRest();
            return;
        }
        if (state == State.RESTING) {
            if (System.currentTimeMillis() < restUntil) return;
            if (recoveryWait) {
                recoveryWait = false;
                state = State.SCANNING;
                setStep("限流等待结束，恢复扫描");
                launchBoss();
                return;
            }
            if (continuousCycleRestart) {
                continuousCycleRestart = false;
                restartContinuousCycle();
                return;
            }
            state = State.SCANNING;
            setStep("批次休息结束，继续扫描岗位");
        }
        AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
        String activePackage = activeRoot == null || activeRoot.getPackageName() == null
                ? "" : activeRoot.getPackageName().toString();
        if (!activePackage.isBlank() && !BOSS_PACKAGE.equals(activePackage)) {
            if (nonBossForegroundSince == 0L) {
                nonBossForegroundSince = System.currentTimeMillis();
            } else if (System.currentTimeMillis() - nonBossForegroundSince > 3000L) {
                nonBossForegroundSince = 0L;
                setStep("BOSS 不在前台，正在恢复 BOSS");
                launchBoss();
            }
            handler.postDelayed(this::inspectActiveWindow, 1500L);
            return;
        }
        nonBossForegroundSince = 0L;
        if (aiBusy || imageBusy) return;
        if (searchAppliedForRun && settings.latestFirst() && !searchLatestApplied) {
            AccessibilityNodeInfo latestSort = findSearchLatestSortOption(activeRoot);
            if (latestSort == null) latestSort = findSearchLatestSortOptionAcrossWindows();
            if (latestSort != null && tapNodeCenter(latestSort)) {
                searchLatestApplied = true;
                settings.setLatestApplied(true);
                state = State.SCANNING;
                setStep("搜索结果切换为“最新优先”");
                handler.postDelayed(this::inspectActiveWindow, 1800L);
                return;
            }
            if (searchSortRequestedAt > 0L
                    && System.currentTimeMillis() - searchSortRequestedAt >= 800L) {
                int screenBottom = getResources().getDisplayMetrics().heightPixels;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
                    screenBottom = windowManager.getCurrentWindowMetrics().getBounds().bottom;
                }
                int tapY = screenBottom - dp(132);
                Log.i(TAG, "sort fallback y=" + tapY + " screenBottom=" + screenBottom);
                if (tap(dp(50), tapY)) {
                    searchSortRequestedAt = 0L;
                    searchLatestApplied = true;
                    settings.setLatestApplied(true);
                    state = State.SCANNING;
                    setStep("搜索结果切换为“最新优先”");
                    handler.postDelayed(this::inspectActiveWindow, 1800L);
                    return;
                }
            }
        }
        AccessibilityNodeInfo sortMenuRoot = isSearchSortMenu(activeRoot)
                ? activeRoot : findSearchSortMenuRoot();
        if (sortMenuRoot != null && searchAppliedForRun && settings.latestFirst()) {
            handleSearchSortMenu(sortMenuRoot);
            return;
        }
        if (searchAppliedForRun && settings.latestFirst()
                && findBossTextAcrossWindows("排序") != null) {
            AccessibilityNodeInfo latest = findBossTextAcrossWindows("最新优先");
            if (latest != null && clickNode(latest)) {
                searchLatestApplied = true;
                settings.setLatestApplied(true);
                state = State.SCANNING;
                setStep("搜索结果切换为“最新优先”");
                handler.postDelayed(this::inspectActiveWindow, 1800L);
                return;
            }
        }
        AccessibilityNodeInfo root = getBossRoot();
        if (root == null) return;
        String pageDiagnostic = state + "|" + isSearchPage(root) + "|"
                + isCitySelectorPage(root) + "|" + isNativeFilterPage(root) + "|"
                + isDetailPageFast(root) + "|" + isListPageFast(root);
        if (!pageDiagnostic.equals(lastPageDiagnostic)) {
            lastPageDiagnostic = pageDiagnostic;
            Log.i(TAG, "page state=" + state
                    + " search=" + isSearchPage(root)
                    + " city=" + isCitySelectorPage(root)
                    + " nativeFilter=" + isNativeFilterPage(root)
                    + " detail=" + isDetailPageFast(root)
                    + " list=" + isListPageFast(root));
        }
        if (nativeFilterRecovery.isReopening()) {
            if (nativeFilterRecovery.closeTimedOut(System.currentTimeMillis())) {
                stopSafely("筛选恢复失败：未能关闭面板或返回岗位列表，已停止");
            } else if (isNativeFilterPage(root) || !isListPageFast(root)
                    || isDetailPageFast(root)) {
                handler.postDelayed(this::inspectActiveWindow, 1000L);
            } else {
                openNativeFilter(root, nativeFilterIsSearch);
            }
            return;
        }
        if (isCitySelectorPage(root)) {
            if (state != State.WAITING_CITY) {
                state = State.WAITING_CITY;
                cityPhase = 1;
                citySearchEntered = false;
                cityConfirmClicked = false;
                cityStartedAt = System.currentTimeMillis();
                setStep("接管残留的 BOSS 城市筛选页");
            }
            handleCitySelector(root);
            return;
        }
        if (isNativeFilterPage(root)) {
            if (state == State.WAITING_NATIVE_FILTER) {
                handleNativeFilterPage(root);
            } else {
                // 服务或 BOSS 被系统重启后，状态机会丢失；退出残留筛选页以恢复扫描。
                performGlobalAction(GLOBAL_ACTION_BACK);
                setStep("恢复：退出上次未完成的 BOSS 筛选页");
                handler.postDelayed(this::inspectActiveWindow, 1000L);
            }
            return;
        }

        JobSource source = settings.jobSource();
        if ((source == JobSource.HOME_RECOMMEND || source == JobSource.HOME_LATEST)
                && (isSearchPage(root) || findById(root, "tv_search_hint") != null
                || isSearchResultPage(root))) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            setStep("返回 BOSS 首页岗位流");
            handler.postDelayed(this::inspectActiveWindow, 1200L);
            return;
        }

        String pageText = treeText(root);
        String hardStopEvidence = hardStopEvidence(safetyPageText(root));
        if (!hardStopEvidence.isBlank()) {
            Log.w(TAG, "BOSS safety stop state=" + state + " prompt=" + hardStopEvidence);
            stopForManualAction("检测到 BOSS 验证或限制提示：" + hardStopEvidence + "，已停止");
            return;
        }
        if (isBossLiveRoomPage(root, pageText)) {
            handleBossLiveRoomPage(root);
            return;
        }
        if ((state == State.SCANNING || state == State.RETURNING)
                && !searchAppliedForRun && isDetailPage(root, pageText)) {
            unknownSamples = 0;
            unknownSinceMs = 0L;
            performGlobalAction(GLOBAL_ACTION_BACK);
            setStep("启动恢复：退出残留岗位详情");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }

        // 列表页优先用少量控件 ID 判断，避免每次内容变化都遍历整棵页面树。
        if ((state == State.SCANNING || state == State.RETURNING)
                && isListPageFast(root) && !isDetailPageFast(root)
                && !isSearchPage(root, pageText)) {
            handleListPage(root);
            return;
        }

        if (isLoginPage(pageText)) {
            stopForManualAction("BOSS 登录已失效，请完成登录后重新开始");
            return;
        }
        if (isTransientRateLimitPage(pageText)) {
            beginTransientRecovery("BOSS 操作频繁或访问受限");
            return;
        }
        if (state == State.WAITING_CITY && isCitySelectorPage(root)) {
            handleCitySelector(root);
            return;
        }
        if (state == State.WAITING_CITY && isSearchResultPage(root)) {
            cityAppliedForRun = true;
            citySearchEntered = false;
            cityConfirmClicked = false;
            cityPhase = 0;
            state = State.SCANNING;
            settings.setLatestApplied(false);
            setStep("城市筛选已应用，重新选择最新优先");
            handler.postDelayed(this::inspectActiveWindow, 1200L);
            return;
        }
        if (state == State.WAITING_CITY && cityConfirmClicked) {
            if (isListPageFast(root) && !isCitySelectorPage(root)) {
                cityConfirmClicked = false;
                cityPhase = 0;
                cityAppliedForRun = true;
                state = State.SCANNING;
                setStep("城市筛选已应用：" + activeSearchCity());
                handler.postDelayed(this::inspectActiveWindow, 1200L);
                return;
            }
            if (System.currentTimeMillis() - cityStartedAt > 20000L) {
                stopSafely("城市筛选结果加载超时，已停止");
                return;
            }
            handler.postDelayed(this::inspectActiveWindow, 800L);
            return;
        }
        if (isSearchSortMenu(root) && searchAppliedForRun && settings.latestFirst()) {
            handleSearchSortMenu(root);
            return;
        }
        if (isSearchPage(root, pageText) && (state == State.WAITING_SEARCH
                || state == State.SCANNING
                && (settings.jobSource() == JobSource.SEARCH
                || settings.jobSource() == JobSource.RECOMMEND_AND_SEARCH
                && (searchAppliedForRun || searchPhaseStarted)))) {
            state = State.WAITING_SEARCH;
            searchAppliedForRun = true;
            searchPhaseStarted = true;
            if (searchStartedAt == 0L) searchStartedAt = System.currentTimeMillis();
            handleSearchPage(root);
            return;
        }
        if (state == State.WAITING_SEARCH && isSearchResultPage(root)) {
            state = State.SCANNING;
            searchSubmitted = false;
            searchStartedAt = 0;
            settings.setLatestApplied(false);
            setStep("BOSS 搜索结果已加载，开始筛选岗位");
            handler.postDelayed(this::inspectActiveWindow, 1200L);
            return;
        }
        if (isImagePickerPage(root, pageText) && isImageFlowState()) {
            handleImagePickerPage(root);
            return;
        }
        if (isChatPage(root, pageText)) {
            handleChatPage(root, pageText);
            return;
        }
        if (isDetailPage(root, pageText)) {
            handleDetailPage(root, pageText);
            return;
        }
        if (isListPage(root, pageText)) {
            handleListPage(root);
            return;
        }
        handleUnknownPage(root, pageText);
    }

    private boolean isSystemShadeExpanded() {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int minimumWidth = Math.round(metrics.widthPixels * 0.75f);
        int minimumHeight = Math.round(metrics.heightPixels * 0.45f);
        Rect bounds = new Rect();
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window == null || !window.isActive()) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null) continue;
            String packageName = root.getPackageName().toString().toLowerCase(Locale.ROOT);
            if (!packageName.contains("systemui")) continue;
            window.getBoundsInScreen(bounds);
            if (bounds.width() >= minimumWidth && bounds.height() >= minimumHeight) {
                return true;
            }
        }
        return false;
    }

    private AccessibilityNodeInfo getBossRoot() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        AccessibilityNodeInfo focused = null;
        AccessibilityNodeInfo special = null;
        AccessibilityNodeInfo best = null;
        int bestArea = -1;
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null
                    || !BOSS_PACKAGE.contentEquals(root.getPackageName())) continue;
            boolean specialPage = isNativeFilterPage(root) || isCitySelectorPage(root)
                    || (findById(root, "tv_search_box") != null
                    && findById(root, "btn_confirm") != null);
            if (window.isFocused()) {
                focused = root;
            } else if (specialPage && special == null) {
                special = root;
            }
            Rect bounds = new Rect();
            root.getBoundsInScreen(bounds);
            int area = bounds.width() * bounds.height();
            if (root.isVisibleToUser() && area > bestArea) {
                best = root;
                bestArea = area;
            }
        }
        if (active != null && active.getPackageName() != null
                && BOSS_PACKAGE.contentEquals(active.getPackageName())) {
            return active;
        }
        if (focused != null) return focused;
        if (special != null) return special;
        return best;
    }

    private boolean isBossForeground() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        return active != null && active.getPackageName() != null
                && BOSS_PACKAGE.contentEquals(active.getPackageName());
    }

    private void handleListPage(AccessibilityNodeInfo root) {
        unknownSamples = 0;
        unknownSinceMs = 0L;
        unknownRecoveryAttempts = 0;
        mainTabRecoveryAttempts = 0;
        if (state == State.WAITING_DETAIL) {
            if (System.currentTimeMillis() - detailOpenedAt < 30_000L) {
                // 卡片点击后 BOSS 会短暂保留列表页，此时不能重新执行首页导航。
                handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
                return;
            }
            state = State.SCANNING;
            setStep("岗位详情未打开，继续下一项");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        if (state == State.WAITING_DELIVERY || state == State.WAITING_CHAT) {
            long openedAt = chatOpenedAt > 0L ? chatOpenedAt : detailOpenedAt;
            if (System.currentTimeMillis() - openedAt > CHAT_OPEN_TIMEOUT_MS) {
                recordDeliveryUnknown("点击沟通后未进入聊天页，页面仍在岗位列表");
                returnToList("沟通页面未出现，切换下一个岗位");
            } else {
                setStep("等待 BOSS 打开沟通页面");
                handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            }
            return;
        }
        if (state != State.SCANNING && state != State.RETURNING) {
            // 搜索、原生筛选、聊天等页面切换期间仍可能短暂显示旧列表。
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        if (state == State.RETURNING) {
            state = State.SCANNING;
            pendingIdentity = "";
        }
        currentListTitle = "";
        currentListCompany = "";
        currentListSalary = "";
        currentListActive = "";
        JobSource source = settings.jobSource();
        boolean searchResults = isSearchResultPage(root)
                || (settings.jobSource() == JobSource.SEARCH && searchAppliedForRun
                && !findNodesById(root, "tv_position_name").isEmpty());
        if (!searchResults && source == JobSource.SEARCH
                && (isSearchPage(root) || findById(root, "tv_search_hint") != null)
                && System.currentTimeMillis() - runStartedAt < 20_000L) {
            setStep("等待 BOSS 搜索结果加载");
            handler.postDelayed(this::inspectActiveWindow, 1500L);
            return;
        }
        if (searchResults) searchPhaseStarted = true;
        if (!searchResults && (source == JobSource.SEARCH
                || (source == JobSource.RECOMMEND_AND_SEARCH && homeExhausted))) {
            if (!openSearchFromList(root)) {
                if (latestRecoverySwipes < 2) {
                    latestRecoverySwipes++;
                    swipeListToTop();
                    setStep("回到岗位列表顶部查找搜索入口 "
                            + latestRecoverySwipes + "/2");
                    handler.postDelayed(this::inspectActiveWindow, 1400L);
                    return;
                }
                stopSafely("未找到 BOSS 搜索入口，已停止");
            }
            return;
        }
        if (searchResults && (source == JobSource.HOME_RECOMMEND
                || source == JobSource.HOME_LATEST)) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            setStep("当前是搜索结果，正在返回首页岗位流");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        if (searchResults) {
            searchAppliedForRun = true;
            searchPhaseStarted = true;
            if (settings.jobSource() == JobSource.RECOMMEND_AND_SEARCH) {
                cityAppliedForRun = true;
            }
            if (!applySearchCity(root)) return;
            if (settings.applyNativeFilters() && searchNativeFilterApplied) {
                maybeReuseNativeFilter(root, true);
                if (!settings.isRunning()) return;
            }
            if (settings.applyNativeFilters() && !searchNativeFilterApplied) {
                if (!openNativeFilter(root, true)) return;
                return;
            }
            if (settings.latestFirst() && !applySearchLatest(root)) return;
        } else {
            if (!applySearchCity(root)) return;
            if (source == JobSource.HOME_LATEST) {
                if (settings.latestFirst() && !applyNormalLatest(root)) return;
            } else if (!applyHomeRecommendTab(root)) {
                return;
            }
            if (settings.applyNativeFilters() && homeNativeFilterApplied) {
                maybeReuseNativeFilter(root, false);
                if (!settings.isRunning()) return;
            }
            if (settings.applyNativeFilters() && !homeNativeFilterApplied) {
                if (!openNativeFilter(root, false)) return;
                return;
            }
        }
        if (!settings.latestFirst()) {
            settings.setLatestApplied(false);
        }

        if (!canProcessAnother()) return;
        if (listSwipes >= MAX_LIST_SWIPES_PER_SOURCE
                || System.currentTimeMillis() - sourceScanStartedAt > SOURCE_SCAN_TIMEOUT_MS) {
            finishCurrentSource("本轮扫描达到滑动或时间安全上限");
            return;
        }
        AccessibilityNodeInfo candidate = findNextListJob(root);
        if (candidate == null) {
            if (findNodesById(root, "tv_position_name", "job_title", "position_name").isEmpty()
                    && System.currentTimeMillis() - runStartedAt < 20_000L) {
                setStep("等待 BOSS 岗位卡片加载");
                handler.postDelayed(this::inspectActiveWindow, 2000L);
                return;
            }
            emptyScrolls++;
            if (emptyScrolls >= 3) {
                finishCurrentSource("当前来源已扫描完");
                return;
            }
            swipeList();
            setStep("当前屏已处理完，继续下滑（" + emptyScrolls + "/3）");
            handler.postDelayed(this::inspectActiveWindow, 2200L);
            return;
        }
        emptyScrolls = 0;
        latestRecoverySwipes = 0;

        String title = nodeText(candidate);
        if (title.isBlank()) {
            swipeList();
            return;
        }
        currentListTitle = title;
        AccessibilityNodeInfo jobCard = findJobCard(candidate);
        currentListCompany = textById(jobCard, "tv_company_name");
        currentListSalary = textById(jobCard, "tv_salary_statue");
        currentListActive = textById(jobCard, "tv_active_status");
        if (currentListActive.isBlank()) {
            currentListActive = JobRules.extractActiveStatus(treeText(jobCard));
        }

        // 首页推荐多样性保护：BOSS推荐算法会学习点击偏好，
        // 若某类岗位点击过多会导致推荐越来越窄（如实习挤占校招）。
        // 对含"实习"关键词的岗位与不含的各设独立上限，两边到上限才切搜索。
        if (!searchPhaseStarted && currentActualJobSource() == JobSource.HOME_RECOMMEND) {
            boolean isIntern = currentListTitle.toLowerCase().contains("实习")
                    || currentListTitle.contains("實習");
            if (isIntern && homeRecommendInternClicked >= MAX_HOME_RECOMMEND_PER_TYPE) {
                finishCurrentSource("首页推荐实习岗位已达上限，切换关键词搜索补校招/其他");
                return;
            }
            if (!isIntern && homeRecommendNonInternClicked >= MAX_HOME_RECOMMEND_PER_TYPE) {
                finishCurrentSource("首页推荐非实习岗位已达上限，切换关键词搜索补实习");
                return;
            }
        }

        // 搜索阶段限制：搜10个就回推荐，不把当前城市搜干。
        if (searchPhaseStarted && searchRoundProcessed >= MAX_SEARCH_JOBS_PER_ROUND) {
            finishCurrentSource("搜索已处理" + MAX_SEARCH_JOBS_PER_ROUND + "个岗位，返回首页推荐");
            return;
        }

        sessionCardKeys.add(listCardKey(candidate));
        detailObservationKey = "";
        detailObservationSince = 0L;
        detailDwellMs = DETAIL_DWELL_MIN_MS
                + new java.util.Random().nextInt(DETAIL_DWELL_JITTER_MS + 1);
        state = State.WAITING_DETAIL;

        if (!searchPhaseStarted && currentActualJobSource() == JobSource.HOME_RECOMMEND) {
            boolean isIntern = currentListTitle.toLowerCase().contains("实习")
                    || currentListTitle.contains("實習");
            if (isIntern) {
                homeRecommendInternClicked++;
            } else {
                homeRecommendNonInternClicked++;
            }
        }
        if (searchPhaseStarted) {
            searchRoundProcessed++;
        }

        detailOpenedAt = System.currentTimeMillis();
        setStep("打开岗位：" + title);
        if (!clickJobCard(candidate)) {
            state = State.SCANNING;
            setStep("岗位卡片点击失败：" + title);
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
        }
    }

    static boolean shouldPauseForAssistantForeground(boolean running, boolean assistantForeground) {
        return running && assistantForeground;
    }

    private JobSource currentActualJobSource() {
        JobSource configured = settings.jobSource();
        if (configured == JobSource.RECOMMEND_AND_SEARCH) {
            return searchPhaseStarted ? JobSource.SEARCH : JobSource.HOME_RECOMMEND;
        }
        return configured;
    }

    private String currentActualSearchKeyword() {
        return currentActualJobSource() == JobSource.SEARCH
                ? JobRules.safe(currentSearchKeyword) : "";
    }

    private boolean openSearchFromList(AccessibilityNodeInfo root) {
        if (searchAppliedForRun) return true;
        AccessibilityNodeInfo searchEntry = findHomeSearchEntry(root);
        if (searchEntry == null || !clickNode(searchEntry)) {
            Log.w(TAG, "openSearch failed node=" + (searchEntry == null ? "none" : "present"));
            return false;
        }
        Log.i(TAG, "openSearch clicked");
        searchAppliedForRun = true;
        searchSubmitted = false;
        searchLatestApplied = false;
        searchLatestTapCount = 0;
        cityEntryRecoveryAttempts = 0;
        searchStartedAt = System.currentTimeMillis();
        sourceScanStartedAt = System.currentTimeMillis();
        listSwipes = 0;
        searchPhaseStarted = true;
        searchActivationAttempts = 0;
        if (settings.jobSource() == JobSource.RECOMMEND_AND_SEARCH) {
            cityAppliedForRun = true;
        }
        state = State.WAITING_SEARCH;
        settings.setLatestApplied(false);
        latestResetForRun = false;
        setStep("打开 BOSS 关键词搜索：" + currentSearchKeyword);
        handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
        return true;
    }

    private AccessibilityNodeInfo findHomeSearchEntry(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo search = findById(root, "ivSearch");
        if (search != null) return search;
        // ly_menu 包含求职期望和搜索两个按钮，本身不可点击。
        // 只在该容器内部选择最右侧的图标，避免点击左侧的期望入口。
        AccessibilityNodeInfo menu = findById(root, "ly_menu");
        if (menu != null) {
            int rightmost = Integer.MIN_VALUE;
            for (AccessibilityNodeInfo icon : findNodesById(menu, "img_icon")) {
                Rect bounds = new Rect();
                icon.getBoundsInScreen(bounds);
                if (icon.isEnabled() && bounds.width() > 0 && bounds.height() > 0
                        && bounds.centerX() > rightmost) {
                    search = icon;
                    rightmost = bounds.centerX();
                }
            }
            if (search != null) return search;
        }
        // 一些 BOSS 版本把无障碍树中的装饰图标/容器裁掉，只保留可点击父节点。
        // 用“推荐”标签界定顶部工具栏，在其中选择最右侧的小按钮。
        AccessibilityNodeInfo recommend = findTextExact(root, "推荐");
        if (recommend != null) {
            Rect anchor = new Rect();
            recommend.getBoundsInScreen(anchor);
            int width = getResources().getDisplayMetrics().widthPixels;
            int rightmost = Integer.MIN_VALUE;
            List<AccessibilityNodeInfo> candidates = new ArrayList<>();
            collectClickable(root, candidates);
            for (AccessibilityNodeInfo candidate : candidates) {
                Rect bounds = new Rect();
                candidate.getBoundsInScreen(bounds);
                if (candidate.isEnabled() && bounds.width() > 0 && bounds.height() > 0
                        && bounds.width() <= width / 4 && bounds.height() <= dp(80)
                        && bounds.left >= width * 0.7f
                        && bounds.bottom <= anchor.top && bounds.top >= anchor.top - dp(100)
                        && bounds.centerX() > rightmost) {
                    search = candidate;
                    rightmost = bounds.centerX();
                }
            }
            if (search != null) return search;
        }
        return firstNonBlankNode(findById(root, "search_tip_vf"),
                findById(root, "tv_desc"));
    }

    private boolean applyHomeRecommendTab(AccessibilityNodeInfo root) {
        if (homeSourceReady) return true;
        AccessibilityNodeInfo recommend = findTextExact(root, "推荐");
        if (recommend == null) {
            if (latestRecoverySwipes < 2) {
                latestRecoverySwipes++;
                swipeListToTop();
                setStep("回到岗位列表顶部查找“推荐” "
                        + latestRecoverySwipes + "/2");
                handler.postDelayed(this::inspectActiveWindow, 1600L);
                return false;
            }
            homeSourceReady = true;
            settings.setLatestApplied(false);
            setStep("未显示“推荐”标签，继续处理当前岗位流");
            return true;
        }
        if (recommend.isSelected()) {
            homeSourceReady = true;
            settings.setLatestApplied(false);
            return true;
        }
        if (clickNode(recommend)) {
            homeSourceReady = true;
            settings.setLatestApplied(false);
            latestResetForRun = true;
            setStep("已切换到 BOSS 首页推荐岗位");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
        } else {
            stopSafely("无法切换到首页推荐岗位，已停止");
        }
        return false;
    }

    private boolean applyNormalLatest(AccessibilityNodeInfo root) {
        if (!settings.latestFirst()) {
            settings.setLatestApplied(false);
            searchSubmitted = false;
            searchStartedAt = 0;
            return true;
        }
        AccessibilityNodeInfo latestTab = findTextExact(root, "最新");
        if (!latestResetForRun) {
            if (latestTab != null && clickLatest(root)) {
                latestResetForRun = true;
                settings.setLatestApplied(true);
                latestRecoverySwipes = 0;
                setStep("已重新选择“最新”，从列表顶部开始");
                handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
                return false;
            }
            if (latestRecoverySwipes < 2) {
                latestRecoverySwipes++;
                swipeListToTop();
                setStep("回到岗位列表顶部查找“最新” "
                        + latestRecoverySwipes + "/2");
                handler.postDelayed(this::inspectActiveWindow, 1600L);
                return false;
            }
            stopSafely("无法定位并确认“最新”列表，已停止");
            return false;
        }
        if (latestTab != null && !latestTab.isSelected()) {
            if (clickLatest(root)) {
                setStep("重新切换到“最新”列表");
                handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
                return false;
            }
            stopSafely("“最新”列表切换失败，已停止");
            return false;
        }
        searchSubmitted = false;
        searchStartedAt = 0;
        return true;
    }

    private void handleDetailPage(AccessibilityNodeInfo root, String pageText) {
        unknownSamples = 0;
        unknownSinceMs = 0L;
        unknownRecoveryAttempts = 0;
        AccessibilityNodeInfo continueButton = findTextExact(root, "继续沟通");
        AccessibilityNodeInfo immediateButton = findTextExact(root, "立即沟通");
        if (continueButton != null && immediateButton == null) {
            String title = firstNonBlank(
                    textById(root, "tv_job_name", "tv_position_name"), currentListTitle);
            String company = firstNonBlank(
                    textById(root, "tv_com_name", "tv_company_name"), currentListCompany);
            String salary = firstNonBlank(
                    textById(root, "tv_job_salary", "tv_salary_statue"), currentListSalary);
            String hrActive = firstNonBlank(
                    JobRules.extractActiveStatus(pageText), currentListActive);
            String identity = buildIdentity(title, company, salary, hrActive,
                    textById(root, "tv_boss_name", "tv_hr_name"),
                    settings.accountLabel(Platform.BOSS));
            if (!identity.equals(handledIdentity)) {
                handledIdentity = identity;
                if (!store.isSeen(identity)) {
                    store.saveJob(Platform.BOSS.name(), settings.accountLabel(Platform.BOSS),
                            identity, title, company, salary,
                            textById(root, "tv_required_work_exp"),
                            textById(root, "tv_required_degree"),
                            hrActive,
                            "已过滤", "BOSS 显示继续沟通，已联系过",
                            currentActualJobSource().label, currentActualSearchKeyword());
                }
            }
            returnToList("已联系过，切换下一个岗位");
            return;
        }

        if (state == State.RETURNING) {
            returnToList("返回岗位列表");
            return;
        }
        if (state == State.WAITING_CHAT) {
            if (System.currentTimeMillis() - chatOpenedAt > CHAT_OPEN_TIMEOUT_MS) {
                recordDeliveryUnknown("25秒内未进入聊天页，投递结果未知");
                returnToList("沟通页面未出现，已记录失败");
            }
            handler.postDelayed(this::inspectActiveWindow,
                    confirmationPollDelay(System.currentTimeMillis() - chatOpenedAt));
            return;
        }
        if (state == State.WAITING_DELIVERY) {
            deliverCurrentJob();
            return;
        }
        if (state == State.WAITING_AI || state == State.WAITING_GREETING) return;

        String title = firstNonBlank(textById(root, "tv_job_name", "tv_position_name"),
                currentListTitle);
        String company = firstNonBlank(
                textById(root, "tv_com_name", "tv_company_name"), currentListCompany);
        String salary = firstNonBlank(
                textById(root, "tv_job_salary", "tv_salary_statue"), currentListSalary);
        String location = textById(root, "tv_required_location", "tv_job_location");
        String experience = textById(root, "tv_required_work_exp");
        String degree = textById(root, "tv_required_degree");
        String hrName = textById(root, "tv_boss_name", "tv_hr_name");
        String hrActive = firstNonBlank(
                JobRules.extractActiveStatus(pageText), currentListActive);
        String identity = buildIdentity(title, company, salary, hrActive, hrName,
                settings.accountLabel(Platform.BOSS));

        if (state == State.WAITING_DETAIL) {
            long now = System.currentTimeMillis();
            String observationKey = title + "\u0001" + company + "\u0001"
                    + salary + "\u0001" + Integer.toHexString(pageText.hashCode());
            if (!observationKey.equals(detailObservationKey)) {
                detailObservationKey = observationKey;
                detailObservationSince = now;
                if (detailDwellMs <= 0) {
                    detailDwellMs = DETAIL_DWELL_MIN_MS
                            + new java.util.Random().nextInt(DETAIL_DWELL_JITTER_MS + 1);
                }
                setStep("阅读岗位详情：" + title);
                handler.postDelayed(this::inspectActiveWindow, DETAIL_STABLE_MS);
                return;
            }
            long elapsed = now - detailObservationSince;
            if (elapsed < detailDwellMs) {
                long remaining = detailDwellMs - elapsed;
                setStep("阅读岗位详情：" + title);
                handler.postDelayed(this::inspectActiveWindow,
                        Math.max(600L, Math.min(1200L, remaining)));
                return;
            }
        }

        if (pendingAiApproved && identity.equals(pendingIdentity)) {
            state = State.WAITING_DELIVERY;
            deliverCurrentJob();
            return;
        }

        if (identity.equals(handledIdentity) || store.isSeen(identity)) {
            handledIdentity = identity;
            returnToList("岗位已处理过，切换下一个");
            return;
        }
        if (!canProcessAnother()) return;
        if (actions >= MAX_ACTIONS_PER_RUN) {
            stopSafely("本轮操作次数已达安全上限");
            return;
        }
        actions++;
        processedJobs++;

        pendingIdentity = identity;
        pendingTitle = title;
        pendingCompany = company;
        pendingSalary = salary;
        pendingHrActive = hrActive;
        pendingJd = pageText;
        greetingAttempted = false;
        sendAndChatAttempted = false;
        deliveryTextConfirmed = false;
        deliverySentAt = 0;
        detailExpanded = false;
        deliveryButtonMisses = 0;
        imageFlowStarted = false;
        store.saveJob(Platform.BOSS.name(), settings.accountLabel(Platform.BOSS),
                identity, title, company, salary, experience, degree,
                hrActive, "待处理", "",
                currentActualJobSource().label, currentActualSearchKeyword());

        String reason = JobRules.evaluate(
                title, company, hrName, salary, location, experience, degree,
                pageText, hrActive, settings);
        if (!reason.isBlank()) {
            if (reason.startsWith("待确认：")) {
                store.updateStatus(identity, "待处理", reason);
                handledIdentity = identity;
                returnToList(reason);
                return;
            }
            store.updateStatus(identity, "已过滤", reason);
            roundFiltered++;
            handledIdentity = identity;
            returnToList("已过滤：" + reason);
            return;
        }

        if (!settings.aiEnabled()) {
            deferAiUnavailable("AI 未启用，不发送默认招呼语；请在设置中开启 AI");
            return;
        }
        if (aiUnavailableUntil > System.currentTimeMillis()) {
            long seconds = Math.max(1L,
                    (aiUnavailableUntil - System.currentTimeMillis()) / 1000L);
            deferAiUnavailable("AI 冷却中，约 " + seconds + " 秒后重试");
            return;
        }
        state = State.WAITING_AI;
        aiBusy = true;
        setStep("AI 正在匹配并生成招呼：" + title);
        int generation = ++aiRequestGeneration;
        worker.execute(() -> {
            AiClient.Analysis result = aiClient.analyze(
                    title, company, salary, pageText);
            handler.post(() -> {
                if (generation != aiRequestGeneration) return;
                if (!aiBusy) return;
                onAiAnalysis(result);
            });
        });
        handler.postDelayed(() -> {
            if (generation != aiRequestGeneration || !aiBusy) return;
            aiRequestGeneration++;
            aiBusy = false;
            aiUnavailableUntil = System.currentTimeMillis() + 5 * 60_000L;
            deferAiUnavailable("AI 请求超时（240 秒）");
        }, AI_REQUEST_TIMEOUT_MS);
    }

    private void onAiAnalysis(AiClient.Analysis result) {
        aiBusy = false;
        imageBusy = false;
        greetingAttempted = false;
        sendAndChatAttempted = false;
        deliveryTextConfirmed = false;
        deliverySentAt = 0;
        detailExpanded = false;
        pendingAiApproved = false;
        imageFlowStarted = false;
        if (!settings.isRunning()) return;
        if (!result.success) {
            aiUnavailableUntil = System.currentTimeMillis() + 5 * 60_000L;
            String error = JobRules.safe(result.error);
            deferAiUnavailable(error.isBlank() ? "AI 未返回具体错误" : error);
            return;
        }
        store.updateAiAnalysis(pendingIdentity, result.score,
                AiClient.evidenceJson(result.matchedEvidence),
                AiClient.gapsJson(result.gaps), result.aiAudit);
        if (!result.matched) {
            String reason = result.reason.isBlank()
                    ? "AI 判断岗位与目标方向不匹配" : "AI 判断不匹配：" + result.reason;
            store.updateStatus(pendingIdentity, "已过滤", reason);
            roundFiltered++;
            handledIdentity = pendingIdentity;
            state = State.SCANNING;
            returnToList("AI 判断不匹配，切换下一个");
            return;
        }
        if (!result.greeting.isBlank()) {
            pendingGreeting = result.greeting;
            pendingGreetingSource = result.greetingSource;
        } else {
            deferAiGreeting(result.greetingIssue.isBlank()
                    ? "AI未生成通过证据校验的招呼语" : result.greetingIssue);
            return;
        }
        pendingAiApproved = true;
        state = State.WAITING_DELIVERY;
        deliverCurrentJob();
    }

    private void deferAiUnavailable(String error) {
        String detail = aiUnavailableDetail(error);
        store.updateStatus(pendingIdentity, "待处理", detail);
        store.recordEvent(Platform.BOSS.name(), "warning",
                detail + " · " + JobRules.safe(pendingTitle)
                        + (pendingCompany.isBlank() ? "" : " · " + pendingCompany));
        pendingAiApproved = false;
        state = State.SCANNING;
        handledIdentity = pendingIdentity;
        setStep(detail);
        returnToList(detail);
    }

    private void deferAiGreeting(String error) {
        String detail = "待处理：" + (JobRules.safe(error).isBlank()
                ? "AI话术质量不足" : JobRules.safe(error));
        store.updateStatus(pendingIdentity, "待处理", detail);
        store.recordEvent(Platform.BOSS.name(), "warning",
                detail + " · " + JobRules.safe(pendingTitle)
                        + (pendingCompany.isBlank() ? "" : " · " + pendingCompany));
        pendingAiApproved = false;
        state = State.SCANNING;
        handledIdentity = pendingIdentity;
        setStep(detail);
        returnToList(detail);
    }

    static String aiUnavailableDetail(String error) {
        String reason = JobRules.safe(error);
        return "待处理：AI暂不可用：" + (reason.isBlank() ? "未返回具体错误" : reason);
    }

    private void deliverCurrentJob() {
        if (!settings.isRunning() || !canProcessAnother()) return;
        store.updateGreeting(pendingIdentity, pendingGreeting, pendingGreetingSource);
        if (settings.dryRun()) {
            store.updateStatus(pendingIdentity, "待处理", "只检查模式，未点击沟通");
            handledIdentity = pendingIdentity;
            returnToList("只检查：" + pendingTitle);
            return;
        }
        if (!isBossForeground()) {
            handler.postDelayed(this::inspectActiveWindow, 1500L);
            return;
        }
        AccessibilityNodeInfo root = getBossRoot();
        if (root == null) {
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        AccessibilityNodeInfo chat = findCommunicationButton(root);
        if (chat == null) {
            if (deliveryButtonMisses < 5) {
                deliveryButtonMisses++;
                setStep("等待沟通按钮出现 " + deliveryButtonMisses + "/5");
                handler.postDelayed(this::inspectActiveWindow, 1500L);
                return;
            }
            store.updateStatus(pendingIdentity, "投递失败", "详情页没有沟通按钮");
            handledIdentity = pendingIdentity;
            returnToList("未找到沟通按钮，切换下一个");
            return;
        }
        if (nodeText(chat).contains("继续沟通")) {
            store.updateStatus(pendingIdentity, "已过滤", "BOSS 显示继续沟通");
            handledIdentity = pendingIdentity;
            returnToList("已联系过，切换下一个");
            return;
        }
        state = State.WAITING_CHAT;
        deliveryButtonMisses = 0;
        greetingAttempted = false;
        sendAndChatAttempted = false;
        deliveryTextConfirmed = false;
        deliverySentAt = 0;
        detailExpanded = false;
        deliveryButtonMisses = 0;
        imageFlowStarted = false;
        chatOpenedAt = System.currentTimeMillis();
        setStep("点击立即沟通：" + pendingTitle);
        clickNode(chat);
        handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
    }

    private void handleChatPage(AccessibilityNodeInfo root, String pageText) {
        unknownSamples = 0;
        unknownSinceMs = 0L;
        unknownRecoveryAttempts = 0;
        if (state == State.WAITING_IMAGE_MENU) {
            AccessibilityNodeInfo imageEntry = firstNonBlankNode(
                    findById(root, "mGalleryTextView"),
                    findTextExact(root, "图片"));
            if (imageEntry != null && clickNode(imageEntry)) {
                state = State.WAITING_IMAGE_GALLERY;
                imagePickerStartedAt = System.currentTimeMillis();
                setStep("选择图片简历");
                handler.postDelayed(this::inspectActiveWindow, 1200L);
            } else if (System.currentTimeMillis() - imagePickerStartedAt > 6000L) {
                markImagePending("图片菜单未出现");
                finishChatDelivery("图片菜单未出现，文字沟通已保留");
            } else {
                handler.postDelayed(this::inspectActiveWindow, 1000L);
            }
            return;
        }
        if (state != State.WAITING_CHAT) {
            returnToList("检测到聊天页面，返回岗位列表");
            return;
        }

        AccessibilityNodeInfo sentGreeting = findSentGreeting(root, pendingGreeting);
        if (sentGreeting != null) {
            deliveryTextConfirmed = true;
            setStep("已确认招呼语出现在聊天记录：" + pendingTitle);
            if (!imageFlowStarted && shouldSendImageResume()) {
                beginImageSend();
            } else {
                finishChatDelivery("已确认沟通消息发送成功，返回岗位列表");
            }
            return;
        }

        AccessibilityNodeInfo sendAndChat = findTextExact(root, "发送并开聊");
        if (sendAndChat != null && !sendAndChatAttempted) {
            sendAndChatAttempted = clickNode(sendAndChat);
            chatOpenedAt = System.currentTimeMillis();
            setStep("发送并开聊：" + pendingTitle);
            handler.postDelayed(this::inspectActiveWindow, 1800L);
            return;
        }

        if (!greetingAttempted && !pendingGreeting.isBlank()) {
            AccessibilityNodeInfo input = findEditable(root);
            if (input != null && !chatInputContains(input, pendingGreeting)) {
                if (!setText(input, pendingGreeting)) {
                    handler.postDelayed(this::inspectActiveWindow, 900L);
                    return;
                }
                setStep("已填写招呼语，等待发送按钮：" + pendingTitle);
                handler.postDelayed(this::inspectActiveWindow, 450L);
                return;
            }
            if (input != null) {
                AccessibilityNodeInfo send = firstNonBlankNode(
                        findTextExact(root, "发送"), findContentDescription(root, "发送"));
                if (send == null) send = findChatSendButton(root);
                boolean sent = send != null && clickNode(send);
                if (!sent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    sent = input.performAction(
                            AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
                }
                if (sent) {
                    greetingAttempted = true;
                    deliverySentAt = System.currentTimeMillis();
                    chatOpenedAt = System.currentTimeMillis();
                    setStep("已点击发送，等待聊天记录确认：" + pendingTitle);
                    handler.postDelayed(this::inspectActiveWindow, 1200L);
                    return;
                }
            }
        }

        long confirmationStartedAt = deliverySentAt > 0L ? deliverySentAt : chatOpenedAt;
        long waited = System.currentTimeMillis() - confirmationStartedAt;
        if (pageText.contains("发送中")) {
            setStep("消息发送中，继续等待确认：" + pendingTitle);
            handler.postDelayed(this::inspectActiveWindow, confirmationPollDelay(waited));
        } else if (waited < MESSAGE_CONFIRM_TIMEOUT_MS) {
            handler.postDelayed(this::inspectActiveWindow, confirmationPollDelay(waited));
        } else {
            recordDeliveryUnknown("25秒内未确认聊天记录，发送结果未知");
            returnToList("发送结果未知，切换下一个岗位");
        }
    }

    static long confirmationPollDelay(long waitedMs) {
        if (waitedMs < 3000L) return 500L;
        if (waitedMs < 10000L) return 1500L;
        return 3000L;
    }

    private boolean shouldSendImageResume() {
        if (!settings.sendImageResume()) return false;
        String path = settings.resumeImagePath();
        return !path.isBlank() && new File(path).isFile();
    }

    private void beginImageSend() {
        imageFlowStarted = true;
        imageBusy = true;
        state = State.WAITING_IMAGE_LAUNCH;
        setStep("准备发送图片简历");
        File source = new File(settings.resumeImagePath());
        worker.execute(() -> {
            Uri published = null;
            String error = "";
            try {
                published = ImageResumeStore.publish(this, source);
            } catch (Exception exception) {
                error = JobRules.safe(exception.getMessage());
            }
            Uri finalPublished = published;
            String finalError = error;
            handler.post(() -> {
                imageBusy = false;
                if (!settings.isRunning()) return;
                AccessibilityNodeInfo root = getBossRoot();
                AccessibilityNodeInfo attachment = finalPublished == null
                        ? null : findChatAttachmentButton(root);
                if (attachment != null && clickNode(attachment)) {
                    store.updateImageStatus(pendingIdentity, "发送中", "");
                    state = State.WAITING_IMAGE_MENU;
                    imagePickerStartedAt = System.currentTimeMillis();
                    setStep("打开图片简历选择器");
                    handler.postDelayed(this::inspectActiveWindow, 1200L);
                } else {
                    markImagePending(finalError.isBlank()
                            ? "图片入口未找到" : "图片准备失败：" + finalError);
                    finishChatDelivery(finalError.isBlank()
                            ? "图片入口未找到，文字沟通已保留"
                            : "图片简历准备失败，文字沟通已保留：" + finalError);
                }
            });
        });
    }

    private void handleImagePickerPage(AccessibilityNodeInfo root) {
        if (state == State.WAITING_IMAGE_GALLERY) {
            List<AccessibilityNodeInfo> thumbnails = findNodesById(root, "media_thumbnail");
            thumbnails.sort(Comparator.comparingInt(BossAccessibilityService::topOf)
                    .thenComparingInt(BossAccessibilityService::leftOf));
            if (!thumbnails.isEmpty() && clickNode(thumbnails.get(0))) {
                state = State.WAITING_IMAGE_CONFIRM;
                handler.postDelayed(this::inspectActiveWindow, 700L);
                return;
            }
        } else if (state == State.WAITING_IMAGE_CONFIRM) {
            AccessibilityNodeInfo confirm = firstNonBlankNode(
                    findById(root, "button_preview"), findTextExact(root, "确定"));
            if (confirm != null && clickNode(confirm)) {
                state = State.WAITING_CHAT;
                chatOpenedAt = System.currentTimeMillis();
                store.updateImageStatus(pendingIdentity, "已提交", "");
                store.recordEvent(Platform.BOSS.name(), "info",
                        "图片简历已提交：" + pendingTitle + " · " + pendingCompany);
                setStep("发送图片简历");
                handler.postDelayed(this::inspectActiveWindow, 1800L);
                return;
            }
        }
        if (System.currentTimeMillis() - imagePickerStartedAt > 15000L) {
            markImagePending("图片选择超时");
            finishChatDelivery("图片选择超时，文字沟通已保留");
        } else {
            handler.postDelayed(this::inspectActiveWindow, 900L);
        }
    }

    private void finishChatDelivery(String reason) {
        if (!deliveryTextConfirmed) {
            recordDeliveryUnknown("未确认招呼语出现在聊天记录中");
            returnToList("发送结果未确认，切换下一个岗位");
            return;
        }
        recordDelivery();
        returnToList(reason);
    }

    private void recordDelivery() {
        if (pendingIdentity.isBlank()) return;
        store.updateStatus(pendingIdentity, "已投递", "");
        handledIdentity = pendingIdentity;
        recoverableWaitCount = 0;
        sessionDelivered++;
        roundDelivered++;
        consecutiveEmptyRounds = 0;
        maybeWarnQuota();
        if (sessionDelivered >= settings.batchGreetSize(Platform.BOSS)) {
            sessionDelivered = 0;
            restPending = true;
        }
        store.recordEvent(Platform.BOSS.name(), "success",
                "已投递：" + pendingTitle + " · " + pendingCompany);
        setStep("已投递：" + pendingTitle);
    }

    private void recordDeliveryFailure(String reason) {
        if (pendingIdentity.isBlank()) return;
        store.updateStatus(pendingIdentity, "投递失败", reason);
        roundFailed++;
        handledIdentity = pendingIdentity;
        store.recordEvent(Platform.BOSS.name(), "warning",
                "投递失败：" + pendingTitle + " · " + pendingCompany + " · " + reason);
        setStep("投递失败：" + pendingTitle);
    }

    private void recordDeliveryUnknown(String reason) {
        if (pendingIdentity.isBlank()) return;
        store.updateStatus(pendingIdentity, "结果未知", reason);
        roundUnknown++;
        handledIdentity = pendingIdentity;
        store.recordEvent(Platform.BOSS.name(), "warning",
                "投递结果未知：" + pendingTitle + " · " + pendingCompany + " · " + reason);
        setStep("投递结果未知，已阻止重复联系：" + pendingTitle);
    }

    private void markImagePending(String reason) {
        if (pendingIdentity.isBlank()) return;
        store.updateImageStatus(pendingIdentity, "待补发", reason);
        store.recordEvent(Platform.BOSS.name(), "warning",
                "图片简历待补发：" + pendingTitle + " · " + pendingCompany
                        + " · " + reason);
    }

    private void returnToList(String reason) {
        state = State.RETURNING;
        settings.setStep(reason + "，等待列表");
        performGlobalAction(GLOBAL_ACTION_BACK);
        handler.postDelayed(() -> {
            if (!settings.isRunning()) return;
            AccessibilityNodeInfo root = getBossRoot();
            if (root != null && isDetailPage(root, treeText(root))) {
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
            state = State.SCANNING;
            pendingIdentity = "";
            scheduleInspect();
        }, 1300L);
    }

    private void handleUnknownPage(AccessibilityNodeInfo root, String pageText) {
        if (isBossLiveRoomPage(root, pageText)) {
            handleBossLiveRoomPage(root);
            return;
        }
        if (pageText.contains("对这个专场感兴趣")
                || pageText.contains("关注后，最新和优质资源")) {
            AccessibilityNodeInfo exitDialog = firstNonBlankNode(
                    findTextExact(root, "退出"),
                    findTextExact(root, "关注并退出"));
            if (exitDialog != null && clickNode(exitDialog)) {
                unknownSamples = 0;
                unknownSinceMs = 0L;
                unknownRecoveryAttempts = 0;
                state = State.SCANNING;
                setStep("关闭 BOSS 校招关注弹窗，继续扫描");
                handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
                return;
            }
        }
        if (isBossCampusSpecialText(pageText)) {
            AccessibilityNodeInfo backArrow = findById(root, "iv_back");
            boolean closed = backArrow != null && clickNode(backArrow);
            if (!closed) {
                closed = performGlobalAction(GLOBAL_ACTION_BACK);
            }
            unknownSamples = 0;
            unknownSinceMs = 0L;
            unknownRecoveryAttempts = 0;
            state = State.SCANNING;
            setStep(closed
                    ? "退出 BOSS 校招专场，返回推荐流"
                    : "尝试退出 BOSS 校招专场");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        if (isBossCompanyPageText(pageText)) {
            AccessibilityNodeInfo backArrow = findById(root, "iv_back");
            boolean closed = backArrow != null && clickNode(backArrow);
            if (!closed) {
                closed = performGlobalAction(GLOBAL_ACTION_BACK);
            }
            unknownSamples = 0;
            unknownSinceMs = 0L;
            unknownRecoveryAttempts = 0;
            state = State.SCANNING;
            setStep(closed
                    ? "退出 BOSS 公司主页，返回岗位列表"
                    : "尝试退出 BOSS 公司主页");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        if (pageText.contains("选择原因，减少不合适职位推荐")
                && findTextExact(root, "效率反馈") != null) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            unknownSamples = 0;
            unknownSinceMs = 0L;
            unknownRecoveryAttempts = 0;
            state = State.SCANNING;
            setStep("关闭误触的“不感兴趣”弹层，继续扫描");
            handler.postDelayed(this::inspectActiveWindow, 1200L);
            return;
        }
        if (revealBossJobsTab(pageText)) return;
        AccessibilityNodeInfo close = firstNonBlankNode(
                findTextExact(root, "知道了"),
                findTextExact(root, "稍后再说"),
                findTextExact(root, "暂不"),
                findContentDescription(root, "关闭"),
                findContentDescription(root, "返回"));
        if (close != null && clickNode(close)) {
            unknownSamples = 0;
            unknownSinceMs = 0L;
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        long now = System.currentTimeMillis();
        if (unknownSinceMs == 0L) unknownSinceMs = now;
        unknownSamples++;
        if (now - unknownSinceMs < 12_000L) {
            setStep("BOSS 页面加载中，等待可识别内容");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        if (unknownSamples >= 3) {
            if (unknownRecoveryAttempts < 2) {
                unknownRecoveryAttempts++;
                unknownSamples = 0;
                unknownSinceMs = 0L;
                performGlobalAction(GLOBAL_ACTION_BACK);
                setStep("页面异常，尝试恢复 " + unknownRecoveryAttempts + "/2");
                handler.postDelayed(this::inspectActiveWindow, 1500L);
            } else {
                stopSafely("连续无法识别页面，已安全停止");
            }
        }
    }

    private static boolean isBossCampusSpecialText(String pageText) {
        String value = JobRules.safe(pageText);
        boolean campus = value.contains("精选校招名企") && value.contains("关注专区");
        boolean followZone = value.contains("校招专场") && value.contains("关注专区");
        return campus || followZone;
    }

    private static boolean isBossLiveRoomPage(AccessibilityNodeInfo root, String pageText) {
        if (root == null) return false;
        if (findById(root, "live_room_info_layout") != null
                || findById(root, "btn_intention") != null) {
            return true;
        }
        boolean liveClose = findById(root, "iv_close") != null
                || findById(root, "cl_close") != null;
        return liveClose && isBossLiveRoomText(pageText);
    }

    static boolean isBossLiveRoomText(String pageText) {
        String value = JobRules.safe(pageText);
        return value.contains("直播间")
                && (value.contains("心动值") || value.contains("在招职位")
                || value.contains("打个招呼吧"));
    }

    static boolean isBossLiveRoomEntryText(String cardText) {
        String value = JobRules.safe(cardText);
        boolean liveRoom = value.contains("直播间")
                || value.contains("心动值") && value.contains("在招职位")
                || value.contains("直播") && (value.contains("预约")
                || value.contains("去看看") || value.contains("进直播间"));
        return liveRoom || isBossCampusSpecialText(value);
    }

    private void handleBossLiveRoomPage(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo close = firstNonBlankNode(
                findById(root, "iv_close"),
                findById(root, "iv_back"));
        boolean closed = close != null && clickNode(close);
        if (!closed && close != null) {
            Rect bounds = new Rect();
            close.getBoundsInScreen(bounds);
            if (bounds.width() > 0 && bounds.height() > 0) {
                closed = tap(bounds.centerX(), bounds.centerY());
            }
        }
        if (!closed) {
            closed = performGlobalAction(GLOBAL_ACTION_BACK);
        }
        unknownSamples = 0;
        unknownSinceMs = 0L;
        unknownRecoveryAttempts = 0;
        if (state == State.WAITING_DETAIL
                || state == State.WAITING_DELIVERY
                || state == State.WAITING_CHAT) {
            pendingIdentity = "";
            pendingTitle = "";
            pendingCompany = "";
        }
        state = State.SCANNING;
        setStep(closed
                ? "退出 BOSS 直播间，返回推荐流"
                : "尝试退出 BOSS 直播间");
        handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
    }

    private static boolean isBossCompanyPageText(String pageText) {
        String value = JobRules.safe(pageText);
        return value.contains("公司介绍") && value.contains("公司地址");
    }

    private boolean revealBossJobsTab(String pageText) {
        if (!isBossMainTabPage(pageText)) return false;
        mainTabRecoveryAttempts++;
        if (mainTabRecoveryAttempts > 3) {
            stopSafely("连续 3 次无法从 BOSS 非职位页返回“职位”，已停止");
            return true;
        }
        AccessibilityNodeInfo root = getBossRoot();
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int bottomStart = Math.max(0, metrics.heightPixels - dp(110));
        AccessibilityNodeInfo jobsTab = findBottomNavigationTab(root, "职位", bottomStart);
        boolean tapped = jobsTab != null && clickNode(jobsTab);
        if (!tapped) {
            AccessibilityNodeInfo anchor = firstNonBlankNode(
                    findBottomNavigationTab(root, "消息", bottomStart),
                    findBottomNavigationTab(root, "我的", bottomStart),
                    findBottomNavigationTab(root, "发现", bottomStart));
            if (anchor != null) {
                Rect bounds = new Rect();
                anchor.getBoundsInScreen(bounds);
                tapped = bounds.centerY() > bottomStart
                        && tap(metrics.widthPixels / 8f, bounds.centerY());
            }
        }
        if (!tapped) return false;
        unknownSamples = 0;
        unknownSinceMs = 0L;
        unknownRecoveryAttempts = 0;
        state = State.SCANNING;
        setStep("检测到 BOSS 非职位页，返回“职位” "
                + mainTabRecoveryAttempts + "/3");
        handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
        return true;
    }

    private AccessibilityNodeInfo findBottomNavigationTab(AccessibilityNodeInfo node,
                                                          String label, int minimumTop) {
        if (node == null) return null;
        String value = JobRules.safe(nodeText(node)).trim();
        if (label.equals(value) && node.isVisibleToUser()) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.centerY() >= minimumTop) {
                AccessibilityNodeInfo clickable = clickableAncestorOrSelf(node);
                if (clickable != null) return clickable;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findBottomNavigationTab(
                    node.getChild(i), label, minimumTop);
            if (found != null) return found;
        }
        return null;
    }

    static boolean isBossMainTabPage(String text) {
        String value = JobRules.safe(text);
        return value.contains("职位") && value.contains("发现")
                && value.contains("消息") && value.contains("我的");
    }

    private AccessibilityNodeInfo findNextListJob(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> nodes = findNodesById(root,
                "tv_position_name", "job_title", "position_name");
        nodes.sort(Comparator.comparingInt(BossAccessibilityService::topOf));
        for (AccessibilityNodeInfo node : nodes) {
            String title = nodeText(node);
            if (title.isBlank() || title.length() > 60) continue;
            String cardKey = listCardKey(node);
            if (sessionCardKeys.contains(cardKey)) continue;
            if (JobRules.isObviouslyMismatchedTitle(title)) {
                sessionCardKeys.add(cardKey);
                continue;
            }
            AccessibilityNodeInfo card = findJobCard(node);
            String cardText = treeText(card);
            if (isBossLiveRoomEntryText(cardText)) {
                sessionCardKeys.add(cardKey);
                continue;
            }
            String listSalary = textById(card, "tv_salary_statue");
            int[] nativeSalary = settings.bossSalaryRange(Platform.BOSS);
            if (nativeSalary != null && !listSalary.isBlank()
                    && JobRules.isSalaryClearlyOutside(
                    listSalary, nativeSalary[0], nativeSalary[1])) {
                sessionCardKeys.add(cardKey);
                continue;
            }
            if (node.isVisibleToUser()) return node;
        }
        return null;
    }

    private static String listCardKey(AccessibilityNodeInfo titleNode) {
        AccessibilityNodeInfo card = findJobCard(titleNode);
        return JobRules.safe(nodeText(titleNode)) + "\u0001"
                + textById(card, "tv_company_name") + "\u0001"
                + textById(card, "tv_salary_statue") + "\u0001"
                + textById(card, "tv_active_status") + "\u0001"
                + textById(card, "tv_employer");
    }

    private boolean clickLatest(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo exact = firstNonBlankNode(
                findTextExact(root, "最新"), findTextExact(root, "最新发布"));
        if (exact != null && clickNode(exact)) return true;

        AccessibilityNodeInfo bar = firstNonBlankNode(
                findById(root, "com.hpbr.bosszhipin:id/ly_left"),
                findById(root, "ly_left"));
        if (bar != null && bar.getChildCount() >= 3) {
            return clickNode(bar.getChild(2));
        }
        return false;
    }

    private AccessibilityNodeInfo findCommunicationButton(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo node = findTextExact(root, "立即沟通");
        if (node == null) node = findTextExact(root, "继续沟通");
        if (node == null) node = findById(root, "btn_chat");
        return node == null ? null : clickableAncestorOrSelf(node);
    }

    private boolean isListPage(AccessibilityNodeInfo root, String text) {
        return findById(root, "rv_list") != null
                || findById(root, "view_job_card") != null
                || !findNodesById(root, "tv_position_name").isEmpty()
                || (text.contains("职位") && text.contains("薪资") && text.contains("经验"));
    }

    private boolean isListPageFast(AccessibilityNodeInfo root) {
        return findById(root, "rv_list") != null
                || findById(root, "view_job_card") != null
                || !findNodesById(root, "tv_position_name").isEmpty();
    }

    private boolean isDetailPageFast(AccessibilityNodeInfo root) {
        return findById(root, "tv_job_name") != null
                || findById(root, "btn_chat") != null
                || findById(root, "btn_youxuan") != null
                || findById(root, "tv_job_salary") != null;
    }

    private boolean isDetailPage(AccessibilityNodeInfo root, String text) {
        return findTextExact(root, "立即沟通") != null
                || findTextExact(root, "继续沟通") != null
                || findById(root, "cl_geek_action") != null
                || findById(root, "tv_job_salary") != null
                || text.contains("职位详情");
    }

    private static boolean isSearchPage(AccessibilityNodeInfo root) {
        return findById(root, "et_search") != null
                || findById(root, "tv_search") != null;
    }

    private static boolean isSearchPage(AccessibilityNodeInfo root, String text) {
        return isSearchPage(root) || isSearchInputText(text);
    }

    static boolean isSearchInputText(String text) {
        String value = JobRules.safe(text);
        return value.contains("历史搜索")
                || (value.contains("搜索发现") && value.contains("搜索"));
    }

    static boolean isSearchSortMenuText(String text) {
        String value = JobRules.safe(text);
        return value.contains("排序") && value.contains("最新优先")
                && value.contains("综合排序");
    }

    static boolean isSearchResultText(String text) {
        String value = JobRules.safe(text);
        boolean jobs = value.contains("薪资") || value.contains("经验")
                || value.contains("K") || value.contains("元/天");
        return jobs && (value.contains("综合排序") || value.contains("最新优先"))
                && (value.contains("筛选") || value.contains("职位"));
    }

    static boolean isNativeFilterText(String text) {
        String value = JobRules.safe(text);
        return value.contains("筛选") && value.contains("清除")
                && value.contains("确定")
                && (value.contains("职位类型") || value.contains("经验要求")
                || value.contains("学历要求"));
    }

    static boolean isDetailPageText(String text) {
        String value = JobRules.safe(text);
        return (value.contains("立即沟通") || value.contains("继续沟通"))
                && (value.contains("职位详情") || value.contains("职位描述")
                || value.contains("岗位职责"));
    }

    private static boolean isSearchSortMenu(AccessibilityNodeInfo root) {
        return findTextWithBounds(root, "排序") != null
                && (findTextWithBounds(root, "最新优先") != null
                || findTextWithBounds(root, "综合排序") != null);
    }

    private AccessibilityNodeInfo findSearchSortMenuRoot() {
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null
                    || !BOSS_PACKAGE.contentEquals(root.getPackageName())) continue;
            if (isSearchSortMenu(root)) return root;
        }
        return null;
    }

    private static AccessibilityNodeInfo findSearchLatestSortOption(
            AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> options = findNodesByIdWithBounds(root, "tv_sort_type");
        options.sort(Comparator.comparingInt(BossAccessibilityService::topOf));
        if (options.size() >= 2) return options.get(1);
        return findTextWithBounds(root, "最新优先");
    }

    private AccessibilityNodeInfo findSearchLatestSortOptionAcrossWindows() {
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null
                    || !BOSS_PACKAGE.contentEquals(root.getPackageName())) continue;
            AccessibilityNodeInfo option = findSearchLatestSortOption(root);
            if (option != null) return option;
        }
        return null;
    }

    private static boolean isCitySelectorPage(AccessibilityNodeInfo root) {
        String text = treeText(root);
        return text.contains("城市/地铁商圈")
                || findTextExact(root, "选择城市") != null
                || findTextExact(root, "城市/地铁商圈") != null
                || findById(root, "city_search_quit") != null
                || findTextExact(root, "切换城市") != null
                || (findTextExact(root, "商圈") != null
                && findById(root, "btn_confirm") != null);
    }

    private boolean applySearchCity(AccessibilityNodeInfo root) {
        if (cityAppliedForRun || activeSearchCity().isBlank()) return true;
        AccessibilityNodeInfo cityButton = findSearchCityFilterButton(root);
        if (cityButton == null) cityButton = findHomeCityFilterButton(root);
        if (cityButton == null) {
            if (cityLookupStartedAt == 0L) {
                cityLookupStartedAt = System.currentTimeMillis();
                if (searchPhaseStarted) {
                    swipeListToTop();
                    setStep("回到搜索结果顶部查找城市入口");
                }
            }
            if (System.currentTimeMillis() - cityLookupStartedAt < 10_000L) {
                setStep("等待 BOSS 城市筛选入口");
                handler.postDelayed(this::inspectActiveWindow, 1200L);
                return false;
            }
            if (searchPhaseStarted && cityEntryRecoveryAttempts < 1) {
                cityEntryRecoveryAttempts++;
                store.recordEvent(Platform.BOSS.name(), "warning",
                        "搜索结果未显示城市入口，自动返回搜索页重试 1/1");
                performGlobalAction(GLOBAL_ACTION_BACK);
                searchAppliedForRun = false;
                homeRecommendInternClicked = 0;
                homeRecommendNonInternClicked = 0;
                searchRoundProcessed = 0;
                searchSubmitted = false;
                searchLatestApplied = false;
                searchSortRequestedAt = 0L;
                searchLatestTapCount = 0;
                searchActivationAttempts = 0;
                cityAppliedForRun = false;
                cityLookupStartedAt = 0L;
                state = State.WAITING_SEARCH;
                setStep("搜索结果未显示城市入口，已返回搜索页重试 1/1");
                handler.postDelayed(this::inspectActiveWindow, 1500L);
                return false;
            }
            stopSafely("连续未找到 BOSS 城市筛选入口，已停止");
            return false;
        }
        cityLookupStartedAt = 0L;
        cityEntryRecoveryAttempts = 0;
        String currentCity = normalizeCity(nodeText(cityButton));
        String targetCity = normalizeCity(activeSearchCity());
        if (currentCity.equals(targetCity)
                || (isNationwideCity(targetCity) && currentCity.equals("城市"))) {
            cityAppliedForRun = true;
            return true;
        }
        if (!clickNode(cityButton)) {
            stopSafely("无法打开 BOSS 城市筛选，已停止");
            return false;
        }
        cityPhase = 1;
        citySearchEntered = false;
        cityStartedAt = System.currentTimeMillis();
        state = State.WAITING_CITY;
        setStep("选择目标城市：" + activeSearchCity());
        handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
        return false;
    }

    private void handleCitySelector(AccessibilityNodeInfo root) {
        if (System.currentTimeMillis() - cityStartedAt > 15000L) {
            stopSafely("BOSS 城市选择超时，已停止");
            return;
        }
        AccessibilityNodeInfo editable = findCitySearchEditable(root);
        if (cityPhase == 1) {
            if (isNationwideCity(activeSearchCity())) {
                AccessibilityNodeInfo nationwide = findCityOption(root, "全国");
                AccessibilityNodeInfo reset = firstNonBlankNode(
                        findById(root, "btn_reset"), findTextExact(root, "清除"),
                        findBossNodeByIdAcrossWindows("btn_reset"),
                        findBossTextAcrossWindows("清除"));
                if (nationwide != null && !nationwide.isVisibleToUser()) nationwide = null;
                // 当前新版城市页没有“全国”选项，优先点底部“清除”。旧树里可能残留不可见的“全国”节点。
                AccessibilityNodeInfo choice = reset != null ? reset : nationwide;
                AccessibilityNodeInfo alternative = reset == choice ? nationwide : reset;
                if ((choice != null && clickNode(choice))
                        || (alternative != null && clickNode(alternative))) {
                    cityPhase = 3;
                    setStep(choice == reset || alternative == reset
                            ? "清除城市限制，切换全国范围" : "选择全国范围");
                    handler.postDelayed(this::inspectActiveWindow, 900L);
                } else {
                    stopSafely("无法切换全国范围，已停止");
                }
                return;
            }
            AccessibilityNodeInfo directOption = findCityOption(root, activeSearchCity());
            if (directOption != null && clickNode(directOption)) {
                cityPhase = 3;
                setStep("选择历史/推荐城市：" + activeSearchCity());
                handler.postDelayed(this::inspectActiveWindow, 900L);
                return;
            }
            AccessibilityNodeInfo switchCity = findTextExact(root, "切换城市");
            if (switchCity != null) {
                if (clickNode(switchCity)) {
                    setStep("打开城市搜索页");
                    handler.postDelayed(this::inspectActiveWindow, 900L);
                } else {
                    stopSafely("无法打开城市搜索页，已停止");
                }
                return;
            }
            if (editable == null) {
                AccessibilityNodeInfo searchBox = firstNonBlankNode(
                        findById(root, "search_box"), findById(root, "tv_search_box"));
                if (searchBox != null) clickNode(searchBox);
                handler.postDelayed(this::inspectActiveWindow, 800L);
                return;
            }
            if (!citySearchEntered) {
                setText(editable, activeSearchCity());
                citySearchEntered = true;
                cityPhase = 2;
                setStep("搜索城市：" + activeSearchCity());
                handler.postDelayed(this::inspectActiveWindow, 1200L);
                return;
            }
        }
        if (cityPhase == 2) {
            AccessibilityNodeInfo option = findCityOption(root, activeSearchCity());
            if (option != null && clickNode(option)) {
                cityPhase = 3;
                setStep("确认城市：" + activeSearchCity());
                handler.postDelayed(this::inspectActiveWindow, 1000L);
                return;
            }
            handler.postDelayed(this::inspectActiveWindow, 800L);
            return;
        }
        if (cityPhase == 3) {
            AccessibilityNodeInfo confirm = firstNonBlankNode(
                    findById(root, "btn_confirm"),
                    findBossNodeByIdAcrossWindows("btn_confirm"),
                    findBossTextAcrossWindows("确定"));
            if (confirm != null && clickNode(confirm)) {
                cityAppliedForRun = true;
                searchLatestApplied = false;
                searchLatestTapCount = 0;
                latestResetForRun = false;
                settings.setLatestApplied(false);
                cityConfirmClicked = true;
                setStep("等待城市筛选结果：" + activeSearchCity());
                handler.postDelayed(this::inspectActiveWindow, 1800L);
            } else {
                handler.postDelayed(this::inspectActiveWindow, 800L);
            }
        }
    }

    private AccessibilityNodeInfo findBossNodeByIdAcrossWindows(String id) {
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null
                    || !BOSS_PACKAGE.contentEquals(root.getPackageName())) continue;
            AccessibilityNodeInfo node = findById(root, id);
            if (node != null && node.isVisibleToUser()) return node;
        }
        return null;
    }

    private AccessibilityNodeInfo findBossTextAcrossWindows(String text) {
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null
                    || !BOSS_PACKAGE.contentEquals(root.getPackageName())) continue;
            AccessibilityNodeInfo node = findTextExact(root, text);
            if (node != null && node.isVisibleToUser()) return node;
        }
        return null;
    }

    private static AccessibilityNodeInfo findCitySearchEditable(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> candidates = findNodesById(root, "city_search_et");
        for (AccessibilityNodeInfo node : candidates) {
            if (node.isEditable()) return node;
        }
        return null;
    }

    private AccessibilityNodeInfo findCityOption(AccessibilityNodeInfo root,
                                                 String city) {
        List<AccessibilityNodeInfo> exact =
                root.findAccessibilityNodeInfosByText(JobRules.safe(city));
        for (AccessibilityNodeInfo node : exact) {
            if (!node.isVisibleToUser() || !node.isClickable()) continue;
            if (findAncestorById(node, "city_search_list") != null) return node;
        }
        String expected = normalizeCity(city);
        for (AccessibilityNodeInfo node : findNodesById(root, "btn_city")) {
            if (normalizeCity(nodeText(node)).equals(expected)) return node;
        }
        for (AccessibilityNodeInfo node : exact) {
            if (node.isVisibleToUser()
                    && normalizeCity(nodeText(node)).equals(expected)
                    && clickableAncestorOrSelf(node) != null) {
                return node;
            }
        }
        for (AccessibilityNodeInfo node : findNodesById(root, "btn_text")) {
            if (node.isVisibleToUser()
                    && normalizeCity(nodeText(node)).equals(expected)) {
                return node;
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo findSearchCityFilterButton(
            AccessibilityNodeInfo root) {
        AccessibilityNodeInfo best = null;
        int bestLeft = Integer.MAX_VALUE;
        for (AccessibilityNodeInfo node : findNodesById(root, "tv_tab_label")) {
            AccessibilityNodeInfo parent = node.getParent();
            if (parent == null || parent.getViewIdResourceName() == null
                    || !parent.getViewIdResourceName()
                    .endsWith(":id/filterBarRightTabView")) {
                continue;
            }
            int left = leftOf(node);
            if (left < bestLeft) {
                best = node;
                bestLeft = left;
            }
        }
        return best;
    }

    private AccessibilityNodeInfo findHomeCityFilterButton(
            AccessibilityNodeInfo root) {
        AccessibilityNodeInfo filter = findTextExact(root, "筛选");
        if (filter == null) {
            for (AccessibilityNodeInfo node : findNodesById(root, "tv_tab_label")) {
                if (nodeText(node).startsWith("筛选")) {
                    filter = node;
                    break;
                }
            }
        }
        if (filter == null) return null;
        int filterLeft = leftOf(filter);
        AccessibilityNodeInfo best = null;
        int bestLeft = -1;
        for (AccessibilityNodeInfo node : findNodesById(root, "tv_tab_label")) {
            String text = nodeText(node);
            if (text.equals("推荐") || text.equals("附近") || text.equals("最新")
                    || text.equals("筛选")) continue;
            int left = leftOf(node);
            if (left < filterLeft && left > bestLeft && clickableAncestorOrSelf(node) != null) {
                best = node;
                bestLeft = left;
            }
        }
        return best;
    }

    private static String normalizeCity(String city) {
        String value = JobRules.safe(city).replace(" ", "");
        return value.endsWith("市") ? value.substring(0, value.length() - 1) : value;
    }

    static boolean isNationwideCity(String city) {
        String value = normalizeCity(city);
        return value.equals("全国") || value.equals("不限")
                || value.equals("全部城市");
    }

    private void handleSearchSortMenu(AccessibilityNodeInfo root) {
        if (!settings.latestFirst()) return;
        if (searchLatestApplied) {
            long elapsed = System.currentTimeMillis() - searchSortRequestedAt;
            if (elapsed < 1200L && searchLatestTapCount < 3) {
                handler.postDelayed(this::inspectActiveWindow, 800L);
                return;
            }
            if (searchLatestTapCount >= 3) {
                stopSafely("排序面板未关闭，无法确认“最新优先”已生效");
                return;
            }
            // 面板仍然存在，说明上一次坐标点击没有真正选中，允许重新定位并点击。
            searchLatestApplied = false;
            searchSortRequestedAt = 0L;
        }
        AccessibilityNodeInfo latestOption = findTextWithBounds(root, "最新优先");
        if (latestOption != null && tapNodeCenter(latestOption)) {
            searchLatestApplied = true;
            searchLatestTapCount++;
            searchSortRequestedAt = System.currentTimeMillis();
            settings.setLatestApplied(true);
            state = State.SCANNING;
            setStep("正在切换搜索结果为“最新优先”");
            handler.postDelayed(this::inspectActiveWindow, 1800L);
            return;
        }
        stopSafely("无法选择搜索结果的最新优先排序，已停止");
    }

    private static boolean isSearchResultPage(AccessibilityNodeInfo root) {
        if (findNodesById(root, "tv_position_name").isEmpty()) return false;
        return findById(root, "tv_search_hint") != null
                || findTextExact(root, "综合排序") != null
                || findTextExact(root, "最新优先") != null
                || findTextExact(root, "排序") != null;
    }

    private static boolean isNativeFilterPage(AccessibilityNodeInfo root) {
        if (isCitySelectorPage(root)) return false;
        AccessibilityNodeInfo confirm = findById(root, "btn_confirm");
        boolean visibleConfirm = confirm != null && confirm.isVisibleToUser();
        return (visibleConfirm || hasVisibleExactText(root, "确定"))
                && hasVisibleExactText(root, "清除")
                && hasVisibleTextStartingWith(root, "筛选");
    }

    private static boolean hasVisibleExactText(AccessibilityNodeInfo root, String expected) {
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(expected)) {
            if (node.isVisibleToUser() && expected.equals(nodeText(node))) return true;
        }
        return false;
    }

    private static boolean hasVisibleTextStartingWith(AccessibilityNodeInfo root,
                                                       String prefix) {
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(prefix)) {
            if (node.isVisibleToUser() && nodeText(node).startsWith(prefix)) return true;
        }
        return false;
    }

    private boolean hasNativeFilterSelections(boolean search) {
        if (!"不限".equals(settings.bossSalaryBand())
                || !"不限".equals(settings.experienceFilter())
                || !"不限".equals(settings.degreeFilter())) {
            return true;
        }
        if (search) return !"不限".equals(settings.bossJobType());
        return !"不限".equals(settings.bossActiveFilter());
    }

    private boolean openNativeFilter(AccessibilityNodeInfo root, boolean search) {
        if (!hasNativeFilterSelections(search)) {
            if (search) {
                searchNativeFilterApplied = true;
            } else {
                homeNativeFilterApplied = true;
            }
            return true;
        }
        AccessibilityNodeInfo filterButton = findTextStartsWith(root, "筛选");
        if (filterButton == null || !clickNode(filterButton)) {
            if (nativeFilterEntryRetries < 3) {
                nativeFilterEntryRetries++;
                setStep("等待筛选入口加载 " + nativeFilterEntryRetries + "/3");
                handler.postDelayed(this::inspectActiveWindow, 1200L);
                return false;
            }
            stopSafely("连续 3 次未找到 BOSS 原生筛选入口，已停止");
            return false;
        }
        nativeFilterIsSearch = search;
        nativeFilterStep = 0;
        nativeFilterMisses = 0;
        nativeFilterEntryRetries = 0;
        nativeFilterStartedAt = System.currentTimeMillis();
        nativeFilterPendingCategory = "";
        nativeFilterCategoryRequested = false;
        nativeFilterLastMissAt = 0L;
        nativeFilterRecovery.panelOpened();
        nativeFilterSelectedValues.clear();
        state = State.WAITING_NATIVE_FILTER;
        setStep(search ? "打开关键词搜索筛选" : "打开首页推荐筛选");
        handler.postDelayed(this::inspectActiveWindow, 900L);
        return false;
    }

    private void handleNativeFilterPage(AccessibilityNodeInfo root) {
        if (System.currentTimeMillis() - nativeFilterStartedAt > 25_000L) {
            handleMissingNativeFilterOption(root, "筛选步骤 " + nativeFilterStep + " 超时");
            return;
        }
        if (nativeFilterRecovery.isSkipped(nativeFilterStep)) {
            advanceNativeFilterStep("该筛选项先前未生效，保持跳过：步骤 " + nativeFilterStep);
            return;
        }
        if (nativeFilterStep == 0) {
            AccessibilityNodeInfo reset = findById(root, "btn_reset");
            if (reset != null) clickNode(reset);
            advanceNativeFilterStep("清除旧筛选");
            return;
        }
        if (nativeFilterIsSearch) {
            handleSearchNativeFilterSteps(root);
        } else {
            handleHomeNativeFilterSteps(root);
        }
    }

    private void handleSearchNativeFilterSteps(AccessibilityNodeInfo root) {
        switch (nativeFilterStep) {
            case 1:
                nativeFilterPendingCategory = "职位类型";
                selectNativeFilterValue(root, "职位类型",
                        settings.bossJobType(), "职位类型");
                return;
            case 2:
                nativeFilterPendingCategory = "薪资";
                if (!"不限".equals(settings.bossSalaryBand())
                        && findFilterOptionInSection(root, "薪资待遇", settings.bossSalaryBand()) == null
                        && findVisibleNativeFilterOption(root, settings.bossSalaryBand()) == null) {
                    nativeFilterMisses++;
                    if (nativeFilterMisses <= 4) {
                        swipeFilterPanelToTop();
                        setStep("回到筛选顶部定位薪资 " + nativeFilterMisses + "/4");
                        handler.postDelayed(this::inspectActiveWindow, 1200L);
                        return;
                    }
                    handleMissingNativeFilterOption(root,
                            "薪资档位：" + settings.bossSalaryBand());
                    return;
                }
                selectNativeFilterValue(root, "薪资待遇",
                        settings.bossSalaryBand(), "薪资档位");
                return;
            case 3:
                nativeFilterPendingCategory = "经验";
                selectNativeFilterValues(root, "经验要求",
                        nativeExperienceLabels(), "经验要求");
                return;
            case 4:
                nativeFilterPendingCategory = "学历";
                selectNativeFilterValues(root, "学历要求",
                        settings.degreeFilters(), "学历要求");
                return;
            case 5:
                confirmNativeFilter(root, true);
                return;
            default:
                stopSafely("BOSS 搜索筛选步骤异常，已停止");
        }
    }

    private void handleHomeNativeFilterSteps(AccessibilityNodeInfo root) {
        switch (nativeFilterStep) {
            case 1:
                nativeFilterPendingCategory = "学历";
                selectNativeFilterValues(root, "学历要求",
                        settings.degreeFilters(), "学历要求");
                return;
            case 2:
                nativeFilterPendingCategory = "薪资";
                selectNativeFilterValue(root, "薪资待遇",
                        settings.bossSalaryBand(), "薪资档位");
                return;
            case 3:
                nativeFilterPendingCategory = "经验";
                selectNativeFilterValues(root, "经验要求",
                        nativeExperienceLabels(), "经验要求");
                return;
            case 4:
                nativeFilterPendingCategory = "BOSS活跃";
                selectNativeFilterValue(root, "BOSS活跃状态",
                        settings.bossActiveFilter(), "BOSS 活跃度");
                return;
            case 5:
                confirmNativeFilter(root, false);
                return;
            default:
                stopSafely("BOSS 首页筛选步骤异常，已停止");
        }
    }

    private String nativeExperienceLabel() {
        String value = settings.experienceFilter();
        // 首页筛选的第一屏直接提供“在校生”；“应届生”在折叠区域，改用可见项。
        return "在校/应届".equals(value) ? "在校生" : value;
    }

    private List<String> nativeExperienceLabels() {
        return new ArrayList<>(settings.experienceFilters());
    }

    private void clickNativeFilterCategory(AccessibilityNodeInfo root, String category) {
        if (!tapNativeFilterCategory(root, category)) {
            handleMissingNativeFilterOption(root, "筛选分类：" + category);
            return;
        }
        advanceNativeFilterStep("切换筛选分类：" + category);
    }

    private boolean tapNativeFilterCategory(AccessibilityNodeInfo root, String category) {
        AccessibilityNodeInfo node = findTextExact(root, category);
        if (node != null && tapFilterControl(node)) return true;
        for (AccessibilityNodeInfo candidate : findNodesById(root, "tv_filter")) {
            if (category.equals(nodeText(candidate))
                    && candidate.isVisibleToUser()
                    && tapFilterControl(candidate)) {
                return true;
            }
        }
        return false;
    }

    private void selectNativeFilterValue(AccessibilityNodeInfo root, String section,
                                         String value, String label) {
        if (value == null || value.isBlank() || "不限".equals(value)) {
            advanceNativeFilterStep("跳过" + label + "（不限）");
            return;
        }
        AccessibilityNodeInfo option = findFilterOptionInSection(root, section, value);
        if (option == null) option = findVisibleNativeFilterOption(root, value);
        if (option == null || !clickNode(option)) {
            handleMissingNativeFilterOption(root, label + "：" + value);
            return;
        }
        advanceNativeFilterStep("已选择" + label + "：" + value);
    }

    private void selectNativeFilterValues(AccessibilityNodeInfo root, String section,
                                          List<String> values, String label) {
        if (values == null || values.isEmpty()) {
            advanceNativeFilterStep("跳过" + label + "（不限）");
            return;
        }
        // BOSS 点击一个选项后右侧列表会重绘，旧 AccessibilityNodeInfo 会失效。
        // 每次只点一个，刷新 root 后再点下一个，避免第二个选项被吞。
        String next = null;
        for (String value : values) {
            if (!nativeFilterSelectedValues.contains(value)) {
                next = value;
                break;
            }
        }
        if (next == null) {
            advanceNativeFilterStep("已选择" + label + "：" + String.join(",", values));
            return;
        }
        AccessibilityNodeInfo freshRoot = getBossRoot();
        if (freshRoot == null) freshRoot = root;
        AccessibilityNodeInfo option = findFilterOptionInSection(freshRoot, section, next);
        if (option == null) option = findVisibleNativeFilterOption(freshRoot, next);
        if (option == null || !clickNode(option)) {
            handleMissingNativeFilterOption(freshRoot, label + "：" + next);
            return;
        }
        nativeFilterSelectedValues.add(next);
        if (nativeFilterSelectedValues.containsAll(values)) {
            advanceNativeFilterStep("已选择" + label + "：" + String.join(",", values));
        } else {
            setStep("已选择" + label + "：" + String.join(",", nativeFilterSelectedValues)
                    + "，继续选择剩余项");
            handler.postDelayed(this::inspectActiveWindow, 700L);
        }
    }

    private void confirmNativeFilter(AccessibilityNodeInfo root, boolean search) {
        AccessibilityNodeInfo confirm = findById(root, "btn_confirm");
        if (confirm == null || !clickNode(confirm)) {
            stopSafely("无法确认 BOSS 原生筛选，已停止");
            return;
        }
        if (search) {
            searchNativeFilterApplied = true;
        } else {
            homeNativeFilterApplied = true;
        }
        nativeFilterVerified = false;
        nativeFilterVerifyAttempts = 0;
        appliedNativeFilterFingerprint = nativeFilterRecovery.hasSkippedSteps()
                ? "" : nativeFilterFingerprint();
        appliedNativeFilterAt = System.currentTimeMillis();
        state = State.SCANNING;
        setStep(nativeFilterRecovery.hasSkippedSteps()
                ? "BOSS 筛选已确认，部分条件未生效，详见警告"
                : "BOSS 原生筛选已应用");
        handler.postDelayed(this::inspectActiveWindow, 1800L);
    }

    private void maybeReuseNativeFilter(AccessibilityNodeInfo root, boolean search) {
        if (appliedNativeFilterFingerprint.isBlank()
                || System.currentTimeMillis() - appliedNativeFilterAt > 6L * 60L * 60L * 1000L
                || !appliedNativeFilterFingerprint.equals(nativeFilterFingerprint())) {
            return;
        }
        if (nativeFilterVerified) return;
        int count = nativeFilterCount(search);
        if (count <= 0) {
            nativeFilterVerified = true;
            return;
        }
        if (!hasVisibleTextStartingWith(root, "筛选")) {
            if (nativeFilterVerifyAttempts < 2) {
                nativeFilterVerifyAttempts++;
                swipeListToTop();
                setStep("回到列表顶部核验 BOSS 筛选 "
                        + nativeFilterVerifyAttempts + "/2");
                handler.postDelayed(this::inspectActiveWindow, 1400L);
                return;
            }
            stopSafely((search ? "BOSS 搜索筛选" : "BOSS 首页筛选")
                    + "未生效，预期“筛选·" + count + "”，已停止");
            return;
        }
        nativeFilterVerified = true;
        nativeFilterVerifyAttempts = 0;
        if (search) {
            searchNativeFilterApplied = true;
        } else {
            homeNativeFilterApplied = true;
        }
    }

    private String nativeFilterFingerprint() {
        return settings.accountLabel(Platform.BOSS) + "|"
                + String.join(",", settings.experienceFilters()) + "|"
                + String.join(",", settings.degreeFilters()) + "|"
                + settings.bossSalaryBand() + "|" + settings.bossActiveFilter() + "|"
                + settings.bossJobType();
    }

    private int nativeFilterCount(boolean search) {
        int count = 0;
        if (!settings.experienceFilters().isEmpty()) count++;
        if (!settings.degreeFilters().isEmpty()) count++;
        if (!"不限".equals(settings.bossSalaryBand())) count++;
        if (search) {
            if (!"不限".equals(settings.bossJobType())) count++;
        } else if (!"不限".equals(settings.bossActiveFilter())) {
            count++;
        }
        return count;
    }

    private void advanceNativeFilterStep(String message) {
        nativeFilterStep++;
        nativeFilterMisses = 0;
        nativeFilterStartedAt = System.currentTimeMillis();
        nativeFilterLastMissAt = 0L;
        nativeFilterPendingCategory = "";
        nativeFilterCategoryRequested = false;
        nativeFilterSelectedValues.clear();
        setStep(message);
        // BOSS 切换左侧筛选项后会重建右侧选项列表，等待渲染完成再读取。
        handler.postDelayed(this::inspectActiveWindow, 1800L);
    }

    private void handleMissingNativeFilterOption(AccessibilityNodeInfo root, String label) {
        long now = System.currentTimeMillis();
        if (now - nativeFilterLastMissAt < 1000L) {
            handler.postDelayed(this::inspectActiveWindow, 1000L);
            return;
        }
        nativeFilterLastMissAt = now;
        nativeFilterMisses++;
        if (nativeFilterMisses <= 3
                && !nativeFilterCategoryRequested
                && !nativeFilterPendingCategory.isBlank()) {
            AccessibilityNodeInfo freshRoot = getBossRoot();
            if (freshRoot == null) freshRoot = root;
            if (tapNativeFilterCategory(freshRoot, nativeFilterPendingCategory)) {
                nativeFilterCategoryRequested = true;
                setStep("定位筛选分类：" + nativeFilterPendingCategory);
                handler.postDelayed(this::inspectActiveWindow, 1200L);
                return;
            }
            // 分类节点暂时不可见或点击未生效，先进入等待，下一轮重试。
        }
        if (nativeFilterMisses <= 4) {
            // BOSS 切换左侧筛选分类较慢；过早滚动会把右侧内容切到其他分类。
            setStep("等待筛选选项加载：" + label + " " + nativeFilterMisses + "/4");
            handler.postDelayed(this::inspectActiveWindow, 1200L);
            return;
        }
        if (nativeFilterMisses <= 6) {
            swipeFilterPanel();
            setStep("滚动查找" + label + " " + (nativeFilterMisses - 4) + "/2");
            handler.postDelayed(this::inspectActiveWindow, 900L);
            return;
        }
        String diagnostic = filterPanelDiagnostic(root);
        store.recordEvent(Platform.BOSS.name(), "info",
                "筛选选项未找到：" + label + "；" + diagnostic);
        if (nativeFilterRecovery.requestReopen(now)) {
            nativeFilterMisses = 0;
            nativeFilterLastMissAt = 0L;
            nativeFilterCategoryRequested = false;
            setStep("筛选选项未找到，关闭后重开 1/1：" + label);
            if (!performGlobalAction(GLOBAL_ACTION_BACK)) {
                stopSafely("筛选恢复失败：无法关闭面板，已停止");
                return;
            }
            handler.postDelayed(this::inspectActiveWindow, 1200L);
            return;
        }
        Log.w(TAG, "native filter failed label=" + label + " diagnostic=" + diagnostic);
        store.recordEvent(Platform.BOSS.name(), "info",
                "筛选失败诊断：" + label + "；" + diagnostic);
        store.recordEvent(Platform.BOSS.name(), "warning",
                "重开 1/1 后仍未找到选项，该条件未生效，跳过继续：" + label);
        nativeFilterRecovery.skip(nativeFilterStep);
        nativeFilterMisses = 0;
        nativeFilterLastMissAt = 0L;
        nativeFilterCategoryRequested = false;
        advanceNativeFilterStep("筛选项未渲染，跳过继续：" + label);
    }

    private boolean tapFilterControl(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo clickable = clickableAncestorOrSelf(node);
        if (clickable == null) return false;
        Rect bounds = new Rect();
        clickable.getBoundsInScreen(bounds);
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        int x = bounds.centerX();
        int y = bounds.centerY();
        if (x >= 0 && x < width && y >= 0 && y < height) {
            // BOSS 的筛选 RecyclerView 有时对 ACTION_CLICK 返回 true，但页面并未切换。
            // 坐标点击它真正可点的父节点，避免把“返回成功”误当成“筛选成功”。
            if (tap(x, y)) return true;
        }
        return clickNode(clickable == null ? node : clickable);
    }

    private static String filterPanelDiagnostic(AccessibilityNodeInfo root) {
        List<String> visibleTitles = new ArrayList<>();
        Set<String> uniqueTitles = new HashSet<>();
        for (AccessibilityNodeInfo node : findNodesById(root, "tv_condition_title")) {
            String text = nodeText(node).trim();
            if (node.isVisibleToUser() && !text.isEmpty() && uniqueTitles.add(text)) {
                visibleTitles.add(text);
            }
        }
        List<String> visibleOptions = new ArrayList<>();
        Set<String> uniqueOptions = new HashSet<>();
        for (AccessibilityNodeInfo node : findNodesById(root, "tv_option", "keywords_view_text")) {
            String text = nodeText(node).trim();
            if (!node.isVisibleToUser() || text.isEmpty() || !uniqueOptions.add(text)) continue;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            visibleOptions.add(text + "@" + bounds.top);
            if (visibleOptions.size() >= 30) break;
        }
        return "可见分类=" + String.join(",", visibleTitles)
                + "；可见选项=" + String.join(",", visibleOptions);
    }

    private static AccessibilityNodeInfo findFilterOptionInSection(
            AccessibilityNodeInfo root, String section, String option) {
        AccessibilityNodeInfo heading = null;
        int headingTop = Integer.MAX_VALUE;
        int nextHeadingTop = Integer.MAX_VALUE;
        List<AccessibilityNodeInfo> headings = findNodesById(root, "tv_condition_title");
        for (AccessibilityNodeInfo candidate : headings) {
            String text = nodeText(candidate);
            if (normalizeFilterText(text).startsWith(normalizeFilterText(section))) {
                heading = candidate;
                headingTop = topOf(candidate);
            } else if (candidate != null && topOf(candidate) > headingTop) {
                nextHeadingTop = Math.min(nextHeadingTop, topOf(candidate));
            }
        }
        List<AccessibilityNodeInfo> options = findNodesById(root, "tv_option", "keywords_view_text");
        if (heading == null) {
            for (AccessibilityNodeInfo candidate : options) {
                if (filterTextEquals(option, nodeText(candidate)) && candidate.isVisibleToUser()) {
                    return candidate;
                }
            }
            return null;
        }

        AccessibilityNodeInfo best = null;
        int bestTop = Integer.MAX_VALUE;
        for (AccessibilityNodeInfo candidate : options) {
            if (!filterTextEquals(option, nodeText(candidate))) continue;
            int top = topOf(candidate);
            if (top < headingTop || top >= nextHeadingTop) continue;
            if (top < bestTop) {
                best = candidate;
                bestTop = top;
            }
        }
        if (best != null) return best;
        for (AccessibilityNodeInfo candidate : options) {
            if (filterTextEquals(option, nodeText(candidate)) && candidate.isVisibleToUser()) {
                return candidate;
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo findVisibleNativeFilterOption(
            AccessibilityNodeInfo root, String option) {
        for (AccessibilityNodeInfo candidate : findNodesById(root, "tv_option", "keywords_view_text")) {
            if (candidate.isVisibleToUser() && filterTextEquals(option, nodeText(candidate))) {
                return candidate;
            }
        }
        return null;
    }

    static boolean filterTextEquals(String expected, String actual) {
        return normalizeFilterText(expected).equals(normalizeFilterText(actual));
    }

    private static String normalizeFilterText(String value) {
        return value == null ? "" : value.trim()
                .replace('\u00a0', ' ')
                .replace('\u2010', '-')
                .replace('\u2011', '-')
                .replace('\u2012', '-')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u2212', '-')
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    private boolean applySearchLatest(AccessibilityNodeInfo root) {
        if (!settings.latestFirst()) {
            settings.setLatestApplied(false);
            searchSubmitted = false;
            searchStartedAt = 0;
            return true;
        }
        if (searchLatestApplied) {
            searchSubmitted = false;
            searchStartedAt = 0;
            return true;
        }
        AccessibilityNodeInfo menuTitle = findTextExact(root, "排序");
        AccessibilityNodeInfo distanceOption = findTextExact(root, "距离优先");
        boolean menuOpen = menuTitle != null && distanceOption != null;
        if (menuOpen) {
            if (searchLatestApplied) {
                handler.postDelayed(this::inspectActiveWindow, 800L);
                return false;
            }
            AccessibilityNodeInfo latestOption = findTextExact(root, "最新优先");
            if (latestOption != null && clickNode(latestOption)) {
                searchLatestApplied = true;
                settings.setLatestApplied(true);
                setStep("搜索结果切换为“最新优先”");
                handler.postDelayed(this::inspectActiveWindow, 1800L);
                return false;
            }
            stopSafely("无法选择搜索结果的最新优先排序，已停止");
            return false;
        }

        AccessibilityNodeInfo currentSort = firstNonBlankNode(
                findTextExact(root, "最新优先"),
                findTextExact(root, "综合排序"));
        if (currentSort == null) {
            stopSafely("无法确认搜索结果排序，已停止");
            return false;
        }
        if ("最新优先".equals(nodeText(currentSort))) {
            searchLatestApplied = true;
            settings.setLatestApplied(true);
            searchSubmitted = false;
            searchStartedAt = 0;
            return true;
        }
        if (clickNode(currentSort)) {
            searchSortRequestedAt = System.currentTimeMillis();
            setStep("打开搜索结果排序菜单");
            handler.postDelayed(this::inspectActiveWindow, 1000L);
            return false;
        }
        stopSafely("无法打开搜索结果排序菜单，已停止");
        return false;
    }

    private void handleSearchPage(AccessibilityNodeInfo root) {
        if (searchStartedAt > 0
                && System.currentTimeMillis() - searchStartedAt > SEARCH_PAGE_TIMEOUT_MS) {
            finishCurrentSource("BOSS 自动搜索超时，停止当前搜索来源");
            return;
        }
        AccessibilityNodeInfo input = findById(root, "et_search");
        AccessibilityNodeInfo search = findById(root, "tv_search");
        if (input == null && search == null) {
            Log.w(TAG, "handleSearch missing input=" + (input == null)
                    + " button=" + (search == null)
                    + " attempts=" + searchActivationAttempts);
            if (!activateSearchInput(root)) return;
            handler.postDelayed(this::inspectActiveWindow, 900L);
            return;
        }
        if (input == null) {
            Log.w(TAG, "handleSearch missing input only, attempts="
                    + searchActivationAttempts);
            if (!activateSearchInput(root)) return;
            handler.postDelayed(this::inspectActiveWindow, 900L);
            return;
        }
        searchActivationAttempts = 0;
        if (!searchSubmitted) {
            if (currentSearchKeyword.isBlank()) {
                finishCurrentSource("搜索关键词为空，停止当前搜索来源");
                return;
            }
            boolean textSet = prepareSearchText(input);
            Log.i(TAG, "submitSearch textSet=" + textSet
                    + " submitted=false");
            if (!textSet) {
                setStep("BOSS 搜索输入写入失败，重试");
                handler.postDelayed(this::inspectActiveWindow, 600L);
                return;
            }
            boolean submitted = search != null && clickNode(search);
            if (!submitted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                submitted = input.performAction(
                        AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
            }
            searchSubmitted = submitted;
            Log.i(TAG, "submitSearch submit=" + searchSubmitted);
            setStep(searchSubmitted ? "提交 BOSS 搜索" : "BOSS 搜索提交失败");
            handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
            return;
        }
        handler.postDelayed(this::inspectActiveWindow, 900L);
    }

    private boolean activateSearchInput(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo container = firstNonBlankNode(
                findById(root, "constraintLayout_search_input"),
                findById(root, "tv_search_hint"));
        searchActivationAttempts++;
        if (container != null && clickNode(container)) {
            setStep("进入 BOSS 搜索输入框 " + searchActivationAttempts + "/3");
            return true;
        }
        if (searchActivationAttempts >= 3) {
            finishCurrentSource("BOSS 搜索输入框无法打开，停止当前搜索来源");
            return false;
        }
        Log.w(TAG, "search activator missing attempts=" + searchActivationAttempts);
        setStep("等待 BOSS 搜索输入框打开 " + searchActivationAttempts + "/3");
        return false;
    }

    private boolean prepareSearchText(AccessibilityNodeInfo input) {
        if (input == null) return false;
        if (!input.isFocused()) {
            input.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        }
        return setText(input, currentSearchKeyword);
    }

    private boolean isChatPage(AccessibilityNodeInfo root, String text) {
        return findById(root, "chat_functions") != null
                || findById(root, "editText_with_scrollbar") != null
                || findEditable(root) != null && text.contains("沟通");
    }

    private static boolean isImagePickerPage(AccessibilityNodeInfo root, String text) {
        return findById(root, "button_preview") != null
                && !findNodesById(root, "media_thumbnail").isEmpty();
    }

    private boolean isImageFlowState() {
        return state == State.WAITING_IMAGE_GALLERY
                || state == State.WAITING_IMAGE_CONFIRM;
    }

    static boolean isHardStopPage(String text) {
        return !hardStopEvidence(text).isBlank();
    }

    /**
     * Match individual prompt nodes/lines, rather than keywords anywhere in a JD.
     * The caller also removes job description modules and job title nodes.
     */
    static String hardStopEvidence(String text) {
        String value = JobRules.safe(text);
        if (value.isBlank()) return "";
        for (String rawLine : value.split("\\R")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            String prompt = line.replaceAll("\\s+", "")
                    .replaceFirst("[。！!：:]+$", "");
            boolean matched = prompt.matches("(?:安全验证|安全校验|身份验证|图形验证码|立即验证|验证身份)")
                    || prompt.matches("(?:请(?:您|先)?)?(?:完成|进行|通过)(?:以下|下方)?(?:安全验证|安全校验|身份验证)(?:后继续(?:使用|操作|访问|登录)?)?")
                    || prompt.matches("(?:请(?:您|先)?)?(?:拖动|滑动)滑块(?:.*(?:拼图|验证|最右侧|最右边|缺口).*)?")
                    || prompt.matches("(?:请(?:您|先)?)?(?:滑动|点击)完成验证")
                    || prompt.matches("(?:请(?:您|先)?)?(?:输入|填写)(?:手机|短信|图形|图片)?验证码(?:后继续(?:使用|操作|访问|登录)?)?")
                    || prompt.matches("(?:您的|你的|当前)?(?:账号|帐号|账户)(?:存在异常|异常|受限|已被限制|已被封禁|被封禁|被限制)(?:[，,。；;：:].*)?")
                    || prompt.matches("(?:您|你)?今日沟通人数已达上限(?:[，,。；;：:].*)?")
                    || prompt.matches("(?:请先登录|登录后查看)(?:后查看|后继续|岗位详情|职位详情|完整信息|联系方式|详情|更多信息)?");
            if (matched) return line.substring(0, Math.min(160, line.length()));
        }
        return "";
    }

    static boolean isSafetyContentBody(String resourceId) {
        if (resourceId == null) return false;
        // The observed JD body lives in ll_textmodule. Do not exclude every
        // tv_description: a real verification dialog may use that generic ID.
        return resourceId.equals(BOSS_PACKAGE + ":id/ll_textmodule")
                || resourceId.equals(BOSS_PACKAGE + ":id/tv_job_name")
                || resourceId.equals(BOSS_PACKAGE + ":id/tv_position_name");
    }

    static boolean isTransientRateLimitPage(String text) {
        return text.contains("访问行为异常")
                || text.contains("操作频繁")
                || text.contains("请稍后再试")
                || text.contains("系统繁忙");
    }

    static boolean isLoginPage(String text) {
        return text.contains("首次验证通过即注册BOSS直聘账号")
                || text.contains("微信登录") && text.contains("一键登录")
                || text.contains("登录/注册") && text.contains("其他方式登录");
    }

    private boolean canProcessAnother() {
        if (!settings.isRunning()) return false;
        if (processedJobs >= settings.maxJobsPerRun()) {
            if (isContinuousRun()) {
                beginContinuousRest("本批已达到岗位处理上限",
                        600 + new java.util.Random().nextInt(301));
            } else {
                stopSafely("本轮已达到岗位处理上限");
            }
            return false;
        }
        String account = settings.accountLabel(Platform.BOSS);
        int daily = store.countDeliveredToday(Platform.BOSS.name(), account);
        int hourly = store.countDeliveredLastHour(Platform.BOSS.name(), account);
        if (daily >= settings.dailyLimit()) {
            if (isContinuousRun()) {
                beginContinuousRest("今日投递额度已用完，等待次日",
                        secondsUntilTomorrow());
                return false;
            }
            stopSafely("今日投递已达到上限");
            return false;
        }
        if (hourly >= settings.hourlyLimit()) {
            if (isContinuousRun()) {
                beginContinuousRest("最近一小时额度已用完，等待下一小时", 3600);
                return false;
            }
            stopSafely("最近一小时投递已达到上限");
            return false;
        }
        return true;
    }

    private boolean isContinuousRun() {
        return settings.scheduleEnabled()
                && ScheduleManager.MODE_CONTINUOUS.equals(settings.scheduleMode());
    }

    private static int secondsUntilTomorrow() {
        java.util.Calendar next = java.util.Calendar.getInstance();
        next.add(java.util.Calendar.DAY_OF_MONTH, 1);
        next.set(java.util.Calendar.HOUR_OF_DAY, 0);
        next.set(java.util.Calendar.MINUTE, 5);
        next.set(java.util.Calendar.SECOND, 0);
        next.set(java.util.Calendar.MILLISECOND, 0);
        long millis = Math.max(1000L, next.getTimeInMillis() - System.currentTimeMillis());
        return (int) Math.min(Integer.MAX_VALUE, millis / 1000L);
    }

    private void beginContinuousRest(String reason, int seconds) {
        if (state == State.RESTING && continuousCycleRestart) return;
        state = State.RESTING;
        continuousCycleRestart = true;
        restPending = false;
        restUntil = System.currentTimeMillis() + Math.max(10, seconds) * 1000L;
        int minutes = Math.max(1, (seconds + 59) / 60);
        setStep(reason + "，约 " + minutes + " 分钟后自动继续");
        notifyRoundSummary(reason);
        handler.postDelayed(this::inspectActiveWindow,
                Math.max(10, seconds) * 1000L + 500L);
    }

    private void finishCurrentSource(String reason) {
        JobSource source = settings.jobSource();
        if (source == JobSource.RECOMMEND_AND_SEARCH
                && !searchPhaseStarted && !currentSearchKeyword.isBlank()) {
            homeExhausted = true;
            cityAppliedForRun = true;
            emptyScrolls = 0;
            listSwipes = 0;
            searchActivationAttempts = 0;
            sourceScanStartedAt = System.currentTimeMillis();
            swipeListToTop();
            setStep("首页推荐已扫描完，准备切换到关键词搜索："
                    + currentSearchKeyword);
            handler.postDelayed(this::inspectActiveWindow, 1600L);
            return;
        }
        // 从首页推荐切过来的搜索：搜完当前城市就回推荐，不继续切城市。
        // 目的是用搜索的多样性信号"纠偏"推荐算法后尽快回到推荐流。
        if (source == JobSource.RECOMMEND_AND_SEARCH && searchPhaseStarted && homeExhausted) {
            homeExhausted = false;
            searchPhaseStarted = false;
            searchAppliedForRun = false;
            searchSubmitted = false;
            searchLatestApplied = false;
            searchNativeFilterApplied = false;
            homeNativeFilterApplied = false;
            homeRecommendInternClicked = 0;
            homeRecommendNonInternClicked = 0;
            searchRoundProcessed = 0;
            searchActivationAttempts = 0;
            homeSourceReady = false;
            emptyScrolls = 0;
            listSwipes = 0;
            latestRecoverySwipes = 0;
            sourceScanStartedAt = System.currentTimeMillis();
            state = State.SCANNING;
            setStep("关键词搜索结束，返回首页推荐");
            launchBoss();
            handler.postDelayed(this::inspectActiveWindow, 1600L);
            return;
        }

        if (advanceSearchCityQueue()) return;

        if (isContinuousRun()) {
            beginContinuousRest(reason, adaptiveRestSeconds());
            return;
        }
        stopSafely(reason);
    }

    private int adaptiveRestSeconds() {
        java.util.Random random = new java.util.Random();
        if (roundDelivered > 0) return 8 * 60 + random.nextInt(121);
        if (roundFiltered > 0 || roundFailed > 0) {
            return 10 * 60 + random.nextInt(301);
        }
        consecutiveEmptyRounds++;
        if (consecutiveEmptyRounds >= 4) return 60 * 60;
        if (consecutiveEmptyRounds >= 2) return 30 * 60;
        return 15 * 60;
    }

    private void restartContinuousCycle() {
        if (!settings.isRunning()) return;
        resetSession();
        observedRunning = true;
        settings.setStatus("持续任务开始新一轮最新岗位扫描");
        setStep("重新打开 BOSS 并扫描最新岗位");
        launchBoss();
        updatePanel();
    }

    private boolean maybeStartScheduledRun() {
        if (!settings.scheduleEnabled()) return false;
        long dueAt = settings.scheduleNextAt();
        long now = System.currentTimeMillis();
        // 持续模式也尊重看护闹钟。失败停止后不能立即重开，否则会形成快速重试循环。
        if (!ScheduleManager.isDue(dueAt, now)) return false;
        if (!ScheduleManager.isAllowedNow(settings, now)) {
            ScheduleManager.scheduleNext(this);
            return false;
        }
        settings.startSession(now);
        settings.setRunning(true);
        resetSession();
        observedRunning = true;
        ScheduleManager.scheduleNext(this);
        settings.setStatus("定时任务已启动，等待 BOSS 岗位列表");
        setStep("切换到 BOSS 岗位列表");
        launchBoss();
        WeChatNotifier.sendAsync(this, "求职助手定时启动",
                "账号：" + settings.accountLabel(Platform.BOSS)
                        + "\n模式：" + (settings.dryRun() ? "只检查" : "实际沟通"));
        updatePanel();
        return true;
    }

    private void stopSafely(String reason) {
        nativeFilterRecovery.reset();
        releaseWakeLock();
        settings.setRunning(false);
        observedRunning = false;
        settings.setStatus(reason);
        settings.setStep(reason);
        if (reason.contains("用户手动停止") && isContinuousRun()) {
            settings.setScheduleEnabled(false);
            ScheduleManager.cancel(this);
        } else if (settings.scheduleEnabled()) {
            ScheduleManager.scheduleNext(this);
        }
        store.recordEvent(Platform.BOSS.name(), "warning", reason);
        state = State.SCANNING;
        aiBusy = false;
        aiRequestGeneration++;
        imageBusy = false;
        notifyRoundSummary(reason);
        WeChatNotifier.sendAsync(this, "求职助手已停止",
                reason + "\n账号：" + settings.accountLabel(Platform.BOSS)
                        + "\n今日已投递：" + store.countDeliveredToday(
                        Platform.BOSS.name(), settings.accountLabel(Platform.BOSS)));
        updatePanel();
    }

    private void stopForManualAction(String reason) {
        releaseWakeLock();
        observedRunning = false;
        settings.setRunning(false);
        settings.setStatus(reason);
        settings.setStep(reason);
        if (settings.scheduleEnabled()) {
            settings.setScheduleEnabled(false);
            ScheduleManager.cancel(this);
        }
        state = State.SCANNING;
        aiBusy = false;
        aiRequestGeneration++;
        imageBusy = false;
        store.recordEvent(Platform.BOSS.name(), "warning", reason);
        WeChatNotifier.sendAsync(this, "求职助手需要处理", reason);
        updatePanel();
    }

    private void notifyRoundSummary(String reason) {
        if (roundSummarySent) return;
        roundSummarySent = true;
        WeChatNotifier.sendAsync(this, "求职助手本轮小结",
                reason + "\n本次运行已投递：" + roundDelivered
                        + "\n已过滤：" + roundFiltered
                        + "\n失败：" + roundFailed
                        + "\n结果未知：" + roundUnknown
                        + "\n今日累计：" + store.countDeliveredToday(
                        Platform.BOSS.name(), settings.accountLabel(Platform.BOSS)));
    }

    private void maybeWarnQuota() {
        if (quotaWarningSent) return;
        int limit = settings.dailyLimit();
        if (limit <= 0) return;
        int used = store.countDeliveredToday(
                Platform.BOSS.name(), settings.accountLabel(Platform.BOSS));
        if (used < Math.max(1, (int) Math.ceil(limit * 0.8))) return;
        quotaWarningSent = true;
        int remaining = Math.max(0, limit - used);
        WeChatNotifier.sendAsync(this, "BOSS 今日额度预警",
                "今日已投递 " + used + " / " + limit
                        + "，剩余 " + remaining + " 次。");
    }

    private void beginTransientRecovery(String reason) {
        if (recoverableWaitCount >= 3) {
            stopForManualAction(reason + "，已连续等待 3 次");
            return;
        }
        int minutes = recoverableWaitCount == 0 ? 5
                : recoverableWaitCount == 1 ? 15 : 30;
        recoverableWaitCount++;
        state = State.RESTING;
        recoveryWait = true;
        continuousCycleRestart = false;
        restPending = false;
        restUntil = System.currentTimeMillis() + minutes * 60_000L;
        setStep(reason + "，约 " + minutes + " 分钟后自动重试（"
                + recoverableWaitCount + "/3）");
        handler.postDelayed(this::inspectActiveWindow,
                minutes * 60_000L + 500L);
    }

    private void resetSession() {
        sessionCardKeys.clear();
        handledIdentity = "";
        pendingIdentity = "";
        currentListTitle = "";
        currentListCompany = "";
        currentListSalary = "";
        currentListActive = "";
        selectFirstSearchCity();
        state = State.SCANNING;
        actions = 0;
        processedJobs = 0;
        unknownSamples = 0;
        unknownSinceMs = 0L;
        mainTabRecoveryAttempts = 0;
        emptyScrolls = 0;
        listSwipes = 0;
        sourceScanStartedAt = System.currentTimeMillis();
        latestRecoverySwipes = 0;
        latestResetForRun = false;
        searchAppliedForRun = false;
        homeRecommendInternClicked = 0;
        homeRecommendNonInternClicked = 0;
        searchRoundProcessed = 0;
        searchActivationAttempts = 0;
        searchSubmitted = false;
        searchLatestApplied = false;
        searchSortRequestedAt = 0L;
        searchLatestTapCount = 0;
        searchStartedAt = 0;
        cityAppliedForRun = false;
        citySearchEntered = false;
        cityConfirmClicked = false;
        cityPhase = 0;
        cityStartedAt = 0;
        cityLookupStartedAt = 0;
        cityEntryRecoveryAttempts = 0;
        searchPhaseStarted = settings.jobSource() == JobSource.SEARCH;
        homeSourceReady = false;
        homeExhausted = false;
        homeNativeFilterApplied = false;
        searchNativeFilterApplied = false;
        nativeFilterVerified = false;
        nativeFilterVerifyAttempts = 0;
        nativeFilterIsSearch = false;
        nativeFilterStep = 0;
        nativeFilterMisses = 0;
        nativeFilterStartedAt = 0;
        nativeFilterRecovery.reset();
        sessionDelivered = 0;
        roundDelivered = 0;
        roundFiltered = 0;
        roundFailed = 0;
        roundUnknown = 0;
        roundSummarySent = false;
        quotaWarningSent = false;
        restPending = false;
        runStartedAt = System.currentTimeMillis();
        continuousCycleRestart = false;
        restUntil = 0;
        aiBusy = false;
        aiRequestGeneration++;
        imageBusy = false;
        greetingAttempted = false;
        sendAndChatAttempted = false;
        deliveryTextConfirmed = false;
        deliverySentAt = 0;
        detailExpanded = false;
        deliveryButtonMisses = 0;
        imageFlowStarted = false;
        selectNextSearchKeyword();
        store.recordEvent(Platform.BOSS.name(), "info",
                "任务开始：" + (settings.dryRun() ? "只检查" : "实际沟通"));
    }

    private void selectNextSearchKeyword() {
        List<String> parsed = new ArrayList<>();
        for (String value : settings.searchKeywords().split("[,\\n，;；]+")) {
            String keyword = value.trim();
            if (!keyword.isEmpty() && !parsed.contains(keyword)) parsed.add(keyword);
        }
        if (parsed.isEmpty()) {
            searchKeywordQueue.clear();
            searchKeywordCursor = -1;
            currentSearchKeyword = "";
            return;
        }
        if (!parsed.equals(searchKeywordQueue)) {
            searchKeywordQueue.clear();
            searchKeywordQueue.addAll(parsed);
            searchKeywordCursor = 0;
        } else {
            searchKeywordCursor = (searchKeywordCursor + 1) % searchKeywordQueue.size();
        }
        currentSearchKeyword = searchKeywordQueue.get(searchKeywordCursor);
    }

    private void selectFirstSearchCity() {
        List<String> parsed = JobRules.splitCities(settings.searchCity());
        searchCityQueue.clear();
        searchCityQueue.addAll(parsed);
        searchCityCursor = parsed.isEmpty() ? -1 : 0;
        currentSearchCity = parsed.isEmpty() ? "" : searchCityQueue.get(0);
    }

    private String activeSearchCity() {
        if (currentSearchCity.isBlank()) selectFirstSearchCity();
        return currentSearchCity;
    }

    private boolean advanceSearchCityQueue() {
        if (searchCityQueue.isEmpty()) selectFirstSearchCity();
        if (searchCityQueue.isEmpty()) return false;
        if (searchCityCursor < 0) searchCityCursor = 0;
        if (searchCityCursor + 1 >= searchCityQueue.size()) return false;
        searchCityCursor++;
        currentSearchCity = searchCityQueue.get(searchCityCursor);

        handledIdentity = "";
        currentListTitle = "";
        currentListCompany = "";
        currentListSalary = "";
        currentListActive = "";
        cityAppliedForRun = false;
        citySearchEntered = false;
        cityConfirmClicked = false;
        cityPhase = 0;
        cityStartedAt = 0L;
        cityLookupStartedAt = 0L;
        cityEntryRecoveryAttempts = 0;
        searchAppliedForRun = false;
        searchSubmitted = false;
        searchLatestApplied = false;
        searchLatestTapCount = 0;
        searchStartedAt = 0L;
        searchActivationAttempts = 0;
        searchPhaseStarted = settings.jobSource() == JobSource.SEARCH;
        homeSourceReady = false;
        homeExhausted = false;
        homeNativeFilterApplied = false;
        searchNativeFilterApplied = false;
        nativeFilterIsSearch = false;
        nativeFilterStep = 0;
        nativeFilterMisses = 0;
        nativeFilterStartedAt = 0L;
        emptyScrolls = 0;
        listSwipes = 0;
        latestRecoverySwipes = 0;
        latestResetForRun = false;
        unknownSamples = 0;
        unknownSinceMs = 0L;
        runStartedAt = System.currentTimeMillis();
        sourceScanStartedAt = System.currentTimeMillis();
        settings.setLatestApplied(false);
        state = State.SCANNING;
        String step = "切换城市队列：" + currentSearchCity
                + "（" + (searchCityCursor + 1) + "/" + searchCityQueue.size() + "）";
        setStep(step);
        launchBoss();
        handler.postDelayed(this::inspectActiveWindow, ACTION_DELAY_MS);
        return true;
    }

    private void setStep(String step) {
        String previous = settings.step();
        settings.setStep(step);
        settings.setStatus(step);
        if (!step.equals(previous)) {
            store.recordEvent(Platform.BOSS.name(), "info", step);
        }
        updatePanel();
    }

    private void startBatchRest() {
        restPending = false;
        continuousCycleRestart = false;
        state = State.RESTING;
        int min = Math.max(10, settings.batchRestMinSeconds(Platform.BOSS));
        int max = Math.max(min, settings.batchRestMaxSeconds(Platform.BOSS));
        int seconds = min + new java.util.Random().nextInt(max - min + 1);
        restUntil = System.currentTimeMillis() + seconds * 1000L;
        setStep("本批完成，随机休息 " + seconds + " 秒");
        handler.postDelayed(this::inspectActiveWindow, seconds * 1000L + 500L);
    }

    private static String buildIdentity(String title, String company, String salary,
                                        String active, String hrName, String accountLabel) {
        String raw = Platform.BOSS.name() + "|" + JobRules.safe(accountLabel) + "|"
                + JobRules.safe(title) + "|" + JobRules.safe(company) + "|"
                + JobRules.safe(salary) + "|" + JobRules.safe(hrName);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : hash) out.append(String.format(Locale.ROOT, "%02x", b));
            return out.toString();
        } catch (Exception ignored) {
            return Integer.toHexString(raw.hashCode());
        }
    }

    private boolean clickNode(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo clickable = clickableAncestorOrSelf(node);
        if (clickable == null) return false;
        if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        Rect bounds = new Rect();
        clickable.getBoundsInScreen(bounds);
        return tap(bounds.centerX(), bounds.centerY());
    }

    private boolean clickJobCard(AccessibilityNodeInfo titleNode) {
        AccessibilityNodeInfo card = findJobCard(titleNode);
        if (card == null) return clickNode(titleNode);
        Rect bounds = new Rect();
        card.getBoundsInScreen(bounds);
        if (bounds.width() <= 0 || bounds.height() <= 0) return clickNode(titleNode);
        return tap(bounds.centerX(), bounds.centerY());
    }

    private AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node) {
        return clickableAncestorOrSelf(node);
    }

    private AccessibilityNodeInfo clickableAncestorOrSelf(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        while (current != null) {
            if (current.isVisibleToUser() && current.isClickable()) return current;
            current = current.getParent();
        }
        return node != null && node.isVisibleToUser() ? node : null;
    }

    private static AccessibilityNodeInfo findChatAttachmentButton(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo edit = findEditable(root);
        if (edit == null) return null;
        Rect editBounds = new Rect();
        edit.getBoundsInScreen(editBounds);
        AccessibilityNodeInfo best = null;
        int bestLeft = Integer.MAX_VALUE;
        List<AccessibilityNodeInfo> candidates = new ArrayList<>();
        collectClickable(root, candidates);
        for (AccessibilityNodeInfo node : candidates) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.left < editBounds.right) continue;
            if (bounds.top < editBounds.top - 120) continue;
            if (bounds.bottom > editBounds.bottom + 24) continue;
            if (bounds.left < bestLeft) {
                best = node;
                bestLeft = bounds.left;
            }
        }
        return best;
    }

    private static AccessibilityNodeInfo findChatSendButton(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo edit = findEditable(root);
        if (edit == null) return null;
        Rect editBounds = new Rect();
        edit.getBoundsInScreen(editBounds);
        AccessibilityNodeInfo best = null;
        int bestLeft = -1;
        List<AccessibilityNodeInfo> candidates = new ArrayList<>();
        collectClickable(root, candidates);
        for (AccessibilityNodeInfo node : candidates) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.left < editBounds.right - 8) continue;
            if (bounds.top < editBounds.top - 120) continue;
            if (bounds.bottom > editBounds.bottom + 24) continue;
            if (bounds.left > bestLeft) {
                best = node;
                bestLeft = bounds.left;
            }
        }
        return best;
    }

    private static void collectClickable(AccessibilityNodeInfo node,
                                         List<AccessibilityNodeInfo> result) {
        if (node == null) return;
        if (node.isVisibleToUser() && node.isClickable()) result.add(node);
        for (int i = 0; i < node.getChildCount(); i++) {
            collectClickable(node.getChild(i), result);
        }
    }

    private boolean tap(float x, float y) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 120))
                .build();
        return dispatchGestureSafely(gesture);
    }

    private boolean tapNodeCenter(AccessibilityNodeInfo node) {
        if (node == null) return false;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (bounds.width() <= 0 || bounds.height() <= 0) return false;
        return tap(bounds.centerX(), bounds.centerY());
    }

    private void swipeList() {
        listSwipes++;
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        Path path = new Path();
        path.moveTo(width * 0.5f, height * 0.78f);
        path.lineTo(width * 0.5f, height * 0.28f);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 450))
                .build();
        dispatchGestureSafely(gesture);
    }

    private void swipeFilterPanel() {
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        Path path = new Path();
        path.moveTo(width * 0.65f, height * 0.78f);
        path.lineTo(width * 0.65f, height * 0.34f);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 520))
                .build();
        dispatchGestureSafely(gesture);
    }

    private void swipeFilterPanelToTop() {
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        Path path = new Path();
        path.moveTo(width * 0.65f, height * 0.28f);
        path.lineTo(width * 0.65f, height * 0.78f);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 480))
                .build();
        dispatchGestureSafely(gesture);
    }

    private void swipeListToTop() {
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        Path path = new Path();
        path.moveTo(width * 0.5f, height * 0.28f);
        path.lineTo(width * 0.5f, height * 0.78f);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 450))
                .build();
        dispatchGestureSafely(gesture);
    }

    private boolean dispatchGestureSafely(GestureDescription gesture) {
        try {
            return dispatchGesture(gesture, null, null);
        } catch (Exception error) {
            setStep("无障碍手势连接中断，等待恢复");
            handler.postDelayed(this::inspectActiveWindow, 1500L);
            return false;
        }
    }

    private boolean setText(AccessibilityNodeInfo node, String value) {
        if (node == null) return false;
        android.os.Bundle args = new android.os.Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private static AccessibilityNodeInfo findSentGreeting(AccessibilityNodeInfo root,
                                                          String greeting) {
        if (root == null || JobRules.safe(greeting).isBlank()) return null;
        for (AccessibilityNodeInfo node : findNodesById(root, "tv_content_text")) {
            if (matchesSentGreeting(nodeText(node), greeting)) return node;
        }
        return null;
    }

    static boolean matchesSentGreeting(String messageText, String greeting) {
        String actual = canonicalMessage(messageText);
        String expected = canonicalMessage(greeting);
        if (actual.isBlank() || expected.isBlank()) return false;
        return actual.equals(expected)
                || (expected.length() >= 12 && actual.contains(expected));
    }

    private static boolean chatInputContains(AccessibilityNodeInfo input, String greeting) {
        if (input == null) return false;
        String value = nodeText(input);
        CharSequence hint = input.getHintText();
        if (hint != null && value.trim().equals(hint.toString().trim())) value = "";
        return matchesSentGreeting(value, greeting);
    }

    private static String canonicalMessage(String value) {
        if (value == null) return "";
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (!Character.isWhitespace(ch) && ch != '\u00A0'
                    && ch != '\u200B' && ch != '\uFEFF') {
                result.append(ch);
            }
        }
        return result.toString();
    }

    private static AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findEditable(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private static List<AccessibilityNodeInfo> findNodesById(AccessibilityNodeInfo root,
                                                             String... shortIds) {
        List<AccessibilityNodeInfo> result = new ArrayList<>();
        for (String shortId : shortIds) {
            collectById(root, "com.hpbr.bosszhipin:id/" + shortId, result);
        }
        return result;
    }

    private static List<AccessibilityNodeInfo> findNodesByIdWithBounds(
            AccessibilityNodeInfo root, String shortId) {
        List<AccessibilityNodeInfo> result = new ArrayList<>();
        collectByIdWithBounds(root, "com.hpbr.bosszhipin:id/" + shortId, result);
        return result;
    }

    private static void collectByIdWithBounds(AccessibilityNodeInfo node, String id,
                                              List<AccessibilityNodeInfo> result) {
        if (node == null) return;
        if (id.equals(node.getViewIdResourceName())) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (bounds.width() > 0 && bounds.height() > 0) result.add(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectByIdWithBounds(node.getChild(i), id, result);
        }
    }

    private static void collectById(AccessibilityNodeInfo node, String id,
                                    List<AccessibilityNodeInfo> result) {
        if (node == null) return;
        if (node.isVisibleToUser() && id.equals(node.getViewIdResourceName())) {
            result.add(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectById(node.getChild(i), id, result);
        }
    }

    private static AccessibilityNodeInfo findById(AccessibilityNodeInfo root, String shortId) {
        if (root == null) return null;
        String fullId = shortId.contains(":id/") ? shortId
                : "com.hpbr.bosszhipin:id/" + shortId;
        if (root.isVisibleToUser() && fullId.equals(root.getViewIdResourceName())) return root;
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo found = findById(root.getChild(i), fullId);
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo findAncestorById(AccessibilityNodeInfo node,
                                                           String shortId) {
        if (node == null) return null;
        String fullId = shortId.contains(":id/") ? shortId
                : "com.hpbr.bosszhipin:id/" + shortId;
        AccessibilityNodeInfo current = node;
        while (current != null) {
            if (fullId.equals(current.getViewIdResourceName())) return current;
            current = current.getParent();
        }
        return null;
    }

    private static AccessibilityNodeInfo findJobCard(AccessibilityNodeInfo titleNode) {
        AccessibilityNodeInfo byId = findAncestorById(titleNode, "view_job_card");
        if (byId == null) byId = findAncestorById(titleNode, "boss_job_card_view");
        if (byId != null) return byId;
        AccessibilityNodeInfo current = titleNode == null ? null : titleNode.getParent();
        for (int depth = 0; current != null && depth < 5; depth++) {
            if (findById(current, "tv_company_name") != null
                    || findById(current, "tv_employer") != null) {
                return current;
            }
            current = current.getParent();
        }
        return titleNode == null ? null : titleNode.getParent();
    }

    private static AccessibilityNodeInfo findTextExact(AccessibilityNodeInfo root, String value) {
        if (root == null) return null;
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(value);
        for (AccessibilityNodeInfo node : nodes) {
            if (node.isVisibleToUser() && nodeText(node).trim().equals(value)) return node;
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo found = findTextExact(root.getChild(i), value);
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo findTextWithBounds(AccessibilityNodeInfo root,
                                                            String value) {
        if (root == null) return null;
        if (value.equals(nodeText(root).trim())) {
            Rect bounds = new Rect();
            root.getBoundsInScreen(bounds);
            if (bounds.width() > 0 && bounds.height() > 0) return root;
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo found = findTextWithBounds(root.getChild(i), value);
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo findTextStartsWith(
            AccessibilityNodeInfo root, String prefix) {
        if (root == null) return null;
        List<AccessibilityNodeInfo> nodes =
                root.findAccessibilityNodeInfosByText(prefix);
        for (AccessibilityNodeInfo node : nodes) {
            if (node.isVisibleToUser() && nodeText(node).startsWith(prefix)) return node;
        }
        return null;
    }

    private static AccessibilityNodeInfo findContentDescription(AccessibilityNodeInfo root,
                                                                String value) {
        if (root == null) return null;
        CharSequence description = root.getContentDescription();
        if (root.isVisibleToUser() && description != null
                && description.toString().trim().equals(value)) return root;
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo found = findContentDescription(root.getChild(i), value);
            if (found != null) return found;
        }
        return null;
    }

    private static String textById(AccessibilityNodeInfo root, String... ids) {
        for (String id : ids) {
            AccessibilityNodeInfo node = findById(root, id);
            String value = nodeText(node);
            if (!value.isBlank()) return value;
        }
        return "";
    }

    private static String treeText(AccessibilityNodeInfo root) {
        StringBuilder builder = new StringBuilder();
        appendText(root, builder, 0);
        return builder.toString();
    }

    private static void appendText(AccessibilityNodeInfo node, StringBuilder builder, int depth) {
        appendText(node, builder, depth, false);
    }

    private static String safetyPageText(AccessibilityNodeInfo root) {
        StringBuilder builder = new StringBuilder();
        appendText(root, builder, 0, true);
        return builder.toString();
    }

    private static void appendText(AccessibilityNodeInfo node, StringBuilder builder, int depth,
                                   boolean safetyOnly) {
        if (node == null || depth > 80 || builder.length() > 12000) return;
        if (safetyOnly && isSafetyContentBody(node.getViewIdResourceName())) return;
        String text = nodeText(node);
        if (!text.isBlank() && (!safetyOnly || node.isVisibleToUser())) {
            builder.append(text).append('\n');
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            appendText(node.getChild(i), builder, depth + 1, safetyOnly);
        }
    }

    private static String nodeText(AccessibilityNodeInfo node) {
        if (node == null) return "";
        CharSequence text = node.getText();
        if (text != null && !text.toString().isBlank()) return text.toString().trim();
        CharSequence description = node.getContentDescription();
        return description == null ? "" : description.toString().trim();
    }

    private static int topOf(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        return bounds.top;
    }

    private static int leftOf(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        return bounds.left;
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : JobRules.safe(second);
    }

    private static AccessibilityNodeInfo firstNonBlankNode(AccessibilityNodeInfo... nodes) {
        for (AccessibilityNodeInfo node : nodes) {
            if (node != null) return node;
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private void updateWakeLock(boolean running) {
        if (!running) {
            releaseWakeLock();
            return;
        }
        if (wakeLock == null) {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            if (power == null) return;
            wakeLock = power.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                            | PowerManager.ACQUIRE_CAUSES_WAKEUP
                            | PowerManager.ON_AFTER_RELEASE,
                    "JobAssistant:Automation");
            wakeLock.setReferenceCounted(false);
        }
        try {
            if (!wakeLock.isHeld()) wakeLock.acquire();
        } catch (SecurityException error) {
            Log.w(TAG, "screen wake lock denied", error);
            wakeLock = null;
        }
    }

    private void releaseWakeLock() {
        if (wakeLock == null) return;
        try {
            if (wakeLock.isHeld()) wakeLock.release();
        } catch (RuntimeException ignored) {
        } finally {
            wakeLock = null;
        }
    }

    private void createRunNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(
                RUN_NOTIFICATION_CHANNEL, "自动任务运行状态",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("显示自动投递进度，并提供停止任务操作");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private void registerControlReceiver() {
        if (controlReceiverRegistered) return;
        IntentFilter filter = new IntentFilter(ACTION_STOP_RUN);
        registerReceiver(controlReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        controlReceiverRegistered = true;
    }

    private void unregisterControlReceiver() {
        if (!controlReceiverRegistered) return;
        try {
            unregisterReceiver(controlReceiver);
        } catch (IllegalArgumentException ignored) {
        } finally {
            controlReceiverRegistered = false;
        }
    }

    private void ensureRunMediaSession() {
        if (runMediaSession != null) return;
        runMediaSession = new MediaSession(this, "JobAssistantRun");
        runMediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onStop() {
                handler.post(() -> stopSafely("用户手动停止"));
            }
        });
        runMediaSession.setActive(true);
    }

    private void releaseRunMediaSession() {
        if (runMediaSession == null) return;
        try {
            runMediaSession.setActive(false);
            runMediaSession.release();
        } catch (RuntimeException ignored) {
        } finally {
            runMediaSession = null;
        }
    }

    private void updateRunNotification() {
        if (settings == null || store == null) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (!settings.isRunning()) {
            cancelRunNotification();
            return;
        }
        int daily = store.countDeliveredToday(
                Platform.BOSS.name(), settings.accountLabel(Platform.BOSS));
        int hourly = store.countDeliveredLastHour(
                Platform.BOSS.name(), settings.accountLabel(Platform.BOSS));
        String source = currentActualJobSource().label;
        String keyword = currentActualSearchKeyword();
        if (!keyword.isBlank()) source += " · " + keyword;
        String title = settings.dryRun() ? "岗位检查进行中" : "自动投递进行中";
        String step = JobRules.safe(settings.step()).trim();
        String metrics = "今日 " + daily + "/" + settings.dailyLimit()
                + " · 本小时 " + hourly + "/" + settings.hourlyLimit();
        String signature = title + "|" + source + "|" + step + "|" + metrics;
        if (signature.equals(lastNotificationSignature)) return;

        ensureRunMediaSession();
        runMediaSession.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_STOP)
                .setState(PlaybackState.STATE_PLAYING,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build());

        Intent openIntent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 7402, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stopIntent = new Intent(ACTION_STOP_RUN).setPackage(getPackageName());
        PendingIntent stopPending = PendingIntent.getBroadcast(this, 7403, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, RUN_NOTIFICATION_CHANNEL)
                : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(step)
                .setSubText(source + " · " + metrics)
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(runMediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1))
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(false)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_notification_open, "打开助手", openPending).build())
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_notification_stop, "停止任务", stopPending).build());
        try {
            manager.notify(RUN_NOTIFICATION_ID, builder.build());
            lastNotificationSignature = signature;
        } catch (SecurityException error) {
            Log.w(TAG, "run notification denied", error);
        }
    }

    private void cancelRunNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(RUN_NOTIFICATION_ID);
        releaseRunMediaSession();
        lastNotificationSignature = "";
    }

    private void createPanel() {
        removePanel();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(8), dp(6), dp(8), dp(6));
        panel.setBackgroundColor(Color.rgb(190, 52, 47));
        panel.setAlpha(0.94f);

        panelStatus = new TextView(this);
        panelStatus.setTextColor(Color.WHITE);
        panelStatus.setTextSize(11);
        panelStatus.setMaxLines(3);
        panelStatus.setGravity(Gravity.CENTER);
        panelStatus.setPadding(0, dp(4), 0, dp(4));
        panelStatus.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private int startX;
            private int startY;
            private boolean moved;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (event == null || panelParams == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startX = panelParams.x;
                        startY = panelParams.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (Math.abs(dx) > dp(5) || Math.abs(dy) > dp(5)) moved = true;
                        if (moved) {
                            panelParams.x = startX - Math.round(dx);
                            panelParams.y = startY + Math.round(dy);
                            try {
                                windowManager.updateViewLayout(panel, panelParams);
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            long pressMs = event.getEventTime() - event.getDownTime();
                            if (pressMs >= 600L) {
                                setPanelExpanded(!panelExpanded);
                            } else {
                                view.performClick();
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                    default:
                        return false;
                }
            }
        });
        panelStatus.setOnClickListener(v -> {
            if (!settings.isRunning()) return;
            if (panelExpanded) {
                setPanelExpanded(false);
            } else {
                stopSafely("用户手动停止");
            }
        });
        panel.addView(panelStatus, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout buttons = new LinearLayout(this);
        panelControls = buttons;
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button collapse = panelButton("收起");
        collapse.setOnClickListener(v -> setPanelExpanded(false));
        Button stop = panelButton("停止");
        stop.setTextColor(Color.WHITE);
        stop.setBackgroundColor(Color.rgb(190, 52, 47));
        stop.setOnClickListener(v -> stopSafely("用户手动停止"));
        buttons.addView(collapse, new LinearLayout.LayoutParams(0, dp(30), 1f));
        buttons.addView(stop, new LinearLayout.LayoutParams(0, dp(30), 1f));
        panel.addView(buttons);

        panelParams = new WindowManager.LayoutParams(
                dp(72), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.END;
        panelParams.x = dp(4);
        panelParams.y = dp(180);
        windowManager.addView(panel, panelParams);
        setPanelExpanded(false);
        updatePanel();
    }

    private void updatePanel() {
        if (settings == null) return;
        updateRunNotification();
        if (panelStatus == null || panel == null) return;
        if (!settings.isRunning() || !isBossForeground()) {
            panel.setVisibility(View.GONE);
            return;
        }
        panel.setVisibility(View.VISIBLE);
        if (!panelExpanded) {
            panelStatus.setText("点此停止");
            return;
        }
        int daily = store == null ? 0 : store.countDeliveredToday(
                Platform.BOSS.name(), settings.accountLabel(Platform.BOSS));
        panelStatus.setText(settings.isRunning() ? settings.step() : "已停止\n" + settings.status()
                + "\n" + (settings.dryRun() ? "只检查" : "会实际沟通")
                + " · 今日 " + daily + "/" + settings.dailyLimit());
    }

    private void setPanelExpanded(boolean expanded) {
        panelExpanded = expanded;
        if (panel == null || panelStatus == null || panelParams == null) return;
        if (panelControls != null) {
            panelControls.setVisibility(expanded ? View.VISIBLE : View.GONE);
        }
        panel.setBackgroundColor(expanded
                ? Color.rgb(0, 105, 92) : Color.rgb(190, 52, 47));
        panel.setPadding(dp(expanded ? 8 : 4), dp(expanded ? 6 : 2),
                dp(expanded ? 8 : 4), dp(expanded ? 6 : 2));
        panelStatus.setMaxLines(expanded ? 3 : 1);
        panelStatus.setTextSize(expanded ? 11 : 12);
        panelParams.width = dp(expanded ? 160 : 72);
        try {
            windowManager.updateViewLayout(panel, panelParams);
        } catch (Exception ignored) {
        }
        updatePanel();
    }

    private Button panelButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(11);
        button.setAllCaps(false);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private void removePanel() {
        if (panel != null && windowManager != null) {
            try {
                windowManager.removeView(panel);
            } catch (Exception ignored) {
            }
        }
        panel = null;
    }

    private void launchBoss() {
        Intent intent = getPackageManager().getLaunchIntentForPackage(BOSS_PACKAGE);
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(intent);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

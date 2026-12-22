package com.getjobs.mobile;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RunStatusViewModel extends AndroidViewModel {
    static final class Snapshot {
        boolean running;
        boolean dryRun;
        String status = "";
        String step = "";
        int daily;
        int hourly;
        int dailyLimit;
        int hourlyLimit;
        JobStore.SessionStats session = new JobStore.SessionStats();
        List<JobStore.ReasonCount> reasons = Collections.emptyList();
        List<JobStore.TaskEvent> events = Collections.emptyList();
        List<String> recentRows = Collections.emptyList();
        int historyCount;
    }

    private static final long REFRESH_INTERVAL_MS = 2500L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final MutableLiveData<Snapshot> snapshot = new MutableLiveData<>();
    private final Runnable refreshTask = this::loadSnapshot;
    private final JobStore store;
    private boolean active;

    public RunStatusViewModel(Application application) {
        super(application);
        store = new JobStore(application);
    }

    LiveData<Snapshot> snapshot() {
        return snapshot;
    }

    void start() {
        if (active) return;
        active = true;
        scheduleRefresh(0L);
    }

    void stop() {
        active = false;
        mainHandler.removeCallbacks(refreshTask);
    }

    void refreshNow() {
        if (!active) return;
        mainHandler.removeCallbacks(refreshTask);
        scheduleRefresh(0L);
    }

    private void scheduleRefresh(long delayMs) {
        mainHandler.removeCallbacks(refreshTask);
        mainHandler.postDelayed(refreshTask, delayMs);
    }

    private void loadSnapshot() {
        if (!active) return;
        executor.execute(() -> {
            Snapshot value = new Snapshot();
            try {
                Application app = getApplication();
                AppSettings settings = new AppSettings(app);
                Platform platform = settings.activePlatform();
                String account = settings.accountLabel(platform);
                value.running = settings.isRunning();
                value.dryRun = settings.dryRun(platform);
                value.status = settings.status();
                value.step = settings.step();
                value.daily = store.countDeliveredToday(platform.name(), account);
                value.hourly = store.countDeliveredLastHour(platform.name(), account);
                value.dailyLimit = settings.dailyLimit();
                value.hourlyLimit = settings.hourlyLimit();
                long since = settings.sessionStartedAt();
                value.session = store.sessionStats(platform.name(), account, since);
                value.reasons = since > 0L
                        ? store.filterReasonsSince(platform.name(), account, since, 4)
                        : new ArrayList<>();
                value.events = since > 0L
                        ? store.recentEventsSince(platform.name(), since, 5)
                        : store.recentEvents(platform.name(), 5);
                value.recentRows = since > 0L
                        ? store.recentRowsSince(platform.name(), account, since, 3)
                        : new ArrayList<>();
                value.historyCount = store.countPlatformJobs(platform.name(), account);
            } catch (RuntimeException ignored) {
                // Keep the last valid snapshot; the next refresh can recover.
            }
            snapshot.postValue(value);
            if (active) scheduleRefresh(REFRESH_INTERVAL_MS);
        });
    }

    @Override
    protected void onCleared() {
        active = false;
        mainHandler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        store.close();
    }
}

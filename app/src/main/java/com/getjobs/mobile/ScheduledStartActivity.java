package com.getjobs.mobile;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

public class ScheduledStartActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppSettings settings = new AppSettings(this);
        settings.setLatestApplied(false);
        if (settings.isRunning()) {
            settings.setStatus("定时检查：上一轮仍在运行，本轮不重复启动");
            ScheduleManager.scheduleNext(this);
            finish();
            return;
        }
        ScheduleManager.scheduleNext(this);
        KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (keyguard != null && keyguard.isKeyguardLocked()) {
            settings.setRunning(false);
            settings.setStatus("定时启动已跳过：手机处于锁屏状态");
            settings.setStep("解锁手机后等待下一轮定时任务");
            WeChatNotifier.sendAsync(this, "求职助手定时任务已跳过",
                    "手机处于锁屏状态，请解锁后等待下一轮");
            finish();
            return;
        }
        if (!accessibilityEnabled()) {
            settings.setRunning(false);
            settings.setStatus("定时启动失败：无障碍服务未开启");
            settings.setStep("请在助手中重新开启无障碍服务");
            finish();
            return;
        }
        settings.startSession(System.currentTimeMillis());
        settings.setRunning(true);
        settings.setStatus("定时任务已启动，正在准备 BOSS 岗位列表");
        settings.setStep("切换到 BOSS 岗位列表");
        Intent launch = getPackageManager().getLaunchIntentForPackage(
                Platform.BOSS.packageName);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(launch);
        } else {
            settings.setRunning(false);
            settings.setStatus("定时启动失败：无法打开 BOSS");
        }
        finish();
    }

    private boolean accessibilityEnabled() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName component = new ComponentName(this, BossAccessibilityService.class);
        return enabled.contains(component.flattenToString())
                || enabled.contains(getPackageName() + "/.BossAccessibilityService");
    }
}

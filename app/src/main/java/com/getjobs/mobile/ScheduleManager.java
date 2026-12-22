package com.getjobs.mobile;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ScheduleManager {
    private static final int REQUEST_CODE = 4107;
    private static final Pattern TIME = Pattern.compile("^([01]?\\d|2[0-3]):([0-5]\\d)$");
    static final String MODE_CONTINUOUS = "continuous";
    static final String MODE_INTERVAL = "interval";
    static final String MODE_DAILY = "daily";

    private ScheduleManager() {
    }

    static void apply(Context context, boolean enabled) {
        AppSettings settings = new AppSettings(context);
        settings.setScheduleEnabled(enabled);
        if (enabled) {
            scheduleNext(context);
        } else {
            cancel(context);
        }
    }

    static void scheduleNext(Context context) {
        AppSettings settings = new AppSettings(context);
        Log.i("ScheduleManager", "scheduleNext enabled=" + settings.scheduleEnabled()
                + " platform=" + settings.activePlatform()
                + " mode=" + settings.scheduleMode());
        AlarmManager alarmManager =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pendingIntent = pendingIntent(context);
        if (alarmManager == null) {
            Log.w("ScheduleManager", "alarmManager unavailable");
            return;
        }
        if (!settings.scheduleEnabled()
                || settings.activePlatform() != Platform.BOSS) {
            cancel(context);
            return;
        }
        long now = System.currentTimeMillis();
        long nextAt;
        if (MODE_CONTINUOUS.equals(settings.scheduleMode())) {
            // Continuous mode is driven by the accessibility service. This alarm is only
            // a watchdog that can restart the service after Android kills the process.
            nextAt = now + 30L * 60_000L;
        } else if (MODE_DAILY.equals(settings.scheduleMode())) {
            int[] hourMinute = parse(settings.scheduleTime());
            if (hourMinute == null) {
                cancel(context);
                return;
            }
            nextAt = nextDaily(now, hourMinute[0], hourMinute[1]);
        } else {
            int[] windowStart = parse(settings.scheduleWindowStart());
            int[] windowEnd = parse(settings.scheduleWindowEnd());
            if (windowStart == null || windowEnd == null) {
                cancel(context);
                return;
            }
            long candidate = now + Math.max(10, settings.scheduleIntervalMinutes()) * 60_000L;
            nextAt = insideWindow(candidate, windowStart, windowEnd)
                    ? candidate
                    : nextWindowStart(candidate, windowStart);
        }
        settings.setScheduleNextAt(nextAt);
        Log.i("ScheduleManager", "nextAt=" + nextAt);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, nextAt, pendingIntent);
            } else {
                alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, nextAt, pendingIntent);
            }
        } catch (SecurityException error) {
            Log.w("ScheduleManager", "exact/inexact alarm rejected", error);
            // The accessibility service also checks scheduleNextAt while the app is alive.
        }
    }

    private static long nextDaily(long now, int hour, int minute) {
        Calendar next = Calendar.getInstance();
        next.setTimeInMillis(now);
        next.set(Calendar.HOUR_OF_DAY, hour);
        next.set(Calendar.MINUTE, minute);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= now) {
            next.add(Calendar.DAY_OF_MONTH, 1);
        }
        return next.getTimeInMillis();
    }

    static boolean insideWindow(long timestamp, int[] start, int[] end) {
        int startMinute = start[0] * 60 + start[1];
        int endMinute = end[0] * 60 + end[1];
        if (startMinute == endMinute) return true;
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(timestamp);
        int minute = calendar.get(Calendar.HOUR_OF_DAY) * 60
                + calendar.get(Calendar.MINUTE);
        if (startMinute < endMinute) {
            return minute >= startMinute && minute < endMinute;
        }
        return minute >= startMinute || minute < endMinute;
    }

    static boolean isAllowedNow(AppSettings settings, long now) {
        if (MODE_CONTINUOUS.equals(settings.scheduleMode())) return true;
        if (MODE_DAILY.equals(settings.scheduleMode())) return true;
        int[] start = parse(settings.scheduleWindowStart());
        int[] end = parse(settings.scheduleWindowEnd());
        return start != null && end != null && insideWindow(now, start, end);
    }

    static boolean isDue(long dueAt, long now) {
        return dueAt > 0L && now >= dueAt;
    }

    static long nextWindowStart(long after, int[] start) {
        Calendar next = Calendar.getInstance();
        next.setTimeInMillis(after);
        next.set(Calendar.HOUR_OF_DAY, start[0]);
        next.set(Calendar.MINUTE, start[1]);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= after) {
            next.add(Calendar.DAY_OF_MONTH, 1);
        }
        return next.getTimeInMillis();
    }

    static boolean isValidInterval(String value) {
        try {
            int minutes = Integer.parseInt(value == null ? "" : value.trim());
            return minutes >= 10 && minutes <= 1440;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    static void cancel(Context context) {
        AlarmManager alarmManager =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) alarmManager.cancel(pendingIntent(context));
        new AppSettings(context).setScheduleNextAt(0L);
    }

    static boolean isValid(String time) {
        return parse(time) != null;
    }

    static String normalize(String time) {
        int[] hourMinute = parse(time);
        if (hourMinute == null) return "08:30";
        return String.format(java.util.Locale.ROOT, "%02d:%02d",
                hourMinute[0], hourMinute[1]);
    }

    private static int[] parse(String value) {
        if (value == null) return null;
        Matcher matcher = TIME.matcher(value.trim());
        if (!matcher.matches()) return null;
        return new int[]{Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2))};
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, ScheduledStartActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}

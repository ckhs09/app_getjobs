package com.getjobs.mobile;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

final class JobStore extends SQLiteOpenHelper {
    private static final String DB_NAME = "boss_mobile_jobs.db";
    private static final int DB_VERSION = 15;

    JobStore(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    static final class JobRow {
        long id;
        String platform;
        String accountLabel;
        String source;
        String searchKeyword;
        String identity;
        String title;
        String company;
        String salary;
        String experience;
        String degree;
        String hrActive;
        String status;
        String reason;
        String imageStatus;
        int aiScore;
        String aiEvidence;
        String aiGaps;
        String aiGreeting;
        String aiGreetingSource;
        String aiAudit;
        long updatedAt;
    }

    static final class TaskEvent {
        long id;
        String platform;
        String type;
        String message;
        long createdAt;
    }

    static final class SessionStats {
        int total;
        int delivered;
        int pending;
        int filtered;
        int failed;
    }

    static final class ReasonCount {
        String reason;
        int count;
    }

    static final class FilterStats {
        int total;
        int delivered;
        int pending;
        int filtered;
        int unknown;
        int failed;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("""
                CREATE TABLE jobs (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  platform TEXT NOT NULL DEFAULT 'BOSS',
                  account_label TEXT NOT NULL DEFAULT '',
                  job_source TEXT NOT NULL DEFAULT '',
                  search_keyword TEXT NOT NULL DEFAULT '',
                  identity TEXT NOT NULL UNIQUE,
                  title TEXT NOT NULL,
                  company TEXT NOT NULL DEFAULT '',
                  salary TEXT NOT NULL DEFAULT '',
                  experience TEXT NOT NULL DEFAULT '',
                  degree TEXT NOT NULL DEFAULT '',
                  hr_active TEXT NOT NULL DEFAULT '',
                  status TEXT NOT NULL,
                  reason TEXT NOT NULL DEFAULT '',
                  image_status TEXT NOT NULL DEFAULT '',
                  ai_score INTEGER NOT NULL DEFAULT 0,
                  ai_evidence TEXT NOT NULL DEFAULT '',
                  ai_gaps TEXT NOT NULL DEFAULT '',
                  ai_greeting TEXT NOT NULL DEFAULT '',
                  ai_greeting_source TEXT NOT NULL DEFAULT '',
                  ai_audit TEXT NOT NULL DEFAULT '',
                  first_seen_at INTEGER NOT NULL,
                  updated_at INTEGER NOT NULL
                )
                """);
        db.execSQL("CREATE INDEX idx_jobs_status_time ON jobs(status, updated_at)");
        db.execSQL("CREATE INDEX idx_jobs_platform_time ON jobs(platform, updated_at)");
        db.execSQL("CREATE INDEX idx_jobs_account_time "
                + "ON jobs(platform, account_label, updated_at)");
        createEventTable(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN platform TEXT NOT NULL DEFAULT 'BOSS'");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_jobs_platform_time "
                    + "ON jobs(platform, updated_at)");
        }
        if (oldVersion < 3) {
            createEventTable(db);
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN account_label TEXT NOT NULL DEFAULT ''");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_jobs_account_time "
                    + "ON jobs(platform, account_label, updated_at)");
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN experience TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE jobs ADD COLUMN degree TEXT NOT NULL DEFAULT ''");
        }
        if (oldVersion < 6) {
            // 旧版本把实习排班误当经验年限，且未展开完整 JD；释放这些误筛记录重新评估。
            db.execSQL("UPDATE jobs SET status='投递失败', "
                    + "reason='规则修复后待重新评估' WHERE status='已过滤' AND ("
                    + "reason LIKE '经验要求不符合：%天/周%' OR "
                    + "reason='实习但未说明转正/留用/校招')");
        }
        if (oldVersion < 7) {
            db.execSQL("UPDATE jobs SET status='投递失败', "
                    + "reason='上一轮未完成，待重新沟通' "
                    + "WHERE status='待处理' AND reason=''");
        }
        if (oldVersion < 8) {
            db.execSQL("UPDATE jobs SET status='投递失败', "
                    + "reason='届别规则修复后重新评估' "
                    + "WHERE status='已过滤' AND title LIKE '%届%' "
                    + "AND reason='实习但未说明转正/留用/校招'");
        }
        if (oldVersion < 9) {
            db.execSQL("UPDATE jobs SET status='投递失败', "
                    + "reason='回复活跃规则修复后重新评估' "
                    + "WHERE status='已过滤' AND reason='HR 活跃状态不符合：未知'");
        }
        if (oldVersion < 10) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN image_status TEXT NOT NULL DEFAULT ''");
        }
        if (oldVersion < 11) {
            // 已发起沟通但无法确认结果的任务不能按普通失败重试，否则可能重复打扰 HR。
            db.execSQL("UPDATE jobs SET status='结果未知' WHERE status='投递失败' AND ("
                    + "reason LIKE '%结果未知%' OR reason LIKE '%未确认聊天记录%' "
                    + "OR reason LIKE '%未确认招呼语%' OR reason LIKE '%25秒内未进入聊天页%')");
        }
        if (oldVersion < 12) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN ai_score INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE jobs ADD COLUMN ai_evidence TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE jobs ADD COLUMN ai_gaps TEXT NOT NULL DEFAULT ''");
        }
        if (oldVersion < 13) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN ai_greeting TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE jobs ADD COLUMN ai_greeting_source TEXT NOT NULL DEFAULT ''");
        }
        if (oldVersion < 14) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN ai_audit TEXT NOT NULL DEFAULT ''");
        }
        if (oldVersion < 15) {
            db.execSQL("ALTER TABLE jobs ADD COLUMN job_source TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE jobs ADD COLUMN search_keyword TEXT NOT NULL DEFAULT ''");
        }
    }

    private static void createEventTable(SQLiteDatabase db) {
        db.execSQL("""
                CREATE TABLE IF NOT EXISTS task_events (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  platform TEXT NOT NULL,
                  type TEXT NOT NULL,
                  message TEXT NOT NULL,
                  created_at INTEGER NOT NULL
                )
                """);
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_task_events_platform_time "
                + "ON task_events(platform, created_at)");
    }

    boolean isSeen(String identity) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT 1 FROM jobs WHERE identity=? "
                        + "AND status NOT IN ('投递失败','待处理') LIMIT 1",
                new String[]{identity})) {
            return cursor.moveToFirst();
        }
    }

    String findKnownIdentity(String platform, String accountLabel,
                             String title, String company) {
        if (JobRules.safe(title).isBlank() || JobRules.safe(company).isBlank()) return "";
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT identity FROM jobs WHERE platform=? AND account_label=? "
                        + "AND lower(title)=lower(?) AND lower(company)=lower(?) "
                        + "AND status NOT IN ('投递失败','待处理') "
                        + "ORDER BY updated_at DESC LIMIT 1",
                new String[]{JobRules.safe(platform), JobRules.safe(accountLabel),
                        JobRules.safe(title), JobRules.safe(company)})) {
            return cursor.moveToFirst() ? cursor.getString(0) : "";
        }
    }

    void saveJob(String identity, String title, String company, String salary,
                 String hrActive, String status, String reason) {
        saveJob(Platform.BOSS.name(), identity, title, company, salary,
                hrActive, status, reason);
    }

    void saveJob(String platform, String identity, String title, String company, String salary,
                 String hrActive, String status, String reason) {
        saveJob(platform, "", identity, title, company, salary,
                hrActive, status, reason);
    }

    void saveJob(String platform, String accountLabel, String identity, String title,
                 String company, String salary, String hrActive, String status, String reason) {
        saveJob(platform, accountLabel, identity, title, company, salary,
                "", "", hrActive, status, reason);
    }

    void saveJob(String platform, String accountLabel, String identity, String title,
                 String company, String salary, String experience, String degree,
                 String hrActive, String status, String reason) {
        saveJob(platform, accountLabel, identity, title, company, salary,
                experience, degree, hrActive, status, reason, "", "");
    }

    void saveJob(String platform, String accountLabel, String identity, String title,
                 String company, String salary, String experience, String degree,
                 String hrActive, String status, String reason,
                 String source, String searchKeyword) {
        long now = System.currentTimeMillis();
        ContentValues values = new ContentValues();
        values.put("platform", JobRules.safe(platform).isBlank()
                ? Platform.BOSS.name() : platform);
        values.put("account_label", JobRules.safe(accountLabel));
        values.put("job_source", JobRules.safe(source));
        values.put("search_keyword", JobRules.safe(searchKeyword));
        values.put("identity", identity);
        values.put("title", JobRules.safe(title));
        values.put("company", JobRules.safe(company));
        values.put("salary", JobRules.safe(salary));
        values.put("experience", JobRules.safe(experience));
        values.put("degree", JobRules.safe(degree));
        values.put("hr_active", JobRules.safe(hrActive));
        values.put("status", JobRules.safe(status));
        values.put("reason", JobRules.safe(reason));
        values.put("first_seen_at", now);
        values.put("updated_at", now);
        SQLiteDatabase db = getWritableDatabase();
        long inserted = db.insertWithOnConflict(
                "jobs", null, values, SQLiteDatabase.CONFLICT_IGNORE);
        if (inserted == -1) {
            // REPLACE 会删除旧行并重置 AI 分析字段，因此已见岗位只更新基础展示字段。
            values.remove("first_seen_at");
            values.remove("job_source");
            values.remove("search_keyword");
            db.update("jobs", values, "identity=?", new String[]{identity});
            db.execSQL("UPDATE jobs SET "
                            + "job_source=CASE WHEN job_source='' THEN ? ELSE job_source END, "
                            + "search_keyword=CASE WHEN job_source='' THEN ? ELSE search_keyword END "
                            + "WHERE identity=?",
                    new Object[]{JobRules.safe(source), JobRules.safe(searchKeyword), identity});
        }
    }

    void updateStatus(String identity, String status, String reason) {
        ContentValues values = new ContentValues();
        values.put("status", status);
        values.put("reason", JobRules.safe(reason));
        values.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("jobs", values, "identity=?",
                new String[]{identity});
    }

    void updateAiAnalysis(String identity, int score, String evidenceJson,
                          String gapsJson, String auditJson) {
        if (JobRules.safe(identity).isBlank()) return;
        ContentValues values = new ContentValues();
        values.put("ai_score", Math.max(0, Math.min(100, score)));
        values.put("ai_evidence", JobRules.safe(evidenceJson));
        values.put("ai_gaps", JobRules.safe(gapsJson));
        values.put("ai_audit", JobRules.safe(auditJson));
        values.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("jobs", values, "identity=?",
                new String[]{identity});
    }

    void updateGreeting(String identity, String greeting, String source) {
        if (JobRules.safe(identity).isBlank()) return;
        ContentValues values = new ContentValues();
        values.put("ai_greeting", JobRules.safe(greeting));
        values.put("ai_greeting_source", JobRules.safe(source));
        values.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("jobs", values, "identity=?",
                new String[]{identity});
    }

    int reopenFiltered(String platform, String accountLabel) {
        ContentValues values = new ContentValues();
        values.put("status", "待处理");
        values.put("reason", "规则更新，待重新评估");
        values.put("updated_at", System.currentTimeMillis());
        return getWritableDatabase().update("jobs", values,
                "platform=? AND account_label=? AND status='已过滤'",
                new String[]{JobRules.safe(platform), JobRules.safe(accountLabel)});
    }

    void updateImageStatus(String identity, String status, String reason) {
        if (JobRules.safe(identity).isBlank()) return;
        ContentValues values = new ContentValues();
        values.put("image_status", JobRules.safe(status));
        if (!JobRules.safe(reason).isBlank()) values.put("reason", JobRules.safe(reason));
        values.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("jobs", values, "identity=?",
                new String[]{identity});
    }

    int countDeliveredSince(long sinceMs) {
        return countDeliveredSince(Platform.BOSS.name(), "", sinceMs);
    }

    int countDeliveredSince(String platform, String accountLabel, long sinceMs) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM jobs WHERE status='已投递' AND platform=? "
                        + "AND account_label=? AND updated_at>=?",
                new String[]{platform, JobRules.safe(accountLabel),
                        String.valueOf(sinceMs)})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    int countDeliveredToday() {
        return countDeliveredToday(Platform.BOSS.name(), "");
    }

    int countDeliveredToday(String platform, String accountLabel) {
        java.util.Calendar start = java.util.Calendar.getInstance();
        start.set(java.util.Calendar.HOUR_OF_DAY, 0);
        start.set(java.util.Calendar.MINUTE, 0);
        start.set(java.util.Calendar.SECOND, 0);
        start.set(java.util.Calendar.MILLISECOND, 0);
        return countDeliveredSince(platform, accountLabel, start.getTimeInMillis());
    }

    int countDeliveredLastHour() {
        return countDeliveredLastHour(Platform.BOSS.name(), "");
    }

    int countDeliveredLastHour(String platform, String accountLabel) {
        return countDeliveredSince(platform, accountLabel,
                System.currentTimeMillis() - 60L * 60L * 1000L);
    }

    List<String> recentRows(int limit) {
        List<String> rows = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT status,title,company,salary,reason,job_source,search_keyword FROM jobs "
                        + "ORDER BY updated_at DESC LIMIT ?",
                new String[]{String.valueOf(Math.max(1, limit))})) {
            while (cursor.moveToNext()) {
                String status = cursor.getString(0);
                String title = cursor.getString(1);
                String company = cursor.getString(2);
                String salary = cursor.getString(3);
                String reason = cursor.getString(4);
                String source = cursor.getString(5);
                String keyword = cursor.getString(6);
                StringBuilder row = new StringBuilder();
                row.append("[").append(status).append("] ").append(title);
                if (!company.isBlank()) row.append(" · ").append(company);
                if (!salary.isBlank()) row.append(" · ").append(salary);
                if (!source.isBlank()) row.append(" · ").append(source);
                if (!keyword.isBlank()) row.append(" / ").append(keyword);
                if (!reason.isBlank()) row.append("\n").append(reason);
                rows.add(row.toString());
            }
        }
        return rows;
    }

    List<String> recentGreetings(String platform, String accountLabel, int limit) {
        List<String> greetings = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT ai_greeting FROM jobs WHERE platform=? AND account_label=? "
                        + "AND ai_greeting <> '' ORDER BY updated_at DESC LIMIT ?",
                new String[]{JobRules.safe(platform), JobRules.safe(accountLabel),
                        String.valueOf(Math.max(1, limit))})) {
            while (cursor.moveToNext()) {
                String greeting = JobRules.safe(cursor.getString(0)).trim();
                if (!greeting.isBlank()) greetings.add(greeting);
            }
        }
        return greetings;
    }

    List<JobRow> listAll() {
        return listFiltered("", "");
    }

    List<JobRow> listFiltered(String platform, String status) {
        return listFiltered(platform, status, "");
    }

    List<JobRow> listFiltered(String platform, String status, String query) {
        return listFiltered(platform, status, "", query);
    }

    List<JobRow> listFiltered(String platform, String status, String source, String query) {
        return listFilteredPage(platform, status, source, query, 0, 0);
    }

    List<JobRow> listFilteredPage(String platform, String status, String query, int limit) {
        return listFilteredPage(platform, status, "", query, limit, 0);
    }

    List<JobRow> listFilteredPage(String platform, String status, String query,
                                  int limit, int offset) {
        return listFilteredPage(platform, status, "", query, limit, offset);
    }

    List<JobRow> listFilteredPage(String platform, String status, String source,
                                  String query, int limit, int offset) {
        List<JobRow> rows = new ArrayList<>();
        FilterSpec filter = filterSpec(platform, status, source, query);
        String sql = "SELECT id,platform,account_label,job_source,search_keyword,"
                + "identity,title,company,salary,"
                + "experience,degree,hr_active,status,reason,image_status,updated_at,"
                + "ai_score,ai_evidence,ai_gaps,ai_greeting,ai_greeting_source,ai_audit "
                + "FROM jobs" + filter.where + " ORDER BY updated_at DESC";
        if (limit > 0) {
            sql += " LIMIT " + limit;
            if (offset > 0) sql += " OFFSET " + offset;
        }
        try (Cursor cursor = getReadableDatabase().rawQuery(
                sql, filter.args)) {
            while (cursor.moveToNext()) {
                JobRow row = new JobRow();
                row.id = cursor.getLong(0);
                row.platform = cursor.getString(1);
                row.accountLabel = cursor.getString(2);
                row.source = cursor.getString(3);
                row.searchKeyword = cursor.getString(4);
                row.identity = cursor.getString(5);
                row.title = cursor.getString(6);
                row.company = cursor.getString(7);
                row.salary = cursor.getString(8);
                row.experience = cursor.getString(9);
                row.degree = cursor.getString(10);
                row.hrActive = cursor.getString(11);
                row.status = cursor.getString(12);
                row.reason = cursor.getString(13);
                row.imageStatus = cursor.getString(14);
                row.updatedAt = cursor.getLong(15);
                row.aiScore = cursor.getInt(16);
                row.aiEvidence = cursor.getString(17);
                row.aiGaps = cursor.getString(18);
                row.aiGreeting = cursor.getString(19);
                row.aiGreetingSource = cursor.getString(20);
                row.aiAudit = cursor.getString(21);
                rows.add(row);
            }
        }
        return rows;
    }

    FilterStats filterStats(String platform, String status, String query) {
        return filterStats(platform, status, "", query);
    }

    FilterStats filterStats(String platform, String status, String source, String query) {
        FilterSpec filter = filterSpec(platform, status, source, query);
        String sql = "SELECT COUNT(*),"
                + "SUM(CASE WHEN status='已投递' THEN 1 ELSE 0 END),"
                + "SUM(CASE WHEN status='待处理' THEN 1 ELSE 0 END),"
                + "SUM(CASE WHEN status='已过滤' THEN 1 ELSE 0 END),"
                + "SUM(CASE WHEN status='结果未知' THEN 1 ELSE 0 END),"
                + "SUM(CASE WHEN status='投递失败' THEN 1 ELSE 0 END) FROM jobs"
                + filter.where;
        FilterStats stats = new FilterStats();
        try (Cursor cursor = getReadableDatabase().rawQuery(sql, filter.args)) {
            if (cursor.moveToFirst()) {
                stats.total = cursor.getInt(0);
                stats.delivered = cursor.getInt(1);
                stats.pending = cursor.getInt(2);
                stats.filtered = cursor.getInt(3);
                stats.unknown = cursor.getInt(4);
                stats.failed = cursor.getInt(5);
            }
        }
        return stats;
    }

    private static FilterSpec filterSpec(String platform, String status,
                                         String source, String query) {
        StringBuilder where = new StringBuilder();
        List<String> args = new ArrayList<>();
        if (platform != null && !platform.isBlank()) {
            where.append(" WHERE platform=?");
            args.add(platform);
        }
        if (status != null && !status.isBlank()) {
            where.append(where.length() == 0 ? " WHERE " : " AND ").append("status=?");
            args.add(status);
        }
        if (source != null && !source.isBlank()) {
            where.append(where.length() == 0 ? " WHERE " : " AND ");
            if ("__UNRECORDED__".equals(source)) {
                where.append("(job_source IS NULL OR job_source='')");
            } else {
                where.append("job_source=?");
                args.add(source);
            }
        }
        if (query != null && !query.isBlank()) {
            where.append(where.length() == 0 ? " WHERE " : " AND ")
                    .append("(title LIKE ? OR company LIKE ? OR job_source LIKE ? ")
                    .append("OR search_keyword LIKE ?)");
            String pattern = "%" + query.trim() + "%";
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
        }
        return new FilterSpec(where.toString(), args.toArray(new String[0]));
    }

    private static final class FilterSpec {
        final String where;
        final String[] args;

        FilterSpec(String where, String[] args) {
            this.where = where;
            this.args = args;
        }
    }

    int countByStatus(String status) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM jobs WHERE status=?",
                new String[]{JobRules.safe(status)})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    SessionStats sessionStats(String platform, String accountLabel, long sinceMs) {
        SessionStats stats = new SessionStats();
        if (sinceMs <= 0L) return stats;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*), "
                        + "SUM(CASE WHEN status='已投递' THEN 1 ELSE 0 END), "
                        + "SUM(CASE WHEN status='待处理' THEN 1 ELSE 0 END), "
                        + "SUM(CASE WHEN status='已过滤' THEN 1 ELSE 0 END), "
                        + "SUM(CASE WHEN status='投递失败' THEN 1 ELSE 0 END) "
                        + "FROM jobs WHERE platform=? AND account_label=? AND updated_at>=?",
                new String[]{JobRules.safe(platform), JobRules.safe(accountLabel),
                        String.valueOf(Math.max(0L, sinceMs))})) {
            if (cursor.moveToFirst()) {
                stats.total = cursor.getInt(0);
                stats.delivered = cursor.getInt(1);
                stats.pending = cursor.getInt(2);
                stats.filtered = cursor.getInt(3);
                stats.failed = cursor.getInt(4);
            }
        }
        return stats;
    }

    int countPlatformJobs(String platform, String accountLabel) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM jobs WHERE platform=? AND account_label=?",
                new String[]{JobRules.safe(platform), JobRules.safe(accountLabel)})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    List<ReasonCount> filterReasonsSince(String platform, String accountLabel,
                                         long sinceMs, int limit) {
        List<ReasonCount> reasons = new ArrayList<>();
        if (sinceMs <= 0L) return reasons;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT CASE WHEN instr(reason, '：')>0 "
                        + "THEN substr(reason, 1, instr(reason, '：')-1) ELSE reason END AS category, "
                        + "COUNT(*) FROM jobs WHERE platform=? AND account_label=? "
                        + "AND status='已过滤' AND updated_at>=? "
                        + "GROUP BY category ORDER BY COUNT(*) DESC LIMIT ?",
                new String[]{JobRules.safe(platform), JobRules.safe(accountLabel),
                        String.valueOf(Math.max(0L, sinceMs)),
                        String.valueOf(Math.max(1, limit))})) {
            while (cursor.moveToNext()) {
                ReasonCount item = new ReasonCount();
                item.reason = cursor.getString(0);
                item.count = cursor.getInt(1);
                reasons.add(item);
            }
        }
        return reasons;
    }

    void recordEvent(String platform, String type, String message) {
        ContentValues values = new ContentValues();
        values.put("platform", JobRules.safe(platform).isBlank()
                ? Platform.BOSS.name() : platform);
        values.put("type", JobRules.safe(type).isBlank() ? "info" : type);
        values.put("message", JobRules.safe(message));
        values.put("created_at", System.currentTimeMillis());
        getWritableDatabase().insert("task_events", null, values);
        getWritableDatabase().delete("task_events",
                "id NOT IN (SELECT id FROM task_events ORDER BY id DESC LIMIT 5000)", null);
    }

    List<TaskEvent> recentEvents(int limit) {
        return recentEvents("", limit);
    }

    List<TaskEvent> recentEvents(String platform, int limit) {
        List<TaskEvent> events = new ArrayList<>();
        String sql = "SELECT id,platform,type,message,created_at FROM task_events "
                + (platform == null || platform.isBlank() ? "" : "WHERE platform=? ")
                + "ORDER BY id DESC LIMIT ?";
        String[] args = platform == null || platform.isBlank()
                ? new String[]{String.valueOf(Math.max(1, limit))}
                : new String[]{platform, String.valueOf(Math.max(1, limit))};
        try (Cursor cursor = getReadableDatabase().rawQuery(
                sql, args)) {
            while (cursor.moveToNext()) {
                TaskEvent event = new TaskEvent();
                event.id = cursor.getLong(0);
                event.platform = cursor.getString(1);
                event.type = cursor.getString(2);
                event.message = cursor.getString(3);
                event.createdAt = cursor.getLong(4);
                events.add(event);
            }
        }
        return events;
    }

    List<TaskEvent> recentEventsSince(String platform, long sinceMs, int limit) {
        List<TaskEvent> events = new ArrayList<>();
        if (sinceMs <= 0L) return events;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT id,platform,type,message,created_at FROM task_events "
                        + "WHERE platform=? AND created_at>=? ORDER BY id DESC LIMIT ?",
                new String[]{JobRules.safe(platform), String.valueOf(Math.max(0L, sinceMs)),
                        String.valueOf(Math.max(1, limit))})) {
            while (cursor.moveToNext()) {
                TaskEvent event = new TaskEvent();
                event.id = cursor.getLong(0);
                event.platform = cursor.getString(1);
                event.type = cursor.getString(2);
                event.message = cursor.getString(3);
                event.createdAt = cursor.getLong(4);
                events.add(event);
            }
        }
        return events;
    }

    List<String> recentRowsSince(String platform, String accountLabel,
                                 long sinceMs, int limit) {
        List<String> rows = new ArrayList<>();
        if (sinceMs <= 0L) return rows;
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT status,title,company,reason FROM jobs "
                        + "WHERE platform=? AND account_label=? AND updated_at>=? "
                        + "ORDER BY updated_at DESC LIMIT ?",
                new String[]{JobRules.safe(platform), JobRules.safe(accountLabel),
                        String.valueOf(Math.max(0L, sinceMs)),
                        String.valueOf(Math.max(1, limit))})) {
            while (cursor.moveToNext()) {
                String status = cursor.getString(0);
                String title = cursor.getString(1);
                String company = cursor.getString(2);
                String reason = cursor.getString(3);
                StringBuilder row = new StringBuilder();
                row.append(status).append(" · ").append(title);
                if (!company.isBlank()) row.append(" · ").append(company);
                if (!reason.isBlank()) row.append("\n").append(reason);
                rows.add(row.toString());
            }
        }
        return rows;
    }
}

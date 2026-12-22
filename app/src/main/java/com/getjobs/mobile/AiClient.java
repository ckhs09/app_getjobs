package com.getjobs.mobile;

import org.json.JSONArray;
import org.json.JSONObject;

import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class AiClient {
    private static final String TAG = "JobAssistantAi";
    static final class Result {
        final boolean success;
        final String text;
        final String error;

        Result(boolean success, String text, String error) {
            this.success = success;
            this.text = text;
            this.error = error;
        }

        static Result ok(String text) {
            return new Result(true, text, "");
        }

        static Result error(String error) {
            return new Result(false, "", error);
        }
    }

    static final class Analysis {
        static final class Evidence {
            final String requirement;
            final String evidence;
            final String strength;

            Evidence(String requirement, String evidence, String strength) {
                this.requirement = JobRules.safe(requirement);
                this.evidence = JobRules.safe(evidence);
                this.strength = JobRules.safe(strength);
            }

            String displayText() {
                if (requirement.isBlank()) return evidence;
                if (evidence.isBlank()) return requirement;
                return requirement + " → " + evidence;
            }
        }

        final boolean success;
        final boolean matched;
        final int score;
        final String reason;
        final List<Evidence> matchedEvidence;
        final List<String> gaps;
        final String greeting;
        final String greetingSource;
        final String greetingIssue;
        final String aiAudit;
        final String error;

        Analysis(boolean success, boolean matched, int score, String reason,
                 List<Evidence> matchedEvidence, List<String> gaps,
                 String greeting, String greetingSource, String error) {
            this(success, matched, score, reason, matchedEvidence, gaps,
                    greeting, greetingSource, error, "", "");
        }

        private Analysis(boolean success, boolean matched, int score, String reason,
                         List<Evidence> matchedEvidence, List<String> gaps,
                         String greeting, String greetingSource, String error,
                         String greetingIssue, String aiAudit) {
            this.success = success;
            this.matched = matched;
            this.score = Math.max(0, Math.min(100, score));
            this.reason = reason;
            this.matchedEvidence = matchedEvidence == null
                    ? new ArrayList<>() : matchedEvidence;
            this.gaps = gaps == null ? new ArrayList<>() : gaps;
            this.greeting = greeting;
            this.greetingSource = greetingSource;
            this.greetingIssue = greetingIssue;
            this.aiAudit = aiAudit;
            this.error = error;
        }

        static Analysis ok(boolean matched, int score, String reason,
                           List<Evidence> matchedEvidence, List<String> gaps,
                           String greeting, String greetingSource) {
            return new Analysis(true, matched, score, reason,
                    matchedEvidence, gaps, greeting, greetingSource, "");
        }

        Analysis withGreeting(String value, String source) {
            return new Analysis(success, matched, score, reason,
                    matchedEvidence, gaps, value, source, error, "", aiAudit);
        }

        Analysis withGreetingIssue(String issue) {
            return new Analysis(success, matched, score, reason,
                    matchedEvidence, gaps, greeting, greetingSource, error,
                    JobRules.safe(issue), aiAudit);
        }

        Analysis withAiAudit(String audit) {
            return new Analysis(success, matched, score, reason,
                    matchedEvidence, gaps, greeting, greetingSource, error,
                    greetingIssue, JobRules.safe(audit));
        }

        static Analysis error(String error) {
            return new Analysis(false, false, 0, "", null, null, "", "", error);
        }
    }

    static final class GreetingValidation {
        final String greeting;
        final boolean accepted;
        final boolean lenient;
        final String reason;
        final int greetingLength;
        final boolean evidenceQuoteInSource;
        final boolean evidenceQuoteInGreeting;
        final boolean requirementQuoteInJd;
        final boolean requirementQuoteInGreeting;
        final boolean evidenceGrounded;
        final boolean requirementGrounded;

        GreetingValidation(String greeting, boolean accepted, boolean lenient,
                           String reason, int greetingLength,
                           boolean evidenceQuoteInSource,
                           boolean evidenceQuoteInGreeting,
                           boolean requirementQuoteInJd,
                           boolean requirementQuoteInGreeting,
                           boolean evidenceGrounded,
                           boolean requirementGrounded) {
            this.greeting = JobRules.safe(greeting);
            this.accepted = accepted;
            this.lenient = lenient;
            this.reason = JobRules.safe(reason);
            this.greetingLength = greetingLength;
            this.evidenceQuoteInSource = evidenceQuoteInSource;
            this.evidenceQuoteInGreeting = evidenceQuoteInGreeting;
            this.requirementQuoteInJd = requirementQuoteInJd;
            this.requirementQuoteInGreeting = requirementQuoteInGreeting;
            this.evidenceGrounded = evidenceGrounded;
            this.requirementGrounded = requirementGrounded;
        }

        static GreetingValidation rejected(String reason, int length, boolean lenient) {
            return new GreetingValidation("", false, lenient, reason, length,
                    false, false, false, false, false, false);
        }
    }

    static final class GreetingResult {
        final String greeting;
        final String issue;
        final boolean providerFailure;
        final String auditJson;

        GreetingResult(String greeting, String issue) {
            this(greeting, issue, false, "");
        }

        GreetingResult(String greeting, String issue, boolean providerFailure) {
            this(greeting, issue, providerFailure, "");
        }

        GreetingResult(String greeting, String issue, boolean providerFailure,
                       String auditJson) {
            this.greeting = JobRules.safe(greeting);
            this.issue = JobRules.safe(issue);
            this.providerFailure = providerFailure;
            this.auditJson = JobRules.safe(auditJson);
        }
    }

    private final AppSettings settings;
    private java.util.Map<String, String> previewValues;
    private AiWorkbenchClient previewTransport;
    AiClient(java.util.Map<String, String> values, AiWorkbenchClient transport) {
        this.settings = null;
        this.previewValues = new java.util.HashMap<>(values);
        this.previewTransport = transport;
    }
    private String previewValue(String key) { return previewValues.getOrDefault(key, ""); }
    private String currentResume() { return previewValues == null ? settings.resumeText() : previewValue("resume"); }
    private String currentPrompt() { return previewValues == null ? settings.aiPrompt() : previewValue("prompt"); }
    private String currentReference() { return previewValues == null ? settings.defaultGreeting() : previewValue("reference"); }
    private String currentKeywords() { return previewValues == null ? settings.searchKeywords() : previewValue("keyword"); }
    private String currentDirection() { return previewValues == null ? settings.targetDirection() : previewValue("direction"); }

    private final Deque<String> recentGreetingOpenings = new ArrayDeque<>();
    private final Deque<String> recentEvidenceKeys = new ArrayDeque<>();
    private int primaryFailStreak;
    private long primarySkipUntilMs;
    private static final int PRIMARY_FAIL_THRESHOLD = 2;
    private static final long PRIMARY_COOLDOWN_MS = 90_000L;
    private static final int PRIMARY_CONNECT_TIMEOUT_MS = 12_000;
    private static final int PRIMARY_READ_TIMEOUT_MS = 30_000;
    private static final int FALLBACK_CONNECT_TIMEOUT_MS = 20_000;
    private static final int FALLBACK_READ_TIMEOUT_MS = 150_000;
    private static final int MIN_GREETING_LENGTH = 30;
    private static final int MAX_GREETING_LENGTH = 160;
    private static final int PREFERRED_GREETING_MIN = 45;
    private static final int PREFERRED_GREETING_MAX = 70;
    private static final int COMPACT_GREETING_MAX = 140;
    private static final int MAX_RESPONSE_CHARS = 1_000_000;

    AiClient(AppSettings settings) {
        this.settings = settings;
    }

    Analysis analyze(String title, String company, String salary, String jd) {
        String resume = JobRules.safe(currentResume());
        String referenceGreeting = sanitizeGreeting(currentReference());
        String keyword = JobRules.safe(currentKeywords()).replace('\n', ' ');
        String defaultPrompt = "你在帮一名 2027 届秋招本科生筛选 BOSS 直聘岗位。\n"
                + "目标方向：" + currentDirection() + "。\n"
                + "不投产品经理、纯运营、策划、美术、训练师、数据标注、销售客服。\n"
                + "实习岗可以投；明确转正、留用、校招或应届机会的岗位优先。"
                + "未写转正但职责与目标方向高度相关的实习岗仍可匹配，并在 reason 中指出转正情况；"
                + "纯兼职、日结不投。\n"
                + "岗位：" + JobRules.safe(title) + "\n"
                + "搜索词：" + keyword + "\n"
                + "公司：" + JobRules.safe(company) + "\n"
                + "薪资：" + JobRules.safe(salary) + "\n"
                + "职位描述：" + truncate(JobRules.safe(jd), 6000) + "\n"
                + "简历摘要：" + truncate(resume, 4000) + "\n"
                + "语气参考（只能参考语气，绝对禁止原样复制）：" + referenceGreeting + "\n";
        String customPrompt = JobRules.safe(currentPrompt());
        String taskPrompt = customPrompt.isBlank() ? defaultPrompt
                : "用户自定义的筛选与招呼要求：\n"
                + fillPromptTemplate(customPrompt, resume, keyword, title,
                truncate(JobRules.safe(jd), 6000), referenceGreeting) + "\n";
        String prompt = taskPrompt
                + "响应格式必须遵守，只输出一个 JSON 对象，不要 Markdown，不要解释：\n"
                + "响应必须包含 match、score、reason、matched_evidence、gaps 五个字段。"
                + "match 必须是布尔值；reason 不超过20字；"
                + "score 必须是 0-100 的整数，表示简历与当前 JD 的语义匹配度。\n"
                + "matched_evidence 必须是最多5项的数组；每项包含 requirement、evidence、strength，"
                + "requirement 必须逐字摘自 JD 中的一个具体工作场景、交付任务或要解决的问题，"
                + "不要只写“熟悉某技术”“有某经验”这类能力标签；evidence 必须逐字摘自简历原文，"
                + "是连续出现的3-120字项目、技术或经历片段，不能概括、改写或拼接；"
                + "strength 只能是 high、medium、low。\n"
                + "gaps 是最多3项的字符串数组，只写当前简历证据不足且 JD 明确要求的能力；没有缺口时为空数组。\n"
                + "只能使用提供的岗位、公司、薪资、JD、简历和参考语。"
                + "evidence 必须能在简历原文中找到依据；不得补充未提供的地点、福利、团队、"
                + "到岗时间、技术或经历，不得编造。";
        if (previewTransport != null) {
            return completeWithGreeting(analyzeWithProvider(previewValue("baseUrl"), previewValue("apiKey"),
                    previewValue("model"), prompt, 5000, 20000), title, company, salary, jd);
        }
        String fallbackBase = settings.fallbackApiBase();
        String fallbackKey = settings.fallbackApiKey();
        String fallbackModel = settings.fallbackApiModel();
        boolean hasFallback = !fallbackBase.isBlank()
                && !fallbackKey.isBlank() && !fallbackModel.isBlank();
        Analysis primary = null;
        if (!hasFallback || System.currentTimeMillis() >= primarySkipUntilMs) {
            primary = analyzeWithProvider(
                    settings.apiBase(), settings.apiKey(), settings.apiModel(), prompt,
                    PRIMARY_CONNECT_TIMEOUT_MS, PRIMARY_READ_TIMEOUT_MS);
            if (primary.success) {
                primary = validateAnalysisGrounding(primary, resume, jd);
                if (primary.success) {
                    primaryFailStreak = 0;
                    return completeWithGreeting(primary, title, company, salary, jd);
                }
            }
            primaryFailStreak++;
            if (primaryFailStreak >= PRIMARY_FAIL_THRESHOLD) {
                primarySkipUntilMs = System.currentTimeMillis() + PRIMARY_COOLDOWN_MS;
            }
        }
        if (!hasFallback) {
            return primary == null ? Analysis.error("AI 主通道暂不可用") : primary;
        }
        Analysis fallback = analyzeWithProvider(
                fallbackBase, fallbackKey, fallbackModel, prompt,
                FALLBACK_CONNECT_TIMEOUT_MS, FALLBACK_READ_TIMEOUT_MS);
        if (fallback.success) {
            fallback = validateAnalysisGrounding(fallback, resume, jd);
            if (fallback.success) {
                return completeWithGreeting(fallback, title, company, salary, jd);
            }
        }
        String primaryError = primary == null ? "主通道暂时跳过" : primary.error;
        return Analysis.error("主通道：" + primaryError
                + "；备用通道：" + fallback.error);
    }

    static String fillPromptTemplate(String template, String... values) {
        String result = JobRules.safe(template);
        for (String value : values) {
            int marker = result.indexOf("%s");
            if (marker < 0) break;
            result = result.substring(0, marker) + JobRules.safe(value)
                    + result.substring(marker + 2);
        }
        return result;
    }

    private Analysis completeWithGreeting(Analysis analysis, String title,
                                          String company, String salary, String jd) {
        if (!analysis.success || !analysis.matched) {
            return analysis.withGreeting("", "");
        }
        GreetingResult generated = generateGreeting(title, company, salary, jd, analysis);
        if (!generated.greeting.isBlank()
                && isGreetingQualityAcceptable(generated.greeting)) {
            return analysis.withGreeting(generated.greeting, "ai")
                    .withAiAudit(generated.auditJson);
        }
        // AI 开启时不再使用默认模板或机械截断证据兜底。由上层把岗位记为待处理，
        // 下一轮重试，避免把未结合 JD 的残句发给招聘方。
        return analysis.withGreeting("", "").withGreetingIssue(
                generated.issue.isBlank() ? "AI未生成通过证据校验的招呼语"
                        : generated.issue).withAiAudit(generated.auditJson);
    }

    private GreetingResult generateGreeting(String title, String company, String salary,
                                            String jd, Analysis analysis) {
        List<Analysis.Evidence> selected = selectGreetingEvidence(analysis.matchedEvidence);
        if (selected.isEmpty()) {
            return new GreetingResult("", "AI未提取到可核验的简历证据", false,
                    greetingAudit("", "缺少可核验简历证据", false, null, null));
        }
        String prompt = buildGreetingPrompt(title, company, salary, jd, selected,
                recentGreetingOpenings, sanitizeGreeting(currentReference()));
        if (previewTransport != null) {
            return generateGreetingWithProvider(previewValue("baseUrl"), previewValue("apiKey"),
                    previewValue("model"), prompt, selected, 5000, 20000);
        }
        String fallbackBase = settings.fallbackApiBase();
        String fallbackKey = settings.fallbackApiKey();
        String fallbackModel = settings.fallbackApiModel();
        boolean hasFallback = !fallbackBase.isBlank()
                && !fallbackKey.isBlank() && !fallbackModel.isBlank();
        GreetingResult primaryResult = null;
        if (!hasFallback || System.currentTimeMillis() >= primarySkipUntilMs) {
            primaryResult = generateGreetingWithProvider(settings.apiBase(),
                    settings.apiKey(), settings.apiModel(), prompt, selected,
                    PRIMARY_CONNECT_TIMEOUT_MS, PRIMARY_READ_TIMEOUT_MS);
            if (!primaryResult.greeting.isBlank()) {
                primaryFailStreak = 0;
                recordGreetingUsage(primaryResult.greeting, selected);
                return primaryResult;
            }
            if (primaryResult.providerFailure) {
                primaryFailStreak++;
                if (primaryFailStreak >= PRIMARY_FAIL_THRESHOLD) {
                    primarySkipUntilMs = System.currentTimeMillis() + PRIMARY_COOLDOWN_MS;
                }
            } else {
                // 模型已正常响应，只是内容未过校验，不应把它当成接口故障。
                primaryFailStreak = 0;
            }
            if (!hasFallback) return primaryResult;
        }
        GreetingResult fallback = generateGreetingWithProvider(
                fallbackBase, fallbackKey, fallbackModel, prompt, selected,
                FALLBACK_CONNECT_TIMEOUT_MS, FALLBACK_READ_TIMEOUT_MS);
        if (!fallback.greeting.isBlank()) {
            recordGreetingUsage(fallback.greeting, selected);
            return fallback;
        }
        if (primaryResult == null) return fallback;
        String combinedIssue = "主通道=" + primaryResult.issue
                + "；备用通道=" + fallback.issue;
        return new GreetingResult("", combinedIssue,
                primaryResult.providerFailure && fallback.providerFailure,
                combineAudit(primaryResult.auditJson, fallback.auditJson));
    }

    static String buildGreetingPrompt(String title, String company, String salary, String jd,
                                      List<Analysis.Evidence> evidence,
                                      Iterable<String> recentOpenings,
                                      String referenceGreeting) {
        StringBuilder points = new StringBuilder();
        int index = 1;
        for (Analysis.Evidence item : evidence) {
            points.append(index++).append(". 岗位要求：")
                    .append(item.requirement).append("\n   简历证据：")
                    .append(item.evidence).append("\n");
        }
        StringBuilder recent = new StringBuilder();
        for (String opening : recentOpenings) {
            if (opening == null || opening.isBlank()) continue;
            if (recent.length() > 0) recent.append("；");
            recent.append(opening);
        }
        Analysis.Evidence primary = evidence.get(0);
        return "你在替一名正在找工作的 AI 应用工程求职者写 BOSS 直聘的第一条消息。"
                + "用求职者本人的口吻，不要扮演招聘顾问，也不要用面试官的语气考对方。\n"
                + "先看明白岗位每天要做什么，再从下面已核验的“岗位要求→简历证据”中"
                + "选择 2-3 组最能证明胜任力的内容，自然合成一条消息。\n\n"
                + "公司：" + JobRules.safe(company) + "\n"
                + "岗位：" + JobRules.safe(title) + "\n"
                + "薪资：" + JobRules.safe(salary) + "\n"
                + "岗位描述：" + truncate(JobRules.safe(jd), 2800) + "\n"
                + "已核验的岗位要求与简历证据：\n" + points + "\n"
                + "最近使用过的招呼语开头，禁止照搬："
                + (recent.length() == 0 ? "无" : recent) + "\n\n"
                + "写法：\n"
                + "- 有至少 2 组可用内容时，必须覆盖 2-3 组不同的要求与证据；有数字、准确率、耗时、成本或交付结果时优先写结果。\n"
                + "- 先用“我”讲真实做过的事，再连接岗位需要解决的具体任务。\n"
                + "- 像真做过事的人聊天，不列技术栈，不写成简历摘要，不使用固定模板。\n"
                + "- " + PREFERRED_GREETING_MIN + "-" + PREFERRED_GREETING_MAX
                + "字最合适、更接近真人打招呼；硬性范围30-160字，超过90字一律视为偏长。\n"
                + "- 优先只保留最相关的 1-2 组证据，把最关键的一件事说清楚；不要为了覆盖两组内容而写长。\n"
                + "- 只能使用岗位描述和简历里真实出现过的动作/结果；不得添加“按状态”“自动”“动态”“优先”等简历与JD都没有的操作性推断。\n"
                + "- 不要重复岗位标题，不要编造经历或结果。\n\n"
                + "- 如果最近开头键中已经出现“我做过”“我用过”“我参与过”“我负责过”，"
                + "禁止再次用这些结构开场，改为从具体项目场景或结果起句。\n\n"
                + "内部输出格式：只返回 JSON，字段为 greeting、used_matches。\n"
                + "used_matches 是包含 2-3 项的数组；每项有 evidence_quote 和 requirement_quote，"
                + "必须分别逐字复制上面不同组中的简历证据和岗位要求，单条引用通常不超过40字，"
                + "不能改写、拼接或跨组组合。\n"
                + "greeting 必须让每一组所选证据和岗位要求在语义上都能对应上，而不是只写其中一组。"
                + "不能写空话，不能满足时返回空 greeting。\n"
                + "语气只可参考，不得照抄：" + JobRules.safe(referenceGreeting);
    }

    private List<Analysis.Evidence> selectGreetingEvidence(
            List<Analysis.Evidence> evidence) {
        List<Analysis.Evidence> ranked = new ArrayList<>(evidence);
        ranked.sort((left, right) -> Integer.compare(
                evidenceScore(right), evidenceScore(left)));
        List<Analysis.Evidence> selected = new ArrayList<>();
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (Analysis.Evidence item : ranked) {
            String key = evidenceKey(item.evidence);
            if (!keys.add(key)) continue;
            selected.add(item);
            if (selected.size() >= 3) break;
        }
        return selected;
    }

    private int evidenceScore(Analysis.Evidence evidence) {
        int score = "high".equalsIgnoreCase(evidence.strength) ? 3
                : "medium".equalsIgnoreCase(evidence.strength) ? 2 : 1;
        if (evidence.evidence.matches(".*\\d+(?:\\.\\d+)?\\s*(?:%|条|类|个|节点|次|K|元).*")) {
            score += 2;
        }
        if (!recentEvidenceKeys.contains(evidenceKey(evidence.evidence))) score += 2;
        return score;
    }

    private void recordGreetingUsage(String greeting, List<Analysis.Evidence> evidence) {
        String opening = greetingOpeningKey(greeting);
        if (!opening.isBlank()) {
            recentGreetingOpenings.remove(opening);
            recentGreetingOpenings.addLast(opening);
            while (recentGreetingOpenings.size() > 20) recentGreetingOpenings.removeFirst();
        }
        for (Analysis.Evidence item : evidence) {
            String key = evidenceKey(item.evidence);
            recentEvidenceKeys.remove(key);
            recentEvidenceKeys.addLast(key);
            while (recentEvidenceKeys.size() > 30) recentEvidenceKeys.removeFirst();
        }
    }

    void seedRecentGreetings(Iterable<String> greetings) {
        if (greetings == null) return;
        for (String greeting : greetings) {
            String opening = greetingOpeningKey(greeting);
            if (opening.isBlank()) continue;
            recentGreetingOpenings.remove(opening);
            recentGreetingOpenings.addLast(opening);
        }
        while (recentGreetingOpenings.size() > 20) {
            recentGreetingOpenings.removeFirst();
        }
    }

    private static String evidenceKey(String evidence) {
        String normalized = normalizeForGrounding(evidence);
        return normalized.length() <= 24 ? normalized : normalized.substring(0, 24);
    }

    private static String greetingOpeningKey(String greeting) {
        String normalized = normalizeForGrounding(greeting);
        String withoutSalutation = normalized.replaceFirst("^(您好|你好|嗨|哈喽)", "");
        String[] commonOpeners = {"我做过", "我用过", "我参与过", "我负责过",
                "我参与", "我负责", "我基于", "我在"};
        for (String opener : commonOpeners) {
            if (withoutSalutation.startsWith(opener)) return opener;
        }
        return normalized.length() <= 18 ? normalized : normalized.substring(0, 18);
    }

    private boolean isRecentOpeningRepeated(String greeting) {
        String opening = greetingOpeningKey(greeting);
        return !opening.isBlank() && recentGreetingOpenings.contains(opening);
    }

    private GreetingResult generateGreetingWithProvider(String baseUrl, String apiKey,
                                                        String model, String prompt,
                                                        List<Analysis.Evidence> selected,
                                                        int connectTimeoutMs,
                                                        int readTimeoutMs) {
        Result result = chatWithProvider(baseUrl, apiKey, model, prompt, 900, true,
                connectTimeoutMs, readTimeoutMs);
        if (!result.success) {
            return new GreetingResult("",
                    "AI招呼语请求失败：" + (result.error.isBlank()
                            ? "未返回具体错误" : result.error), true,
                    greetingAudit("", result.error, true, null, null));
        }
        boolean repeatOnly = false;
        GreetingValidation strict = validateGroundedGreeting(result.text, selected, false);
        String audit = greetingAudit(result.text, "", false, strict, null);
        if (strict.accepted) {
            if (!isRecentOpeningRepeated(strict.greeting)) {
                return new GreetingResult(strict.greeting, "", false, audit);
            }
            repeatOnly = true;
        }
        GreetingValidation lenient = validateGroundedGreeting(result.text, selected, true);
        audit = greetingAudit(result.text, "", false, strict, lenient);
        if (previewTransport == null) Log.w(TAG, "greeting rejected strictReason=" + strict.reason
                + " lenientReason=" + lenient.reason
                + " length=" + lenient.greetingLength
                + " evidenceSource=" + lenient.evidenceQuoteInSource
                + " evidenceGreeting=" + lenient.evidenceQuoteInGreeting
                + " requirementJd=" + lenient.requirementQuoteInJd
                + " requirementGreeting=" + lenient.requirementQuoteInGreeting
                + " evidenceGrounded=" + lenient.evidenceGrounded
                + " requirementGrounded=" + lenient.requirementGrounded
                + " acceptedByLenient=" + lenient.accepted);
        if (lenient.accepted) {
            if (!isRecentOpeningRepeated(lenient.greeting)) {
                return new GreetingResult(lenient.greeting, "", false, audit);
            }
            repeatOnly = true;
        }
        // 老项目思路：已返回的模型内容先做一次“宽松+本地压缩”兜底，而不是立刻把全文塞回模型模仿。
        if (!repeatOnly && !lenient.accepted
                && lenient.greetingLength > COMPACT_GREETING_MAX) {
            GreetingValidation compacted =
                    validateCompactedGreeting(result.text, selected, true);
            if (compacted != null && compacted.accepted
                    && !isRecentOpeningRepeated(compacted.greeting)) {
                if (previewTransport == null) Log.w(TAG, "greeting compact fallback adopted len="
                        + compacted.greetingLength + " reason="
                        + compacted.reason);
                String compactAudit = greetingAudit(
                        result.text, "", false, strict, compacted);
                return new GreetingResult(compacted.greeting, "", false,
                        compactAudit);
            }
        }
        String recentOpenings = recentGreetingOpenings.isEmpty()
                ? "无" : String.join("、", recentGreetingOpenings);
        String retryPrompt = prompt + "\n重要：必须重写。"
                + (repeatOnly
                ? "你刚才的 greeting 开头与近期使用过的开头重复。近期已用开头："
                + recentOpenings
                + "。禁止使用它们以及“我做过/我用过/我参与过/我负责过/之前/你好”等常见开头，"
                + "直接从具体项目、技术场景或量化成果开始。"
                : "你刚才的 greeting 为 " + lenient.greetingLength
                + " 字，超过硬上限 " + MAX_GREETING_LENGTH
                + " 字，且未通过校验：严格=" + strict.reason
                + "；宽松=" + lenient.reason
                + "。不要再回看或模仿上一版内容，不要照抄上一版长句。")
                + "\n重新根据原始素材写一条新的 greeting，控制在 "
                + PREFERRED_GREETING_MIN + "-" + PREFERRED_GREETING_MAX
                + " 字，最多不超过 90 字；"
                + "逐字包含第 1 或第 2 组 evidence_quote 与 requirement_quote；"
                + "如果上一版引用太长，就换用更短的两组原文；"
                + "只输出 JSON，不要解释。";
        Result retry = chatWithProvider(baseUrl, apiKey, model,
                retryPrompt, 900, true, connectTimeoutMs, readTimeoutMs);
        if (retry.success) {
            GreetingValidation retryStrict =
                    validateGroundedGreeting(retry.text, selected, false);
            String retryAudit = greetingAudit(
                    retry.text, "", false, retryStrict, null);
            if (retryStrict.accepted) {
                if (isRecentOpeningRepeated(retryStrict.greeting)) {
                    return new GreetingResult("", "AI招呼语开头近期重复",
                            false, retryAudit);
                }
                return new GreetingResult(retryStrict.greeting, "",
                        false, retryAudit);
            }
            GreetingValidation retryLenient =
                    validateGroundedGreeting(retry.text, selected, true);
            retryAudit = greetingAudit(retry.text, "", false,
                    retryStrict, retryLenient);
            if (previewTransport == null) Log.w(TAG, "greeting retry rejected strictReason="
                    + retryStrict.reason + " lenientReason="
                    + retryLenient.reason
                    + " length=" + retryLenient.greetingLength);
            if (retryLenient.accepted) {
                if (isRecentOpeningRepeated(retryLenient.greeting)) {
                    return new GreetingResult("", "AI招呼语开头近期重复",
                            false, retryAudit);
                }
                return new GreetingResult(retryLenient.greeting, "",
                        false, retryAudit);
            }
            return new GreetingResult("", "AI招呼语未通过证据校验：严格="
                            + retryStrict.reason + "；宽松="
                            + retryLenient.reason,
                    false, retryAudit);
        }
        return new GreetingResult("", repeatOnly
                        ? "AI招呼语开头近期重复"
                        : "AI招呼语未通过证据校验："
                        + "严格=" + strict.reason + "；宽松=" + lenient.reason,
                false, audit);
    }

    private static String greetingAudit(String raw, String error, boolean providerFailure,
                                        GreetingValidation strict,
                                        GreetingValidation lenient) {
        try {
            JSONObject audit = new JSONObject()
                    .put("providerFailure", providerFailure)
                    .put("error", truncate(JobRules.safe(error), 300))
                    .put("raw", truncate(JobRules.safe(raw), 1500));
            if (strict != null) audit.put("strict", validationJson(strict));
            if (lenient != null) audit.put("lenient", validationJson(lenient));
            return audit.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static JSONObject validationJson(GreetingValidation validation)
            throws Exception {
        return new JSONObject()
                .put("accepted", validation.accepted)
                .put("lenient", validation.lenient)
                .put("reason", validation.reason)
                .put("length", validation.greetingLength)
                .put("evidenceQuoteInSource", validation.evidenceQuoteInSource)
                .put("evidenceQuoteInGreeting", validation.evidenceQuoteInGreeting)
                .put("requirementQuoteInJd", validation.requirementQuoteInJd)
                .put("requirementQuoteInGreeting", validation.requirementQuoteInGreeting)
                .put("evidenceGrounded", validation.evidenceGrounded)
                .put("requirementGrounded", validation.requirementGrounded);
    }

    private static String combineAudit(String primary, String fallback) {
        try {
            return new JSONObject()
                    .put("primary", new JSONObject(JobRules.safe(primary).isBlank()
                            ? "{}" : primary))
                    .put("fallback", new JSONObject(JobRules.safe(fallback).isBlank()
                            ? "{}" : fallback))
                    .toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    static Analysis validateAnalysisGrounding(Analysis analysis, String resume, String jd) {
        if (analysis == null || !analysis.success || !analysis.matched) return analysis;
        List<Analysis.Evidence> verified = new ArrayList<>();
        for (Analysis.Evidence item : analysis.matchedEvidence) {
            if (isVerbatimFragment(resume, item.evidence, 3)
                    && isVerbatimFragment(jd, item.requirement, 2)) {
                verified.add(item);
            }
        }
        if (verified.isEmpty()) {
            return Analysis.error("AI提取的要求或简历证据无法在原文中定位");
        }
        return new Analysis(true, true, analysis.score, analysis.reason,
                verified, analysis.gaps, "", "", "");
    }

    static boolean isVerbatimFragment(String source, String fragment, int minLength) {
        String normalizedSource = normalizeForGrounding(source);
        String normalizedFragment = normalizeForGrounding(fragment);
        return normalizedFragment.length() >= minLength
                && normalizedSource.contains(normalizedFragment);
    }

    static String parseGroundedGreeting(String raw, Analysis.Evidence best) {
        GreetingValidation result = validateGroundedGreeting(raw, best, false);
        return result.accepted ? result.greeting : "";
    }

    static GreetingValidation validateGroundedGreeting(String raw, Analysis.Evidence best,
                                                        boolean lenient) {
        return validateGroundedGreeting(raw, best == null
                ? Collections.emptyList() : Collections.singletonList(best), lenient);
    }

    static GreetingValidation validateGroundedGreeting(String raw,
                                                        List<Analysis.Evidence> evidence,
                                                        boolean lenient) {
        if (evidence == null || evidence.isEmpty() || raw == null || raw.isBlank()) {
            return GreetingValidation.rejected("模型输出为空或缺少简历证据",
                    0, lenient);
        }
        try {
            JSONObject object = new JSONObject(extractJson(raw));
            String greeting = sanitizeGreeting(object.optString("greeting", ""));
            if (greeting.isBlank()) {
                return GreetingValidation.rejected("greeting 字段为空",
                        0, lenient);
            }
            List<GreetingMatch> matches = parseGreetingMatches(object);
            int minimumMatches = evidence.size() >= 2 ? 2 : 1;
            if (matches.size() < minimumMatches) {
                return GreetingValidation.rejected("只覆盖 " + matches.size()
                        + " 组要求与证据；至少需要 " + minimumMatches + " 组",
                        greeting.length(), lenient);
            }
            String greetingText = normalizeForGrounding(greeting);
            List<String> reasons = new ArrayList<>();
            String qualityReason = greetingQualityReason(greeting);
            if (!qualityReason.isBlank()) reasons.add(qualityReason);
            Set<String> distinctEvidence = new HashSet<>();
            Set<String> distinctRequirements = new HashSet<>();
            boolean firstEvidenceSource = false;
            boolean firstEvidenceInGreeting = false;
            boolean firstRequirementInJd = false;
            boolean firstRequirementInGreeting = false;
            boolean firstEvidenceGrounded = false;
            boolean firstRequirementGrounded = false;
            int checkedMatches = 0;
            for (GreetingMatch match : matches) {
                checkedMatches++;
                String evidenceQuoteText = normalizeForGrounding(match.evidenceQuote);
                String requirementQuoteText = normalizeForGrounding(match.requirementQuote);
                Analysis.Evidence source = findGreetingEvidence(evidence,
                        evidenceQuoteText, requirementQuoteText, lenient);
                if (source == null) {
                    reasons.add("第 " + checkedMatches + " 组引用不是同一组原文");
                    continue;
                }
                String evidenceText = normalizeForGrounding(source.evidence);
                String requirementText = normalizeForGrounding(source.requirement);
                boolean evidenceSource = evidenceQuoteText.length() >= 3
                        && evidenceText.contains(evidenceQuoteText);
                boolean evidenceInGreeting = evidenceQuoteText.length() >= 3
                        && greetingText.contains(evidenceQuoteText);
                boolean requirementInJd = requirementQuoteText.length() >= 2
                        && requirementText.contains(requirementQuoteText);
                boolean requirementInGreeting = requirementQuoteText.length() >= 2
                        && greetingText.contains(requirementQuoteText);
                boolean evidenceGrounded = isEvidenceGrounded(lenient, greetingText,
                        evidenceText, evidenceQuoteText, evidenceSource,
                        evidenceInGreeting);
                boolean requirementGrounded = isRequirementGrounded(lenient,
                        greetingText, requirementText, requirementQuoteText,
                        requirementInJd, requirementInGreeting);
                if (checkedMatches == 1) {
                    firstEvidenceSource = evidenceSource;
                    firstEvidenceInGreeting = evidenceInGreeting;
                    firstRequirementInJd = requirementInJd;
                    firstRequirementInGreeting = requirementInGreeting;
                    firstEvidenceGrounded = evidenceGrounded;
                    firstRequirementGrounded = requirementGrounded;
                }
                if (!evidenceGrounded) {
                    reasons.add("第 " + checkedMatches + " 组简历证据"
                            + (lenient ? "未被招呼语有效支持"
                            : "未在招呼语中准确体现"));
                }
                if (!requirementGrounded) {
                    reasons.add("第 " + checkedMatches + " 组岗位要求"
                            + (lenient ? "未在招呼语中有效体现"
                            : "未在招呼语中准确体现"));
                }
                distinctEvidence.add(evidenceQuoteText);
                distinctRequirements.add(requirementQuoteText);
            }
            if (distinctEvidence.size() < minimumMatches
                    || distinctRequirements.size() < minimumMatches) {
                reasons.add("所选内容不是 " + minimumMatches + " 组不同的岗位要求与简历证据");
            }
            if (!reasons.isEmpty()) {
                return new GreetingValidation("", false, lenient,
                        String.join("；", reasons), greeting.length(),
                        firstEvidenceSource, firstEvidenceInGreeting,
                        firstRequirementInJd, firstRequirementInGreeting,
                        firstEvidenceGrounded, firstRequirementGrounded);
            }
            return new GreetingValidation(greeting, true, lenient,
                    (lenient ? "宽松校验通过" : "严格校验通过")
                            + "，覆盖 " + distinctEvidence.size() + " 组",
                    greeting.length(), firstEvidenceSource, firstEvidenceInGreeting,
                    firstRequirementInJd, firstRequirementInGreeting,
                    firstEvidenceGrounded, firstRequirementGrounded);
        } catch (Exception error) {
            return GreetingValidation.rejected("JSON 解析失败：" + error.getMessage(),
                    0, lenient);
        }
    }

    private static List<GreetingMatch> parseGreetingMatches(JSONObject object) {
        List<GreetingMatch> matches = new ArrayList<>();
        JSONArray usedMatches = object.optJSONArray("used_matches");
        if (usedMatches != null) {
            for (int i = 0; i < usedMatches.length() && matches.size() < 3; i++) {
                JSONObject item = usedMatches.optJSONObject(i);
                if (item == null) continue;
                String evidenceQuote = item.optString("evidence_quote", "").trim();
                String requirementQuote = item.optString("requirement_quote", "").trim();
                if (!evidenceQuote.isBlank() && !requirementQuote.isBlank()) {
                    matches.add(new GreetingMatch(evidenceQuote, requirementQuote));
                }
            }
        }
        if (matches.isEmpty()) {
            String evidenceQuote = object.optString("used_evidence_quote", "").trim();
            String requirementQuote = object.optString("used_requirement_quote", "").trim();
            if (!evidenceQuote.isBlank() && !requirementQuote.isBlank()) {
                matches.add(new GreetingMatch(evidenceQuote, requirementQuote));
            }
        }
        return matches;
    }

    private static Analysis.Evidence findGreetingEvidence(List<Analysis.Evidence> evidence,
                                                          String evidenceQuote,
                                                          String requirementQuote,
                                                          boolean lenient) {
        Analysis.Evidence requirementFallback = null;
        Analysis.Evidence evidenceFallback = null;
        for (Analysis.Evidence item : evidence) {
            String sourceEvidence = normalizeForGrounding(item.evidence);
            String sourceRequirement = normalizeForGrounding(item.requirement);
            if (evidenceQuote.length() >= 3 && requirementQuote.length() >= 2
                    && sourceEvidence.contains(evidenceQuote)
                    && sourceRequirement.contains(requirementQuote)) {
                return item;
            }
            if (lenient && requirementFallback == null && requirementQuote.length() >= 2
                    && sourceRequirement.contains(requirementQuote)) {
                requirementFallback = item;
            }
            if (lenient && evidenceFallback == null && evidenceQuote.length() >= 3
                    && sourceEvidence.contains(evidenceQuote)) {
                evidenceFallback = item;
            }
        }
        return requirementFallback != null ? requirementFallback : evidenceFallback;
    }

    private static final class GreetingMatch {
        final String evidenceQuote;
        final String requirementQuote;

        GreetingMatch(String evidenceQuote, String requirementQuote) {
            this.evidenceQuote = evidenceQuote;
            this.requirementQuote = requirementQuote;
        }
    }

    static boolean isGreetingGrounded(String greeting, String evidence, String evidenceQuote,
                                      String requirement, String requirementQuote) {
        return isGreetingGrounded(greeting, evidence, evidenceQuote,
                requirement, requirementQuote, false);
    }

    static boolean isGreetingGrounded(String greeting, String evidence, String evidenceQuote,
                                      String requirement, String requirementQuote,
                                      boolean lenient) {
        String evidenceText = normalizeForGrounding(evidence);
        String quoteText = normalizeForGrounding(evidenceQuote);
        String requirementText = normalizeForGrounding(requirement);
        String requirementQuoted = normalizeForGrounding(requirementQuote);
        String greetingText = normalizeForGrounding(greeting);
        boolean quoteInSource = quoteText.length() >= 3 && evidenceText.contains(quoteText);
        boolean quoteInGreeting = quoteText.length() >= 3 && greetingText.contains(quoteText);
        boolean requirementInJd = requirementQuoted.length() >= 2
                && requirementText.contains(requirementQuoted);
        boolean requirementInGreeting = requirementQuoted.length() >= 2
                && greetingText.contains(requirementQuoted);
        return isEvidenceGrounded(lenient, greetingText, evidenceText, quoteText,
                quoteInSource, quoteInGreeting)
                && isRequirementGrounded(lenient, greetingText, requirementText,
                requirementQuoted, requirementInJd, requirementInGreeting);
    }

    private static boolean isEvidenceGrounded(boolean lenient, String greeting,
                                              String evidence, String quote,
                                              boolean quoteInSource,
                                              boolean quoteInGreeting) {
        if (lenient) {
            if (quoteInSource && quoteInGreeting && isStrongEvidenceQuote(quote)) {
                return true;
            }
            return hasMeaningfulEvidenceOverlap(greeting, evidence);
        }
        return quoteInSource && quoteInGreeting && !isGenericGroundingPhrase(quote);
    }

    private static boolean isStrongEvidenceQuote(String quote) {
        if (quote.length() >= 4 && quote.matches(".*[\\p{IsHan}].*")
                && !isGenericGroundingPhrase(quote)) {
            return true;
        }
        int anchorCount = 0;
        for (String term : quote.split("[^a-z0-9+#]+")) {
            if (term.length() >= 3) anchorCount++;
        }
        return anchorCount >= 2;
    }

    private static boolean isRequirementGrounded(boolean lenient, String greeting,
                                                  String requirement, String quote,
                                                  boolean quoteInJd,
                                                  boolean quoteInGreeting) {
        if (lenient) {
            if (quoteInJd && !isGenericGroundingPhrase(quote)
                    && (quoteInGreeting || sharesRequirementKeyword(greeting, quote))) {
                return true;
            }
            return hasMeaningfulRequirementOverlap(greeting, requirement);
        }
        return quoteInJd && !isGenericGroundingPhrase(quote)
                && (quoteInGreeting || sharesRequirementKeyword(greeting, quote));
    }

    private static String evidenceGroundingFailure(String quote, boolean inSource,
                                                    boolean inGreeting) {
        if (quote.length() < 3) return "证据引用长度不足";
        if (!inSource) return "证据引用不是简历原文";
        if (!inGreeting) return "证据引用未出现在招呼语中";
        return "证据引用过于泛化";
    }

    private static String requirementGroundingFailure(String quote, boolean inJd,
                                                       boolean inGreeting) {
        if (quote.length() < 2) return "岗位要求引用长度不足";
        if (!inJd) return "岗位要求引用不是 JD 原文";
        if (!inGreeting) return "岗位要求未在招呼语中体现";
        return "岗位要求引用过于泛化";
    }

    private static boolean hasMeaningfulEvidenceOverlap(String greeting, String evidence) {
        String common = longestCommonHanSubstring(greeting, evidence);
        if (common.length() >= 4 && !isGenericGroundingPhrase(common)) {
            return true;
        }
        // 单个技术词不足以证明招呼语用了这段经历，至少要有两个独立技术/结果锚点。
        return sharedAnchorCount(greeting, evidence) >= 2;
    }

    private static boolean hasMeaningfulRequirementOverlap(String greeting,
                                                            String requirement) {
        String common = longestCommonHanSubstring(greeting, requirement);
        if (common.length() >= 4 && !isGenericGroundingPhrase(common)) {
            return true;
        }
        return sharedAnchorCount(greeting, requirement) >= 2;
    }

    private static String longestCommonHanSubstring(String left, String right) {
        int best = 0;
        int bestStart = 0;
        int[] previous = new int[right.length() + 1];
        for (int i = 1; i <= left.length(); i++) {
            int[] current = new int[right.length() + 1];
            for (int j = 1; j <= right.length(); j++) {
                if (left.charAt(i - 1) != right.charAt(j - 1)) continue;
                if (Character.UnicodeScript.of(left.charAt(i - 1))
                        == Character.UnicodeScript.HAN) {
                    current[j] = previous[j - 1] + 1;
                    if (current[j] > best) {
                        best = current[j];
                        bestStart = i - best;
                    }
                }
            }
            previous = current;
        }
        return best == 0 ? "" : left.substring(bestStart, bestStart + best);
    }

    private static int sharedAnchorCount(String greeting, String source) {
        int count = 0;
        for (String term : source.split("[^a-z0-9+#]+")) {
            if (term.length() >= 3 && greeting.contains(term)) count++;
        }
        String[] outcomes = {"提升", "降低", "减少", "跑通", "上线", "交付", "落地",
                "稳定", "效果", "命中率", "耗时", "成本", "准确率", "召回率", "完成"};
        for (String term : outcomes) {
            if (source.contains(term) && greeting.contains(term)) count++;
        }
        return count;
    }

    private static boolean sharesRequirementKeyword(String greeting, String requirement) {
        String[] ascii = requirement.split("[^a-z0-9+#]+");
        for (String term : ascii) {
            if (term.length() >= 2 && greeting.contains(term)) return true;
        }
        List<String> stopWords = Arrays.asList("负责", "熟悉", "具备", "要求", "优先", "相关",
                "工作", "岗位", "能力", "经验", "以及", "能够", "参与", "使用", "开发");
        for (int i = 0; i < requirement.length() - 1; i++) {
            String pair = requirement.substring(i, i + 2);
            if (greeting.contains(pair) && !stopWords.contains(pair)) return true;
        }
        return false;
    }

    private static boolean isGenericGroundingPhrase(String value) {
        return value.equals("项目") || value.equals("经验") || value.equals("相关项目")
                || value.equals("相关经验") || value.equals("开发经验") || value.equals("岗位要求")
                || value.equals("工作内容") || value.equals("相关技术")
                || value.equals("工作经验") || value.equals("项目开发");
    }

    private static String normalizeForGrounding(String value) {
        return JobRules.safe(value).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{IsHan}a-z0-9+#]", "");
    }

    private static Analysis.Evidence bestEvidence(List<Analysis.Evidence> evidence) {
        if (evidence == null || evidence.isEmpty()) return null;
        for (Analysis.Evidence item : evidence) {
            if ("high".equalsIgnoreCase(item.strength)) return item;
        }
        return evidence.get(0);
    }

    static boolean isGreetingQualityAcceptable(String raw) {
        return greetingQualityReason(raw).isBlank();
    }

    static String greetingQualityReason(String raw) {
        String text = sanitizeGreeting(raw);
        if (text.length() < MIN_GREETING_LENGTH || text.length() > MAX_GREETING_LENGTH) {
            return "招呼语长度异常：" + text.length() + " 字";
        }
        String lower = text.toLowerCase(Locale.ROOT)
                .replace(" ", "").replace(',', '，');
        if (lower.startsWith("您好，看到岗位") || lower.startsWith("您好，看到这个岗位")
                || lower.startsWith("您好，我对这个")
                || lower.startsWith("您好，我关注到")) {
            return "使用了模板化开场";
        }
        if (text.contains("希望进一步沟通") || text.contains("期待进一步沟通")
                || text.contains("期待沟通") || text.contains("非常希望加入团队")
                || text.contains("进一步了解这个岗位") || text.contains("发展空间")) {
            return "包含空泛沟通套话";
        }
        if (text.contains("相关项目") || text.contains("相关经验")
                || text.contains("相关技术") || text.contains("项目经验")) {
            return "包含泛化经历表述";
        }
        if (isTechStackDump(lower)) return "只有技术栈堆砌，没有具体结果";
        return "";
    }

    private static boolean isTechStackDump(String text) {
        String[] terms = {"langchain", "langgraph", "rag", "fastapi", "agent",
                "python", "react", "vue", "docker", "kubernetes", "mcp"};
        int count = 0;
        for (String term : terms) {
            if (text.contains(term)) count++;
        }
        if (count < 4) return false;
        String[] outcomeTerms = {"提升", "降低", "减少", "跑通", "上线", "交付", "落地",
                "稳定", "效果", "结果", "命中率", "耗时", "成本", "准确率", "召回率", "完成"};
        for (String term : outcomeTerms) {
            if (text.contains(term)) return false;
        }
        return true;
    }

    private Analysis analyzeWithProvider(String baseUrl, String apiKey,
                                         String model, String prompt,
                                         int connectTimeoutMs, int readTimeoutMs) {
        Result result = chatWithProvider(baseUrl, apiKey, model,
                prompt, 1400, true, connectTimeoutMs, readTimeoutMs);
        if (!result.success) return Analysis.error(result.error);
        return parseAnalysis(result.text, currentReference());
    }

    static Analysis parseAnalysis(String raw, String defaultGreeting) {
        try {
            String json = extractJson(raw);
            JSONObject object = new JSONObject(json);
            Object matchValue = object.opt("match");
            boolean matched;
            if (matchValue instanceof Boolean) {
                matched = (Boolean) matchValue;
            } else {
                String value = JobRules.safe(String.valueOf(matchValue)).toLowerCase();
                if ("true".equals(value)) matched = true;
                else if ("false".equals(value)) matched = false;
                else return Analysis.error("AI 响应缺少有效 match 字段");
            }
            int score = Math.max(0, Math.min(100, object.optInt("score", 0)));
            String reason = cleanLine(object.optString("reason", ""), 80);
            List<Analysis.Evidence> evidence = parseEvidence(
                    object.optJSONArray("matched_evidence"));
            if (evidence.isEmpty()) {
                evidence = parseEvidence(object.optJSONArray("matchedEvidence"));
            }
            List<String> gaps = parseGaps(object.optJSONArray("gaps"));
            String greeting = "";
            String greetingSource = "";
            if (matched) {
                String candidate = sanitizeGreeting(object.optString("greeting", ""));
                if (!candidate.isBlank()
                        && !candidate.equals(sanitizeGreeting(defaultGreeting))
                        && isGreetingQualityAcceptable(candidate)) {
                    greeting = candidate;
                    greetingSource = "legacy";
                }
            }
            return Analysis.ok(matched, score, reason, evidence, gaps,
                    greeting, greetingSource);
        } catch (Exception error) {
            return Analysis.error("AI 返回无法解析：" + error.getMessage());
        }
    }

    private static List<Analysis.Evidence> parseEvidence(JSONArray array) {
        List<Analysis.Evidence> evidence = new ArrayList<>();
        if (array == null) return evidence;
        for (int i = 0; i < array.length() && evidence.size() < 5; i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String requirement = cleanLine(item.optString("requirement", ""), 100);
            String detail = cleanLine(item.optString("evidence", ""), 180);
            String strength = cleanLine(item.optString("strength", "medium"), 12);
            if (!"high".equalsIgnoreCase(strength)
                    && !"medium".equalsIgnoreCase(strength)
                    && !"low".equalsIgnoreCase(strength)) {
                strength = "medium";
            }
            if (detail.isBlank() && requirement.isBlank()) continue;
            evidence.add(new Analysis.Evidence(requirement, detail, strength.toLowerCase()));
        }
        return evidence;
    }

    private static List<String> parseGaps(JSONArray array) {
        List<String> gaps = new ArrayList<>();
        if (array == null) return gaps;
        for (int i = 0; i < array.length() && gaps.size() < 3; i++) {
            String gap = cleanLine(array.optString(i, ""), 100);
            if (!gap.isBlank()) gaps.add(gap);
        }
        return gaps;
    }

    static String compactGreeting(String raw) {
        String text = sanitizeGreeting(raw);
        if (text.isBlank()) return "";
        if (text.length() <= MAX_GREETING_LENGTH) {
            return text.length() < MIN_GREETING_LENGTH ? "" : text;
        }
        String prefix = text.substring(0, MAX_GREETING_LENGTH);
        int sentenceEnd = lastBoundary(prefix, "。！？!?；;", MIN_GREETING_LENGTH,
                MAX_GREETING_LENGTH);
        if (sentenceEnd >= MIN_GREETING_LENGTH) {
            return prefix.substring(0, sentenceEnd + 1).trim();
        }
        int comma = lastBoundary(prefix, "，,；;", MIN_GREETING_LENGTH,
                MAX_GREETING_LENGTH);
        if (comma >= MIN_GREETING_LENGTH) {
            return prefix.substring(0, comma).trim() + "。";
        }
        return text.substring(0, MAX_GREETING_LENGTH - 1).trim() + "。";
    }

    static String compactGreetingTo(String raw, int maxLength) {
        String text = sanitizeGreeting(raw);
        if (text.isBlank()) return "";
        if (text.length() <= maxLength) return text;
        String prefix = text.substring(0, maxLength);
        int sentenceEnd = lastBoundary(prefix, "。！？!?；;",
                MIN_GREETING_LENGTH, maxLength);
        if (sentenceEnd >= MIN_GREETING_LENGTH) {
            return prefix.substring(0, sentenceEnd + 1).trim();
        }
        int comma = lastBoundary(prefix, "，,；;", MIN_GREETING_LENGTH,
                maxLength);
        if (comma >= MIN_GREETING_LENGTH) {
            return prefix.substring(0, comma).trim() + "。";
        }
        return text.substring(0, maxLength - 1).trim() + "。";
    }

    private static GreetingValidation validateCompactedGreeting(
            String raw, List<Analysis.Evidence> evidence, boolean lenient) {
        if (raw == null || raw.isBlank() || evidence == null || evidence.isEmpty()) {
            return null;
        }
        try {
            JSONObject object = new JSONObject(extractJson(raw));
            String greeting = sanitizeGreeting(object.optString("greeting", ""));
            if (greeting.isBlank() || greeting.length() <= COMPACT_GREETING_MAX) {
                return null;
            }
            object.put("greeting",
                    compactGreetingTo(greeting, COMPACT_GREETING_MAX));
            return validateGroundedGreeting(object.toString(), evidence, lenient);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int lastBoundary(String text, String boundaries, int minimumIndex) {
        return lastBoundary(text, boundaries, minimumIndex, MAX_GREETING_LENGTH);
    }

    private static int lastBoundary(String text, String boundaries,
                                    int minimumIndex, int maxLength) {
        for (int i = Math.min(text.length() - 1, maxLength - 1);
             i >= Math.max(0, minimumIndex - 1); i--) {
            if (boundaries.indexOf(text.charAt(i)) >= 0) return i;
        }
        return -1;
    }

    static String evidenceJson(List<Analysis.Evidence> evidence) {
        JSONArray array = new JSONArray();
        try {
            if (evidence != null) {
                for (Analysis.Evidence item : evidence) {
                    if (item == null
                            || (item.requirement.isBlank() && item.evidence.isBlank())) {
                        continue;
                    }
                    JSONObject value = new JSONObject();
                    value.put("requirement", item.requirement);
                    value.put("evidence", item.evidence);
                    value.put("strength", item.strength);
                    array.put(value);
                }
            }
        } catch (Exception ignored) {
            return "[]";
        }
        return array.toString();
    }

    static String gapsJson(List<String> gaps) {
        JSONArray array = new JSONArray();
        try {
            if (gaps != null) {
                for (String gap : gaps) {
                    if (!JobRules.safe(gap).isBlank()) array.put(JobRules.safe(gap));
                }
            }
        } catch (Exception ignored) {
            return "[]";
        }
        return array.toString();
    }

    static List<String> evidenceLines(String json) {
        List<String> lines = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(JobRules.safe(json));
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                String requirement = cleanLine(item.optString("requirement", ""), 100);
                String evidence = cleanLine(item.optString("evidence", ""), 180);
                if (requirement.isBlank() && evidence.isBlank()) continue;
                lines.add(requirement.isBlank() ? evidence
                        : evidence.isBlank() ? requirement : requirement + " → " + evidence);
            }
        } catch (Exception ignored) {
            // 旧记录或损坏数据不影响记录页展示。
        }
        return lines;
    }

    static List<String> gapLines(String json) {
        List<String> lines = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(JobRules.safe(json));
            for (int i = 0; i < array.length(); i++) {
                String gap = cleanLine(array.optString(i, ""), 100);
                if (!gap.isBlank()) lines.add(gap);
            }
        } catch (Exception ignored) {
            // 旧记录不含结构化缺口。
        }
        return lines;
    }

    Result testConnection() {
        Analysis analysis = analyze(
                "AI应用开发实习生",
                "测试公司",
                "300-500元/天",
                "要求熟悉 Python 和 RAG，2027届可转正");
        return connectionTestResult(analysis);
    }

    static Result connectionTestResult(Analysis analysis) {
        if (!analysis.success) return Result.error(analysis.error);
        if (analysis.matched) {
            if (analysis.score <= 0 || analysis.matchedEvidence.isEmpty()) {
                return Result.error("AI 已响应，但匹配结果缺少评分或简历证据");
            }
            if (!analysis.greetingIssue.isBlank()) {
                return Result.error("AI 已响应，但招呼语未通过校验：" + analysis.greetingIssue);
            }
            String qualityReason = greetingQualityReason(analysis.greeting);
            if (!qualityReason.isBlank()) {
                return Result.error("AI 已响应，但招呼语未通过校验：" + qualityReason);
            }
        }
        String evidence = analysis.matchedEvidence.isEmpty()
                ? "" : "，命中：" + analysis.matchedEvidence.get(0).displayText();
        return Result.ok("结构化响应有效，match=" + analysis.matched
                + "，score=" + analysis.score + evidence
                + "，招呼语=" + analysis.greeting);
    }

    private Result chatWithProvider(String baseUrl, String apiKey, String model,
                                    String prompt, int maxTokens, boolean allowText,
                                    int connectTimeoutMs, int readTimeoutMs) {
        if (previewTransport != null) {
            try { return Result.ok(previewTransport.complete(baseUrl, apiKey, model, prompt, maxTokens)); }
            catch (AiWorkbenchClient.Failure failure) { return Result.error(failure.category + ": " + failure.getMessage()); }
        }
        if (apiKey.isBlank() || model.isBlank()) {
            return Result.error("AI API Key 或模型未配置");
        }
        HttpURLConnection connection = null;
        try {
            String endpoint = endpoint(baseUrl);
            URL url = new URL(endpoint);
            if (!isAllowedAiEndpoint(endpoint, settings.allowInsecureAi())) {
                return Result.error("AI 接口必须使用 HTTPS，已拒绝明文传输简历和密钥");
            }
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(connectTimeoutMs);
            connection.setReadTimeout(readTimeoutMs);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);

            JSONArray messages = new JSONArray();
            messages.put(new JSONObject()
                    .put("role", "user")
                    .put("content", prompt));
            JSONObject body = new JSONObject()
                    .put("model", model)
                    .put("messages", messages)
                    .put("temperature", allowText ? 0.4 : 0.0)
                    .put("max_tokens", maxTokens);
            if (requiresDisabledThinking(model)) {
                body.put("thinking", new JSONObject().put("type", "disabled"));
            }

            try (OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String response = readAll(stream);
            if (status < 200 || status >= 300) {
                return Result.error("AI HTTP " + status + ": " + truncate(response, 300));
            }
            JSONObject root = new JSONObject(response);
            JSONArray choices = root.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                return Result.error("AI 响应缺少 choices");
            }
            JSONObject message = choices.optJSONObject(0).optJSONObject("message");
            String content = extractMessageContent(message);
            if (content.isEmpty()) {
                String finish = choices.optJSONObject(0).optString("finish_reason", "");
                return Result.error("AI 返回为空"
                        + (finish.isBlank() ? "" : "，finish_reason=" + finish));
            }
            return Result.ok(content);
        } catch (Exception error) {
            return Result.error(error.getClass().getSimpleName() + ": " + error.getMessage());
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static boolean isAllowedAiEndpoint(String endpoint, boolean allowInsecureHttp) {
        try {
            String protocol = new URL(JobRules.safe(endpoint)).getProtocol();
            return "https".equalsIgnoreCase(protocol)
                    || (allowInsecureHttp && "http".equalsIgnoreCase(protocol));
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String extractMessageContent(JSONObject message) {
        if (message == null) return "";
        Object content = message.opt("content");
        if (content instanceof String) {
            return JobRules.safe((String) content).trim();
        }
        if (!(content instanceof JSONArray)) return "";
        StringBuilder result = new StringBuilder();
        JSONArray parts = (JSONArray) content;
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            String text = part == null ? "" : part.optString("text", "");
            if (text.isBlank()) continue;
            if (result.length() > 0) result.append('\n');
            result.append(text);
        }
        return result.toString().trim();
    }

    private static String endpoint(String base) {
        String value = JobRules.safe(base);
        if (value.endsWith("/chat/completions")) return value;
        if (value.endsWith("/v1")) return value + "/chat/completions";
        return value + "/v1/chat/completions";
    }

    private static String readAll(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (builder.length() + line.length() > MAX_RESPONSE_CHARS) {
                    throw new IllegalArgumentException("AI 响应体超过安全上限");
                }
                builder.append(line);
            }
        }
        return builder.toString();
    }

    static String sanitizeGreeting(String raw) {
        String text = JobRules.safe(raw).trim();
        if (text.startsWith("```")) {
            int firstLine = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstLine > 0 && lastFence > firstLine) {
                text = text.substring(firstLine + 1, lastFence).trim();
            }
        }
        String quote = String.valueOf((char) 34);
        if (text.length() >= 2 && text.startsWith(quote) && text.endsWith(quote)) {
            text = text.substring(1, text.length() - 1).trim();
        }
        text = text.replace('\n', ' ').replace('\r', ' ').trim();
        if (text.contains("\"choices\"") || text.contains("prompt_tokens")) return "";
        return text.trim();
    }

    private static String cleanLine(String raw, int max) {
        String text = JobRules.safe(raw).replace('\n', ' ').replace('\r', ' ').trim();
        return text.length() <= max ? text : text.substring(0, max);
    }

    static String extractJson(String raw) {
        String text = JobRules.safe(raw);
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0) return text;
        String candidate = end > start ? text.substring(start, end + 1)
                : text.substring(start);
        return repairTruncatedJson(candidate);
    }

    private static String repairTruncatedJson(String json) {
        boolean inString = false;
        boolean escaped = false;
        int objectDepth = 0;
        int arrayDepth = 0;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                objectDepth++;
            } else if (c == '}') {
                objectDepth = Math.max(0, objectDepth - 1);
            } else if (c == '[') {
                arrayDepth++;
            } else if (c == ']') {
                arrayDepth = Math.max(0, arrayDepth - 1);
            }
        }
        StringBuilder closers = new StringBuilder();
        while (arrayDepth-- > 0) closers.append(']');
        while (objectDepth-- > 0) closers.append('}');
        return closers.length() == 0 ? json : json + closers;
    }

    static boolean requiresDisabledThinking(String model) {
        String value = JobRules.safe(model).toLowerCase();
        return value.contains("deepseek-v4") || value.startsWith("glm-");
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}

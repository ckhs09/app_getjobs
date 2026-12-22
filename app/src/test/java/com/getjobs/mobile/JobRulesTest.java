package com.getjobs.mobile;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;

public class JobRulesTest {
    @Test
    public void extractsYesterdayActivePhrase() {
        assertTrue("昨日活跃".equals(
                JobRules.extractActiveStatus("张女士 昨日活跃 100%回复")));
    }

    @Test
    public void parsesMonthlyKRange() {
        assertArrayEquals(new double[]{8.0, 15.0},
                JobRules.parseSalaryToMonthlyK("8-15K"), 0.001);
        assertArrayEquals(new double[]{10.0, 10.0},
                JobRules.parseSalaryToMonthlyK("10K"), 0.001);
    }

    @Test
    public void parsesWanAndYuanRanges() {
        assertArrayEquals(new double[]{15.0, 20.0},
                JobRules.parseSalaryToMonthlyK("1.5-2万"), 0.001);
        double[] yuan = JobRules.parseSalaryToMonthlyK("8000-12000");
        assertArrayEquals(new double[]{8.0, 12.0}, yuan, 0.001);
    }

    @Test
    public void onlyPrefiltersClearlyOutOfRangeMonthlySalary() {
        assertTrue(JobRules.isSalaryClearlyOutside("25-35K", 8, 20));
        assertTrue(JobRules.isSalaryClearlyOutside("3-5K", 8, 20));
        assertTrue(JobRules.isSalaryClearlyOutside("4-8K", 8, 20));
        assertFalse(JobRules.isSalaryClearlyOutside("10-15K", 8, 20));
        assertFalse(JobRules.isSalaryClearlyOutside("300-500元/天", 8, 20));
        assertFalse(JobRules.isSalaryClearlyOutside("面议", 8, 20));
    }

    @Test
    public void rejectsClearlyWrongDirections() {
        assertTrue(JobRules.isObviouslyMismatchedTitle("AI产品经理"));
        assertTrue(JobRules.isObviouslyMismatchedTitle("销售代表"));
        assertTrue(JobRules.isObviouslyMismatchedTitle("大模型数据标注"));
        assertFalse(JobRules.isObviouslyMismatchedTitle("AI应用工程师"));
        assertFalse(JobRules.isObviouslyMismatchedTitle("RAG应用开发"));
    }

    @Test
    public void internshipNeedsConversionSignal() {
        assertTrue(JobRules.hasConversionHint("实习期满可转正"));
        assertTrue(JobRules.hasConversionHint("2027届秋招应届生"));
        assertTrue(JobRules.hasConversionHint("淘天27届实习生-AI应用研发工程师"));
        assertTrue(JobRules.hasConversionHint("2028届实习生-AI 全栈工程师"));
        assertFalse(JobRules.hasConversionHint("纯日常实习生，无转正机会"));
    }

    @Test
    public void activeStatusMustMatchWhitelist() {
        assertTrue(JobRules.isHrActiveAllowed("今日活跃",
                Arrays.asList("今日活跃", "3日内活跃")));
        assertTrue(JobRules.isHrActiveAllowed("昨日活跃",
                Arrays.asList("3日内活跃", "本周活跃")));
        assertFalse(JobRules.isHrActiveAllowed("昨日活跃",
                Collections.singletonList("今日活跃")));
        assertFalse(JobRules.isHrActiveAllowed("本周活跃",
                Collections.singletonList("3日内活跃")));
        assertFalse(JobRules.isHrActiveAllowed("半年前活跃",
                Arrays.asList("今日活跃", "3日内活跃")));
        assertTrue(JobRules.isHrActiveAllowed("半年前活跃", Collections.emptyList()));
        assertFalse(JobRules.isHrActiveAllowed("", Arrays.asList("今日活跃")));
    }

    @Test
    public void extractsKnownActivePhrase() {
        assertTrue("3日内活跃".equals(
                JobRules.extractActiveStatus("招聘者 3日内活跃 回复率80%")));
        assertTrue("刚刚活跃".equals(
                JobRules.extractActiveStatus("刚刚活跃")));
        assertTrue("刚刚活跃".equals(
                JobRules.extractActiveStatus("刚刚回复")));
        assertTrue("刚刚活跃".equals(
                JobRules.extractActiveStatus("15分钟前回复")));
        assertTrue("今日活跃".equals(
                JobRules.extractActiveStatus("15分钟前回复 | 今日回复10+次")));
        assertTrue("3日内活跃".equals(
                JobRules.extractActiveStatus("3日内回复")));
    }

    @Test
    public void experienceFilterMatchesFreshGraduateRules() {
        assertTrue(JobRules.isExperienceAllowed("1年以内", "应届生"));
        assertTrue(JobRules.isExperienceAllowed("4天/周 3个月", "在校生"));
        assertTrue(JobRules.isExperienceAllowed("5天／周 6个月", "在校生"));
        assertTrue(JobRules.isExperienceAllowed("经验不限", "1-3年"));
        assertFalse(JobRules.isExperienceAllowed("3-5年", "在校生"));
        assertFalse(JobRules.isExperienceAllowed("3-5年", "应届生"));
        assertFalse(JobRules.isExperienceAllowed("", "1年以内"));
        assertTrue(JobRules.isExperienceAllowed("", "不限"));
    }

    @Test
    public void degreeFilterRejectsHigherRequirement() {
        assertTrue(JobRules.isDegreeAllowed("本科", "本科"));
        assertTrue(JobRules.isDegreeAllowed("学历不限", "本科"));
        assertFalse(JobRules.isDegreeAllowed("硕士", "本科"));
        assertFalse(JobRules.isDegreeAllowed("", "本科"));
    }

    @Test
    public void jobSourceDefaultsToRecommendationThenSearch() {
        assertEquals(JobSource.RECOMMEND_AND_SEARCH,
                JobSource.fromName(null));
        assertEquals(JobSource.HOME_RECOMMEND,
                JobSource.fromName("HOME_RECOMMEND"));
        assertEquals(JobSource.SEARCH,
                JobSource.fromName("SEARCH"));
    }

    @Test
    public void validatesScheduleIntervalAndTime() {
        assertTrue(ScheduleManager.isValidInterval("10"));
        assertTrue(ScheduleManager.isValidInterval("1440"));
        assertFalse(ScheduleManager.isValidInterval("9"));
        assertFalse(ScheduleManager.isValidInterval("1441"));
        assertTrue(ScheduleManager.isValid("08:30"));
        assertFalse(ScheduleManager.isValid("24:00"));
        assertTrue(ScheduleManager.isDue(1000L, 1000L));
        assertFalse(ScheduleManager.isDue(1001L, 1000L));
        assertFalse(ScheduleManager.isDue(0L, 1000L));
    }

    @Test
    public void scheduleWindowSupportsDayAndOvernightRanges() {
        assertTrue(ScheduleManager.insideWindow(at(10, 0),
                new int[]{8, 0}, new int[]{23, 0}));
        assertFalse(ScheduleManager.insideWindow(at(23, 0),
                new int[]{8, 0}, new int[]{23, 0}));
        assertTrue(ScheduleManager.insideWindow(at(23, 30),
                new int[]{23, 0}, new int[]{8, 0}));
        assertFalse(ScheduleManager.insideWindow(at(12, 0),
                new int[]{23, 0}, new int[]{8, 0}));
        long next = ScheduleManager.nextWindowStart(at(23, 30), new int[]{8, 0});
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(next);
        assertEquals(8, calendar.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, calendar.get(Calendar.MINUTE));
    }

    @Test
    public void deliveryRequiresMatchingSentGreeting() {
        String greeting = "您好，我对这个 AI 应用岗位很感兴趣，希望进一步沟通。";
        assertTrue(BossAccessibilityService.matchesSentGreeting(greeting, greeting));
        assertTrue(BossAccessibilityService.matchesSentGreeting(
                "您好，我对这个 AI 应用岗位很感兴趣，希望进一步沟通。\n已读", greeting));
        assertFalse(BossAccessibilityService.matchesSentGreeting(
                "您好，方便发一份您的简历过来吗？", greeting));
        assertFalse(BossAccessibilityService.matchesSentGreeting("回复消息", greeting));
        assertFalse(BossAccessibilityService.matchesSentGreeting("", greeting));
    }

    @Test
    public void confirmationPollingAdaptsToWaitTime() {
        assertEquals(500L, BossAccessibilityService.confirmationPollDelay(0));
        assertEquals(500L, BossAccessibilityService.confirmationPollDelay(2999));
        assertEquals(1500L, BossAccessibilityService.confirmationPollDelay(3000));
        assertEquals(1500L, BossAccessibilityService.confirmationPollDelay(9999));
        assertEquals(3000L, BossAccessibilityService.confirmationPollDelay(10000));
    }

    @Test
    public void recognizesLoginAndExceptionTiers() {
        assertTrue(BossAccessibilityService.isLoginPage(
                "微信登录 一键登录 其他方式登录"));
        assertTrue(BossAccessibilityService.isHardStopPage("请完成安全验证"));
        assertTrue(BossAccessibilityService.isHardStopPage("账号异常，今日沟通人数已达上限"));
        assertTrue(BossAccessibilityService.isHardStopPage("账号异常，请前往安全中心申诉解除限制"));
        assertFalse(BossAccessibilityService.isHardStopPage(
                "职位要求：负责账号安全验证、风控测试和安全校验"));
        assertFalse(BossAccessibilityService.isHardStopPage(
                "岗位职责：验证码服务开发与安全测试"));
        assertTrue(BossAccessibilityService.isTransientRateLimitPage("操作频繁，请稍后再试"));
        assertFalse(BossAccessibilityService.isTransientRateLimitPage("岗位详情"));
    }

    @Test
    public void securityResponsibilitiesDoNotTriggerAnAccountStop() {
        String description = "秋招安全测试工程师—广州\n职位描述\n"
                + "负责安全验证、账号异常监控及验证码服务测试。\n"
                + "实现登录后查看完整信息和请先登录提示的交互。\n"
                + "设计今日沟通人数已达上限的测试用例。\n立即沟通";
        assertEquals("", BossAccessibilityService.hardStopEvidence(description));
        assertFalse(BossAccessibilityService.isHardStopPage(null));
        assertFalse(BossAccessibilityService.isHardStopPage("请完成安全验证功能的开发"));
        assertFalse(BossAccessibilityService.isHardStopPage("账号异常监控与处理"));
        assertFalse(BossAccessibilityService.isHardStopPage("输入验证码组件开发"));
        assertFalse(BossAccessibilityService.isHardStopPage("验证身份认证系统的稳定性"));
    }

    @Test
    public void actualVerificationAndRestrictionPromptsStillStop() {
        for (String prompt : Arrays.asList("安全验证", "请完成安全验证", "请先完成安全校验",
                "请完成安全验证后继续使用", "请拖动滑块完成拼图", "滑动完成验证",
                "请输入短信验证码", "账号异常", "您的账号受限，请前往安全中心申诉",
                "今日沟通人数已达上限，请明天再试", "请先登录", "登录后查看职位详情")) {
            assertTrue(prompt, BossAccessibilityService.isHardStopPage(prompt));
        }
    }

    @Test
    public void reportsActualPromptAndDoesNotIgnoreDialogsOverJobDetails() {
        String prompt = "请完成安全验证";
        String page = "职位描述\n负责 AI 应用开发\n立即沟通\n" + prompt;
        assertEquals(prompt, BossAccessibilityService.hardStopEvidence(page));
        assertEquals("您的账号受限，请前往安全中心申诉",
                BossAccessibilityService.hardStopEvidence(
                        "您的账号受限，请前往安全中心申诉\n帮助中心"));
    }

    @Test
    public void recognizesBossPrimaryTabPage() {
        assertTrue(BossAccessibilityService.isBossMainTabPage(
                "聊天\n职位\n发现\n消息\n我的"));
        assertFalse(BossAccessibilityService.isBossMainTabPage(
                "AI应用开发工程师\n立即沟通\n职位详情"));
        assertTrue(BossAccessibilityService.isNationwideCity("全国"));
        assertTrue(BossAccessibilityService.isNationwideCity("不限"));
        assertFalse(BossAccessibilityService.isNationwideCity("杭州市"));
        assertEquals("待处理：AI暂不可用：HTTP 429",
                BossAccessibilityService.aiUnavailableDetail("HTTP 429"));
    }

    @Test
    public void assistantForegroundPauseOnlyAppliesWhileRunning() {
        assertFalse(BossAccessibilityService.shouldPauseForAssistantForeground(false, true));
        assertTrue(BossAccessibilityService.shouldPauseForAssistantForeground(true, true));
        assertFalse(BossAccessibilityService.shouldPauseForAssistantForeground(true, false));
    }

    @Test
    public void rejectsExplicitStudentAndCohortConflicts() {
        assertEquals("岗位明确不招未毕业/在校生",
                JobRules.studentQualificationReason("AI应用工程师",
                        "看清楚再投！只安排线下面试，未毕业请勿投递！", 2027));
        assertEquals("届别不匹配：岗位限定 2028届，当前为 2027 届",
                JobRules.studentQualificationReason("2028届AI实习生", "", 2027));
        assertEquals("", JobRules.studentQualificationReason("AI应用工程师",
                "面向2027届及2028届毕业生", 2027));
        assertEquals("", JobRules.studentQualificationReason("AI应用工程师",
                "未毕业请勿投递", 2020));
    }

    @Test
    public void nationwideSearchStillEnforcesOnsiteCities() {
        assertEquals("仅线下面试且城市不在可接受范围：西安·电子城",
                JobRules.onsiteCityReason("只安排线下面试，未毕业请勿投递",
                        "西安·电子城", "杭州,上海"));
        assertEquals("", JobRules.onsiteCityReason("只安排线下面试",
                "杭州·余杭区", "杭州,上海"));
        assertEquals("", JobRules.onsiteCityReason("支持远程办公",
                "西安", "杭州"));
        assertEquals("待确认：仅线下面试但未配置可接受城市",
                JobRules.onsiteCityReason("仅线下面试", "西安", ""));
    }

    @Test
    public void cityQueueSupportsSingleAndMultipleCities() {
        assertEquals(Collections.singletonList("杭州"),
                JobRules.splitCities("杭州"));
        assertEquals(Arrays.asList("杭州", "上海", "深圳"),
                JobRules.splitCities("杭州,上海\n深圳"));
        assertEquals(Arrays.asList("杭州", "上海", "南京"),
                JobRules.splitCities("杭州，上海；南京"));
        assertTrue(JobRules.splitCities("  ").isEmpty());
    }

    @Test
    public void aiOutputIsNormalizedAndStrictlyBounded() {
        assertTrue(AiClient.isAllowedAiEndpoint("https://api.example.com/v1", false));
        assertFalse(AiClient.isAllowedAiEndpoint("http://192.168.1.2:8000/v1", false));
        assertTrue(AiClient.isAllowedAiEndpoint("http://192.168.1.2:8000/v1", true));
        assertEquals("您好，希望进一步沟通。",
                AiClient.sanitizeGreeting("```text\n您好，希望进一步沟通。\n```"));
        assertEquals("{\042match\042:true}",
                AiClient.extractJson("说明文字 {\042match\042:true} 结尾"));
        String completeGreeting = "您好，我看到这个岗位需要 Agent 和 RAG 能力。"
                + "我参与过语音病历结构化项目，负责 LangGraph 多智能体链路和异步任务处理，"
                + "希望进一步沟通。";
        assertEquals(completeGreeting, AiClient.sanitizeGreeting(completeGreeting));
        assertTrue(completeGreeting.length() > 60);
        assertTrue(AiClient.requiresDisabledThinking("deepseek-v4-pro"));
        assertTrue(AiClient.requiresDisabledThinking("glm-4.6"));
        assertFalse(AiClient.requiresDisabledThinking("gpt-4.1-mini"));
        assertTrue(JobRules.isDailyRate("200-300元/天"));
        assertFalse(JobRules.isDailyRate("8-15K"));
        assertTrue(JobRules.meetsMinimumDailyRate("200-300元/天", 150));
        assertTrue(JobRules.meetsMinimumDailyRate("150-300元/天", 150));
        assertFalse(JobRules.meetsMinimumDailyRate("100-200元/天", 150));
        double[] daily = JobRules.parseSalaryToMonthlyK("200-300元/天");
        assertEquals(4.35, daily[0], 0.01);
        assertEquals(6.525, daily[1], 0.01);
        assertEquals("A|B|C|D|E", AiClient.fillPromptTemplate(
                "%s|%s|%s|%s|%s", "A", "B", "C", "D", "E"));
        assertEquals("x$1 y", AiClient.fillPromptTemplate("x%s y", "$1"));
    }

    private static long at(int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(2026, Calendar.NOVEMBER, 2, hour, minute, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }
}

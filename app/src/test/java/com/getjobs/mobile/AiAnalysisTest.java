package com.getjobs.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Collections;

public class AiAnalysisTest {
    private static final String DEFAULT_GREETING = "旧默认招呼语";

    @Test
    public void connectionTestKeepsGreetingFailureReasonSeparateFromNetworkFailure() {
        AiClient.Analysis matched = AiClient.Analysis.ok(true, 90, "匹配",
                Collections.singletonList(new AiClient.Analysis.Evidence(
                        "Python", "FastAPI病历服务", "high")),
                Collections.emptyList(), "", "")
                .withGreetingIssue("第 2 组简历证据未被招呼语有效支持");
        AiClient.Result result = AiClient.connectionTestResult(matched);
        assertFalse(result.success);
        assertTrue(result.error.contains("AI 已响应"));
        assertTrue(result.error.contains("第 2 组简历证据"));
        AiClient.Result network = AiClient.connectionTestResult(
                AiClient.Analysis.error("UnknownHostException"));
        assertEquals("UnknownHostException", network.error);
    }

    @Test
    public void parsesStructuredMatchEvidenceAndGaps() throws Exception {
        String greeting = "您好，我在医疗知识库项目中用LangGraph做过多节点流程，"
                + "也处理过检索召回。想了解团队更看重哪部分工作？";
        JSONObject raw = new JSONObject()
                .put("match", true)
                .put("score", 82)
                .put("reason", "Agent与后端经验匹配")
                .put("matched_evidence", new JSONArray().put(new JSONObject()
                        .put("requirement", "Agent工作流")
                        .put("evidence", "LangGraph多节点知识库")
                        .put("strength", "high")))
                .put("gaps", new JSONArray().put("Kubernetes生产部署"))
                .put("greeting", greeting);

        AiClient.Analysis result = AiClient.parseAnalysis(raw.toString(), DEFAULT_GREETING);

        assertTrue(result.success);
        assertTrue(result.matched);
        assertEquals(82, result.score);
        assertEquals(1, result.matchedEvidence.size());
        assertEquals("Agent工作流", result.matchedEvidence.get(0).requirement);
        assertEquals("LangGraph多节点知识库", result.matchedEvidence.get(0).evidence);
        assertEquals(Collections.singletonList("Kubernetes生产部署"), result.gaps);
        assertEquals(greeting, result.greeting);
        assertEquals(1, AiClient.evidenceLines(
                AiClient.evidenceJson(result.matchedEvidence)).size());
        assertEquals(Collections.singletonList("Kubernetes生产部署"),
                AiClient.gapLines(AiClient.gapsJson(result.gaps)));
    }

    @Test
    public void parsesTruncatedJsonByClosingUnfinishedArray() {
        String raw = "{\"match\":true,\"score\":82,\"reason\":\"match\","
                + "\"matched_evidence\":[{\"requirement\":\"Agent workflow\","
                + "\"evidence\":\"LangGraph knowledge base\",\"strength\":\"high\"},"
                + "{\"requirement\":\"RAG optimization\","
                + "\"evidence\":\"Built 120 test cases\",\"strength\":\"high\"}";

        AiClient.Analysis result = AiClient.parseAnalysis(raw, "");

        assertTrue(result.success);
        assertEquals(82, result.score);
        assertEquals(2, result.matchedEvidence.size());
        assertTrue(AiClient.extractJson(raw).endsWith("]}"));
    }

    @Test
    public void acceptsLegacyAnalysisAndClampsScore() throws Exception {
        String greeting = "您好，我看到岗位需要Agent和RAG能力，也参与过知识库项目和多智能体链路，希望进一步沟通。";
        String legacy = new JSONObject().put("match", true)
                .put("reason", "方向匹配").put("greeting", greeting).toString();
        AiClient.Analysis oldResult = AiClient.parseAnalysis(legacy, DEFAULT_GREETING);
        assertTrue(oldResult.success);
        assertEquals(0, oldResult.score);
        assertTrue(oldResult.matchedEvidence.isEmpty());
        assertTrue(oldResult.gaps.isEmpty());

        String clamped = new JSONObject().put("match", false)
                .put("score", 180).put("reason", "方向不符")
                .put("matched_evidence", new JSONArray())
                .put("gaps", new JSONArray())
                .put("greeting", "不应使用").toString();
        AiClient.Analysis result = AiClient.parseAnalysis(clamped, DEFAULT_GREETING);
        assertTrue(result.success);
        assertFalse(result.matched);
        assertEquals(100, result.score);
        assertEquals("", result.greeting);
    }

    @Test
    public void rejectsTemplateAndKeywordStuffedGreetings() throws Exception {
        String shortGreeting = new JSONObject().put("match", true)
                .put("score", 80).put("reason", "匹配")
                .put("greeting", "您好。").toString();
        AiClient.Analysis shortResult = AiClient.parseAnalysis(shortGreeting, DEFAULT_GREETING);
        assertTrue(shortResult.success);
        assertEquals("", shortResult.greeting);
        assertFalse(AiClient.isGreetingQualityAcceptable(
                "您好，我对这个 AI 应用岗位很感兴趣，具备 Agent/RAG 和后端经验。"));
        assertFalse(AiClient.isGreetingQualityAcceptable(
                "我做 LangChain 时用了 LangGraph、RAG、FastAPI 和 Agent，团队需要什么？"));
        assertTrue(AiClient.isGreetingQualityAcceptable(
                "我在医疗知识库项目里做过五节点流程，主要处理检索召回和任务拆解。"
                        + "团队当前更关注落地还是效果评测？"));
        assertTrue(AiClient.isGreetingQualityAcceptable(
                "用LangGraph搭了五节点条件路由工作流，召回加入关键词加权后命中率明显提升。"
                        + "你们现在RAG链路更偏固定检索还是条件路由？"));
        assertTrue(AiClient.isGreetingQualityAcceptable(
                "我在医疗知识库项目里搭过五节点条件路由，接入LangGraph、RAG、"
                        + "FastAPI和Agent，完成检索优化后命中率提升了15%。"));
        assertTrue(AiClient.isGreetingQualityAcceptable(
                "参与过医疗病历结构化，从录音接入、字段抽取到人工复核都跑通过，"
                        + "也处理过检索召回和任务拆解。"));
        assertFalse(AiClient.isGreetingQualityAcceptable(
                "您好，我非常希望加入团队并进一步了解这个岗位的具体情况和发展空间，"
                        + "也希望了解团队接下来的重点安排。请问团队下一步主要关注什么方向？"));
    }

    @Test
    public void acceptsGreetingOnlyWhenItQuotesJobRequirementAndResumeEvidence() throws Exception {
        AiClient.Analysis.Evidence evidence = new AiClient.Analysis.Evidence(
                "负责RAG检索与Agent工作流",
                "参与医疗语音病历项目，使用LangGraph搭建五节点工作流", "high");
        String greeting = "我在医疗语音病历项目里用LangGraph搭了五节点工作流，"
                + "重点处理检索召回和条件路由。团队现在更看重落地还是效果评测？";
        String raw = new JSONObject()
                .put("greeting", greeting)
                .put("used_evidence_quote", "医疗语音病历项目")
                .put("used_requirement_quote", "Agent工作流")
                .toString();

        assertEquals(greeting, AiClient.parseGroundedGreeting(raw, evidence));
        assertTrue(AiClient.isGreetingGrounded(greeting, evidence.evidence,
                "医疗语音病历项目", evidence.requirement, "Agent工作流"));
    }

    @Test
    public void rejectsGenericOrTruncatedEvidenceGreetings() {
        AiClient.Analysis.Evidence evidence = new AiClient.Analysis.Evidence(
                "负责RAG检索与Agent工作流",
                "参与医疗语音病历项目，使用LangGraph搭建五节点工作流", "high");
        String generic = "您好，我参与过相关项目，也做过一些开发。团队目前最看重哪部分工作？";
        String truncated = "您好，我参与过LangCha做过的项目，团队目前最看重哪部分工作？";

        assertFalse(AiClient.isGreetingQualityAcceptable(generic));
        assertFalse(AiClient.isGreetingGrounded(generic, evidence.evidence,
                "相关项目", evidence.requirement, "工作"));
        assertFalse(AiClient.isGreetingGrounded(truncated, evidence.evidence,
                "LangCha", evidence.requirement, "Agent"));
    }

    @Test
    public void lenientValidationKeepsGroundedParaphraseAndReportsReason() throws Exception {
        AiClient.Analysis.Evidence evidence = new AiClient.Analysis.Evidence(
                "知识库搭建、RAG优化与工具编排",
                "基于 LangGraph 搭建五节点条件路由工作流，摒弃固定检索链路", "high");
        String greeting = "我用LangGraph搭过五节点条件路由工作流，按状态动态选检索路径，"
                + "替代固定链路。你们现在业务里更常卡在知识库召回不准，还是工具编排接不上内部系统？";
        String raw = new JSONObject()
                .put("greeting", greeting)
                .put("used_evidence_quote", "基于 LangGraph 搭建五节点条件路由工作流")
                .put("used_requirement_quote", "知识库搭建")
                .toString();

        AiClient.GreetingValidation strict =
                AiClient.validateGroundedGreeting(raw, evidence, false);
        AiClient.GreetingValidation lenient =
                AiClient.validateGroundedGreeting(raw, evidence, true);

        assertFalse(strict.accepted);
        assertFalse(strict.reason.isBlank());
        assertFalse(strict.evidenceQuoteInGreeting);
        assertTrue("reason=" + lenient.reason + " evidence=" + lenient.evidenceGrounded
                        + " requirement=" + lenient.requirementGrounded,
                lenient.accepted);
        assertEquals(greeting, lenient.greeting);
    }

    @Test
    public void lenientValidationDoesNotAcceptSingleSharedTechWord() throws Exception {
        AiClient.Analysis.Evidence evidence = new AiClient.Analysis.Evidence(
                "负责RAG检索与Agent工作流",
                "参与医疗语音病历项目，使用LangGraph搭建五节点工作流", "high");
        String greeting = "我之前用LangGraph做过一些开发，也处理过检索相关的工作，"
                + "对岗位内容比较感兴趣。";
        String raw = new JSONObject()
                .put("greeting", greeting)
                .put("used_evidence_quote", "LangGraph")
                .put("used_requirement_quote", "RAG检索")
                .toString();

        AiClient.GreetingValidation lenient =
                AiClient.validateGroundedGreeting(raw, evidence, true);

        assertFalse("accepted=" + lenient.greeting + " reason=" + lenient.reason
                        + " evidence=" + lenient.evidenceGrounded
                        + " requirement=" + lenient.requirementGrounded,
                lenient.accepted);
        assertTrue(lenient.reason.contains("证据未被招呼语有效支持"));
    }

    @Test
    public void lenientValidationDoesNotAcceptSingleRequirementKeyword() throws Exception {
        AiClient.Analysis.Evidence evidence = new AiClient.Analysis.Evidence(
                "负责Agent编排",
                "基于LangGraph搭建五节点条件路由工作流", "high");
        String greeting = "我用LangGraph搭过五节点条件路由工作流，也用Agent处理过流程，效果不错。";
        String raw = new JSONObject()
                .put("greeting", greeting)
                .put("used_evidence_quote", "五节点条件路由工作流")
                .put("used_requirement_quote", "Kubernetes部署")
                .toString();

        AiClient.GreetingValidation lenient =
                AiClient.validateGroundedGreeting(raw, evidence, true);

        assertFalse(lenient.accepted);
        assertFalse(lenient.reason.isBlank());
    }

    @Test
    public void filtersEvidenceThatCannotBeLocatedInResumeOrJd() {
        AiClient.Analysis.Evidence valid = new AiClient.Analysis.Evidence(
                "负责Agent工作流", "医疗语音病历项目", "high");
        AiClient.Analysis.Evidence invented = new AiClient.Analysis.Evidence(
                "负责Kubernetes生产部署", "负责千万级并发平台", "high");
        AiClient.Analysis analysis = AiClient.Analysis.ok(true, 88, "方向匹配",
                java.util.Arrays.asList(valid, invented), Collections.emptyList(), "", "");

        AiClient.Analysis verified = AiClient.validateAnalysisGrounding(analysis,
                "项目：医疗语音病历项目，负责Agent工作流开发。",
                "岗位职责：负责Agent工作流；有医疗项目经验优先。");

        assertTrue(verified.success);
        assertEquals(1, verified.matchedEvidence.size());
        assertEquals("医疗语音病历项目", verified.matchedEvidence.get(0).evidence);
    }

    @Test
    public void preservesGreetingIssueForPendingRecord() {
        AiClient.Analysis pending = AiClient.Analysis.ok(true, 80, "方向匹配",
                        Collections.emptyList(), Collections.emptyList(), "", "")
                .withGreetingIssue("AI招呼语未通过证据校验：证据未被招呼语有效支持")
                .withAiAudit("{\"stage\":\"greeting\"}");

        assertTrue(pending.success);
        assertTrue(pending.matched);
        assertEquals("", pending.greeting);
        assertTrue(pending.greetingIssue.contains("证据未被招呼语有效支持"));
        assertTrue(pending.aiAudit.contains("\"stage\":\"greeting\""));
    }

    @Test
    public void multilineGreetingRequiresTwoDistinctVerifiedMatches() throws Exception {
        AiClient.Analysis.Evidence tooling = new AiClient.Analysis.Evidence(
                "开发Agent/RAG工程底座：集成LangChain/LlamaIndex等框架，构建可扩展的插件执行环境",
                "将解析和分类能力封装为标准可调度工具，实现“正文修订 / 补充实验”双路径智能路由；通过 Few-shot 优化疑难场景，难例子集准确率从 60% 提升至 90%。",
                "high");
        AiClient.Analysis.Evidence deployment = new AiClient.Analysis.Evidence(
                "构建模型部署流水线，实现量化压缩、动态批处理等推理加速方案",
                "合并 LoRA 后用 vLLM 部署为 OpenAI 兼容服务，通过量化与 batch 策略处理 OOM、并发和启动问题。",
                "high");
        java.util.List<AiClient.Analysis.Evidence> evidence =
                java.util.Arrays.asList(tooling, deployment);
        String greeting = "您好，我把论文解析和分类封装成可调度工具，做双路径路由，"
                + "并用 Few-shot 把难例准确率从60%提到90%；也合并过 LoRA、"
                + "用 vLLM 处理量化和 batch 部署。看到岗位既要搭 Agent/RAG 工程底座，"
                + "又涉及推理加速，想进一步聊。";
        String onePair = new JSONObject()
                .put("greeting", greeting)
                .put("used_matches", new JSONArray().put(new JSONObject()
                        .put("evidence_quote", "将解析和分类能力封装为标准可调度工具")
                        .put("requirement_quote", "构建可扩展的插件执行环境")))
                .toString();
        AiClient.GreetingValidation rejected =
                AiClient.validateGroundedGreeting(onePair, evidence, true);
        assertFalse(rejected.accepted);
        assertTrue(rejected.reason.contains("至少需要 2 组"));

        String twoPairs = new JSONObject()
                .put("greeting", greeting)
                .put("used_matches", new JSONArray()
                        .put(new JSONObject()
                                .put("evidence_quote", "将解析和分类能力封装为标准可调度工具")
                                .put("requirement_quote", "构建可扩展的插件执行环境"))
                        .put(new JSONObject()
                                .put("evidence_quote", "合并 LoRA 后用 vLLM 部署为 OpenAI 兼容服务")
                                .put("requirement_quote", "实现量化压缩、动态批处理等推理加速方案")))
                .toString();
        AiClient.GreetingValidation accepted =
                AiClient.validateGroundedGreeting(twoPairs, evidence, true);
        assertTrue(accepted.reason, accepted.accepted);
        assertTrue(accepted.reason.contains("覆盖 2 组"));
    }

    @Test
    public void greetingPromptUsesMultipleVerifiedCapabilities() {
        java.util.List<AiClient.Analysis.Evidence> evidence = java.util.Arrays.asList(
                new AiClient.Analysis.Evidence("负责RAG优化",
                        "搭建五节点条件路由工作流", "high"),
                new AiClient.Analysis.Evidence("负责效果评测",
                        "自建120条评测集，准确率提升20%", "high"),
                new AiClient.Analysis.Evidence("对接内部系统",
                        "使用FastAPI实现异步任务和失败重试", "medium"));
        String prompt = AiClient.buildGreetingPrompt(
                "AI应用工程师", "示例公司", "12-20K", "负责RAG、Agent编排和效果评测。",
                evidence, Collections.singletonList("我用LangGraph搭过五节点"), "您好。");

        assertTrue(prompt.contains("必须覆盖 2-3 组"));
        assertTrue(prompt.contains("used_matches"));
        assertTrue(prompt.contains("evidence_quote"));
        assertTrue(prompt.contains("1. 岗位要求：负责RAG优化"));
        assertTrue(prompt.contains("2. 岗位要求：负责效果评测"));
        assertTrue(prompt.contains("最近使用过的招呼语开头"));
        assertTrue(prompt.contains("我用LangGraph搭过五节点"));
    }
}

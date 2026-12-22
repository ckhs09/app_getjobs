package com.getjobs.mobile;
import org.junit.Test;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.*;
import static org.junit.Assert.*;
public class AiWorkbenchPreviewTest {
 private Map<String,String> form(String base) {
  Map<String,String> f=new HashMap<>(); f.put("baseUrl",base);f.put("apiKey","fictional-preview-key");f.put("model","chosen-model");
  f.put("resume","虚构简历：开发演示系统");f.put("jd","虚构岗位：完全不同方向");f.put("title","示例职位");f.put("company","虚构公司");f.put("salary","");return f;
 }
 private String chat(String text) throws Exception { return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("message",new JSONObject().put("content",text)))).toString(); }
 @Test public void mismatchPreservesHttpSuccessWithoutBossOrJobStore() throws Exception {
  try(LocalAiServer s=new LocalAiServer()) {
   s.response.set(chat("{\"match\":false,\"score\":10,\"reason\":\"样本不匹配\",\"matched_evidence\":[],\"gaps\":[]}"));
   AiWorkbenchClient transport=new AiWorkbenchClient(false); Map<String,String> f=form(s.base);
   AiClient.Analysis result=new AiClient(f,transport).analyze(f.get("title"),f.get("company"),"",f.get("jd"));
   assertTrue(result.success);assertFalse(result.matched);assertTrue(result.greeting.isEmpty());assertEquals(1,transport.successfulRequests);assertNull(transport.lastFailure);assertEquals(1,s.calls.get());
  }
 }
 @Test public void invalidAnalysisIsValidationFailureNotConnectionFailure() throws Exception {
  try(LocalAiServer s=new LocalAiServer()) {
   s.response.set(chat("not structured analysis")); AiWorkbenchClient transport=new AiWorkbenchClient(false); Map<String,String> f=form(s.base);
   AiClient.Analysis result=new AiClient(f,transport).analyze(f.get("title"),f.get("company"),"",f.get("jd"));
   assertFalse(result.success);assertTrue(result.greeting.isEmpty());assertEquals(1,transport.successfulRequests);assertNull(transport.lastFailure);
  }
 }
 @Test public void authFailureNeverCallsAnotherProviderOrBoss() throws Exception {
  try(LocalAiServer s=new LocalAiServer()) {
   s.status.set(401);s.response.set("{}");AiWorkbenchClient transport=new AiWorkbenchClient(false);Map<String,String> f=form(s.base);
   AiClient.Analysis result=new AiClient(f,transport).analyze(f.get("title"),f.get("company"),"",f.get("jd"));
   assertFalse(result.success);assertEquals("AUTH",transport.lastFailure.category);assertEquals(1,s.calls.get());
  }
 }
 @Test public void badGreetingIsQualityFailureWithSuccessfulRequestsAndDiagnostic() throws Exception {
  try(LocalAiServer s=new LocalAiServer()) {
   Map<String,String> f=form(s.base);
   String analysis="{\"match\":true,\"score\":85,\"reason\":\"样本匹配\",\"matched_evidence\":[{\"requirement\":\"开发演示系统\",\"evidence\":\"开发演示系统\",\"strength\":\"high\"}],\"gaps\":[]}";
   // One analysis followed by deliberately invalid short greetings, all on this server.
   s.queuedResponses.add(chat(analysis)); s.response.set(chat("你好"));
   AiWorkbenchClient transport=new AiWorkbenchClient(false);
   AiClient.Analysis a=new AiClient(f,transport).analyze("示例职位","虚构公司","","开发演示系统");
   assertTrue(a.success);assertTrue(a.matched);assertTrue(a.greeting.isEmpty());assertFalse(a.greetingIssue.isEmpty());
   assertTrue(transport.successfulRequests>=2);assertNull(transport.lastFailure);assertFalse(a.aiAudit.isEmpty());
  }
 }
 @Test public void groundedGreetingCanBePreviewedWithoutAnyBossDependency() throws Exception {
  try(LocalAiServer s=new LocalAiServer()) {
   Map<String,String> f=form(s.base);
   f.put("resume","参与医疗语音病历项目，使用LangGraph搭建五节点工作流");
   f.put("jd","负责RAG检索与Agent工作流");
   String analysis="{\"match\":true,\"score\":85,\"reason\":\"样本匹配\",\"matched_evidence\":[{\"requirement\":\"负责RAG检索与Agent工作流\",\"evidence\":\"参与医疗语音病历项目，使用LangGraph搭建五节点工作流\",\"strength\":\"high\"}],\"gaps\":[]}";
   String greeting="我在医疗语音病历项目里用LangGraph搭了五节点工作流，重点处理检索召回和条件路由。团队现在更看重落地还是效果评测？";
   String generated=new JSONObject().put("greeting",greeting).put("used_evidence_quote","医疗语音病历项目").put("used_requirement_quote","Agent工作流").toString();
   s.queuedResponses.add(chat(analysis));s.response.set(chat(generated));
   AiWorkbenchClient transport=new AiWorkbenchClient(false);
   AiClient.Analysis a=new AiClient(f,transport).analyze(f.get("title"),f.get("company"),"",f.get("jd"));
   assertTrue(a.success);assertTrue(a.matched);assertEquals(greeting,a.greeting);assertNull(transport.lastFailure);assertTrue(s.calls.get()>=2);
  }
 }
}

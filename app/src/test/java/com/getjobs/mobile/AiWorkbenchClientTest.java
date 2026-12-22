package com.getjobs.mobile;
import org.junit.*;
import static org.junit.Assert.*;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.*;

public class AiWorkbenchClientTest {
    private LocalAiServer server;
    private String base;
    @Before public void setup() throws Exception { server = new LocalAiServer(); base = server.base; }
    @After public void close() throws Exception { server.close(); }
    @Test public void rootAndV1HaveExactlyOneVersionPrefix() {
        assertEquals(base+"/v1/models", AiWorkbenchClient.endpoint(base,"models",false));
        assertEquals(base+"/v1/models", AiWorkbenchClient.endpoint(base+"/v1/","models",false));
        assertEquals(base+"/proxy/v1/chat/completions", AiWorkbenchClient.endpoint(base+"/proxy/v1","test",false));
    }
    @Test public void modelsAreExplicitSortedAndUseAuthorizationHeader() {
        assertEquals(Arrays.asList("model-a","model-z"),new AiWorkbenchClient(false).models(base+"/v1","fictional-key"));
        assertEquals("/v1/models",server.path); assertEquals("Bearer fictional-key", server.authorization);
        assertFalse(server.path.contains("fictional-key")); assertEquals(1,server.calls.get());
    }
    @Test public void singleModelTestSendsOnlyTinyPromptAndNeverFallback() {
        server.response.set("{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}");
        assertEquals("OK",new AiWorkbenchClient(false).test(base,"fictional-key","chosen-model"));
        assertTrue(server.body.contains("chosen-model")); assertTrue(server.body.contains("Reply with OK only."));
        assertFalse(server.body.contains("resume")); assertEquals(1,server.calls.get());
    }
    @Test public void explicitBalanceIsDifferentFromGeneric429() {
        assertEquals("RATE_LIMIT",AiWorkbenchClient.classify(429,"{}").category);
        assertEquals("RATE_LIMIT",AiWorkbenchClient.classify(429,"{\"error\":{\"code\":\"insufficient_quota\"}}").category);
        assertEquals("BALANCE",AiWorkbenchClient.classify(400,"{\"error\":{\"message\":\"余额不足\"}}").category);
        assertEquals("SERVICE_ERROR",AiWorkbenchClient.classify(402,"{}").category);
    }
    @Test public void authAndModelFailuresHaveSpecificCategories() {
        assertEquals("AUTH",AiWorkbenchClient.classify(401,"{}").category);
        assertEquals("MODEL_UNAVAILABLE",AiWorkbenchClient.classify(403,"{\"error\":{\"code\":\"model_access_denied\"}}").category);
        server.status.set(401); server.response.set("{\"error\":{\"message\":\"fictional-key\"}}");
        try { new AiWorkbenchClient(false).models(base,"fictional-key"); fail("expected auth failure"); }
        catch(AiWorkbenchClient.Failure e) { assertEquals("AUTH",e.category); assertFalse(e.getMessage().contains("fictional-key")); }
    }
    @Test public void timeoutIsNotBalanceOrAuthentication() {
        try { new AiWorkbenchClient(false,100,40,150).models(base+"/slow","fictional-key"); fail("expected timeout"); }
        catch(AiWorkbenchClient.Failure e) { assertEquals("TIMEOUT",e.category); }
    }
    @Test public void redirectNeverForwardsCredential() {
        server.status.set(302);
        try { new AiWorkbenchClient(false).models(base,"fictional-key"); fail("expected redirect refusal"); }
        catch(AiWorkbenchClient.Failure e) { assertEquals("REDIRECT",e.category); }
        assertEquals(1,server.calls.get());
    }
    @Test public void invalidResponsesAreNotConnectionFailures() {
        server.response.set("not json");
        try { new AiWorkbenchClient(false).models(base,"fictional-key"); fail("expected invalid JSON"); }
        catch(AiWorkbenchClient.Failure e) { assertEquals("INVALID_RESPONSE",e.category); }
    }
    @Test public void queryAndUserInfoAreRejectedBeforeAnyNetwork() {
        for (String url: Arrays.asList(base+"?key=fictional-key","https://user:pass@example.invalid/v1")) {
            try { AiWorkbenchClient.endpoint(url,"models",false); fail("expected rejection"); }
            catch(AiWorkbenchClient.Failure e) { assertEquals("INVALID_CONFIG",e.category); }
        }
        assertEquals(0,server.calls.get());
    }
    @Test public void emptyModelListIsValidAndNoModelIsAutomaticallyChosen() {
        server.response.set("{\"data\":[]}");
        assertTrue(new AiWorkbenchClient(false).models(base,"fictional-key").isEmpty());
    }
    @Test public void keyInPathIsRejectedWithoutSendingOrEchoing() {
        try { new AiWorkbenchClient(false).models(base + "/fictional-key", "fictional-key"); fail("expected rejection"); }
        catch(AiWorkbenchClient.Failure e) { assertEquals("INVALID_CONFIG", e.category); assertFalse(e.getMessage().contains("fictional-key")); }
        assertEquals(0,server.calls.get());
        assertFalse(AiWorkbenchClient.safe("echo fictional-key", " fictional-key ").contains("fictional-key"));
    }
    @Test public void encodedKeyInPathIsAlsoRejectedBeforeSending() {
        try { new AiWorkbenchClient(false).models(base + "/fictional%2Dkey", "fictional-key"); fail("expected rejection"); }
        catch(AiWorkbenchClient.Failure e) { assertEquals("INVALID_CONFIG", e.category); }
        assertEquals(0,server.calls.get());
    }
}

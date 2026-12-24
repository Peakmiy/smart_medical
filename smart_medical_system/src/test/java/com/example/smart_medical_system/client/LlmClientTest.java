package com.example.smart_medical_system.client;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.config.InternalAiAuthInterceptor;
import com.example.smart_medical_system.config.LlmConfig;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ReactiveHttpOutputMessage;
import org.springframework.http.codec.HttpMessageWriter;
import org.springframework.mock.http.client.reactive.MockClientHttpRequest;
import org.springframework.web.reactive.function.BodyInserter;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmClientTest {

    @Test
    void chatAndDeleteThread_sendInternalTokenHeader() {
        List<ClientRequest> capturedRequests = new ArrayList<>();
        AtomicReference<String> chatRequestBody = new AtomicReference<>();

        String sseResp = "data: {\"delta\":\"建议挂消化内科\"}\n\nevent: done\ndata: [COMPLETE]\n\n";
        ExchangeFunction exchange = request -> {
            capturedRequests.add(request);
            if (request.method() == HttpMethod.POST) {
                chatRequestBody.set(extractRequestBody(request));
                return Mono.just(sseResponse(HttpStatus.OK, sseResp));
            }
            return Mono.just(ClientResponse.create(HttpStatus.OK).build());
        };

        LlmClient client = createClient(exchange, "secret-bidirectional-token");

        String reply = client.chat("胃胀反酸", "thread-1", List.of(), 9L, "张小明");
        client.deleteThread("thread-1");

        assertEquals("建议挂消化内科", reply);
        assertEquals(2, capturedRequests.size());
        String sentJson = chatRequestBody.get();
        assertTrue(sentJson.contains("\"patient_id\":9"));
        assertTrue(sentJson.contains("\"patient_name\":\"张小明\""));
        assertEquals("secret-bidirectional-token",
                capturedRequests.get(0).headers().getFirst(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN));
        assertEquals("secret-bidirectional-token",
                capturedRequests.get(1).headers().getFirst(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN));
        assertEquals(HttpMethod.DELETE, capturedRequests.get(1).method());
        assertTrue(capturedRequests.get(1).url().toString().contains("thread_id=thread-1"));
    }

    @Test
    void chat_omitsBlankPatientNameFromPayload() {
        AtomicReference<String> chatRequestBody = new AtomicReference<>();
        String sseResp = "data: {\"delta\":\"好的\"}\n\nevent: done\ndata: [COMPLETE]\n\n";

        ExchangeFunction exchange = request -> {
            chatRequestBody.set(extractRequestBody(request));
            return Mono.just(sseResponse(HttpStatus.OK, sseResp));
        };

        LlmClient client = createClient(exchange, "secret-token");
        client.chat("查我的预约", "thread-2", List.of(), 9L, "   ");

        assertFalse(chatRequestBody.get().contains("patient_name"));
    }

    @Test
    void chatStream_forwardsStatusDeltaDoneAndInvokesSaveCallback() {
        String sseResp = ""
                + "event: status\ndata: {\"status\":\"正在查询消化内科号源...\"}\n\n"
                + "data: {\"delta\":\"建议挂\"}\n\n"
                + "data: {\"delta\":\"消化内科\"}\n\n"
                + "event: done\ndata: [COMPLETE]\n\n";

        ExchangeFunction exchange = request -> Mono.just(sseResponse(HttpStatus.OK, sseResp));
        List<String> sentFrames = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<String> savedContent = new AtomicReference<>();

        LlmClient client = new LlmClient(defaultConfig("token-1"), WebClient.builder().exchangeFunction(exchange).build(), Schedulers.immediate()) {
            @Override
            protected SseEmitter createSseEmitter(long timeoutMs) {
                return new RecordingSseEmitter(timeoutMs, sentFrames, completed);
            }
        };

        client.chatStream("胃胀反酸", "thread-3", List.of(), 9L, "张小明", savedContent::set);

        assertTrue(completed.get());
        assertEquals("建议挂消化内科", savedContent.get());
        assertEquals(4, sentFrames.size());
        assertTrue(sentFrames.get(0).contains("event:status") && sentFrames.get(0).contains("正在查询消化内科号源..."));
        assertTrue(sentFrames.get(1).contains("建议挂"));
        assertTrue(sentFrames.get(2).contains("消化内科"));
        assertTrue(sentFrames.get(3).contains("event:done") && sentFrames.get(3).contains("[COMPLETE]"));
    }

    @Test
    void chatStream_forwardsAgentErrorEventWithoutSaving() {
        String sseResp = ""
                + "data: {\"delta\":\"部分文本\"}\n\n"
                + "event: error\ndata: {\"error\":\"信息检索失败，请稍后重试。\"}\n\n"
                + "event: done\ndata: [COMPLETE]\n\n";

        ExchangeFunction exchange = request -> Mono.just(sseResponse(HttpStatus.OK, sseResp));
        List<String> sentFrames = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<String> savedContent = new AtomicReference<>();

        LlmClient client = new LlmClient(defaultConfig("token-1"), WebClient.builder().exchangeFunction(exchange).build(), Schedulers.immediate()) {
            @Override
            protected SseEmitter createSseEmitter(long timeoutMs) {
                return new RecordingSseEmitter(timeoutMs, sentFrames, completed);
            }
        };

        client.chatStream("发烧", "thread-4", List.of(), 9L, "张小明", savedContent::set);

        assertTrue(completed.get());
        assertNull(savedContent.get());
        assertTrue(sentFrames.stream().anyMatch(f -> f.contains("event:error") && f.contains("信息检索失败")));
        assertTrue(sentFrames.stream().anyMatch(f -> f.contains("event:done") && f.contains("[COMPLETE]")));
    }

    @Test
    void chatStream_upstreamNon200SendsErrorFrameWithoutSaving() {
        ExchangeFunction exchange = request -> Mono.just(
                ClientResponse.create(HttpStatus.INTERNAL_SERVER_ERROR)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN_VALUE)
                        .body("upstream error")
                        .build()
        );
        List<String> sentFrames = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<String> savedContent = new AtomicReference<>();

        LlmClient client = new LlmClient(defaultConfig("token-1"), WebClient.builder().exchangeFunction(exchange).build(), Schedulers.immediate()) {
            @Override
            protected SseEmitter createSseEmitter(long timeoutMs) {
                return new RecordingSseEmitter(timeoutMs, sentFrames, completed);
            }
        };

        client.chatStream("头晕", "thread-5", List.of(), 9L, "张小明", savedContent::set);

        assertTrue(completed.get());
        assertNull(savedContent.get());
        assertTrue(sentFrames.stream().anyMatch(f -> f.contains("event:error") && f.contains("AI 导诊服务暂不可用")));
    }

    @Test
    void chatStream_cancelsUpstreamFluxWhenClientTimesOut() {
        AtomicBoolean upstreamCancelled = new AtomicBoolean(false);
        AtomicReference<Runnable> timeoutCallbackRef = new AtomicReference<>();
        AtomicReference<String> savedContent = new AtomicReference<>();

        Flux<DataBuffer> neverEndingBody = Flux.<DataBuffer>never()
                .doOnCancel(() -> upstreamCancelled.set(true));

        ExchangeFunction exchange = request -> Mono.just(
                ClientResponse.create(HttpStatus.OK)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
                        .body(neverEndingBody)
                        .build()
        );

        LlmClient client = new LlmClient(defaultConfig("token-1"), WebClient.builder().exchangeFunction(exchange).build(), Schedulers.immediate()) {
            @Override
            protected SseEmitter createSseEmitter(long timeoutMs) {
                return new SseEmitter(timeoutMs) {
                    @Override
                    public synchronized void onTimeout(Runnable callback) {
                        timeoutCallbackRef.set(callback);
                        super.onTimeout(callback);
                    }
                };
            }
        };

        client.chatStream("持续咳嗽", "thread-6", List.of(), 9L, "张小明", savedContent::set);
        assertFalse(upstreamCancelled.get());

        // 模拟客户端/Servlet 触发 SSE 超时
        timeoutCallbackRef.get().run();

        assertTrue(upstreamCancelled.get());
        assertNull(savedContent.get());
    }

    @Test
    void chat_throwsBusinessExceptionOnAgentErrorFrame() {
        String sseResp = "event: error\ndata: {\"error\":\"模型调用失败\"}\n\n";
        ExchangeFunction exchange = request -> Mono.just(sseResponse(HttpStatus.OK, sseResp));
        LlmClient client = createClient(exchange, "token-1");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> client.chat("头痛", "thread-7", List.of(), 9L, "张小明"));
        assertEquals("模型调用失败", ex.getMessage());
    }

    @Test
    void chatStreamWithSources_forwardsSourcesEventAndPassesSourcesToSaveCallback() {
        String sseResp = ""
                + "event: status\ndata: {\"status\":\"正在检索院内药品说明书知识库...\"}\n\n"
                + "event: sources\ndata: {\"sources\":[{\"docId\":5,\"title\":\"口腔专科药品说明书\",\"score\":0.91}]}\n\n"
                + "data: {\"delta\":\"甲硝唑服药期间严禁饮酒。\"}\n\n"
                + "event: done\ndata: [COMPLETE]\n\n";

        ExchangeFunction exchange = request -> Mono.just(sseResponse(HttpStatus.OK, sseResp));
        List<String> sentFrames = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<String> savedContent = new AtomicReference<>();
        AtomicReference<String> savedSources = new AtomicReference<>();

        LlmClient client = new LlmClient(defaultConfig("token-1"), WebClient.builder().exchangeFunction(exchange).build(), Schedulers.immediate()) {
            @Override
            protected SseEmitter createSseEmitter(long timeoutMs) {
                return new RecordingSseEmitter(timeoutMs, sentFrames, completed);
            }
        };

        client.chatStreamWithSources("甲硝唑能喝酒吗", "thread-8", List.of(), 9L, "张小明", (c, s) -> {
            savedContent.set(c);
            savedSources.set(s);
        });

        assertTrue(completed.get());
        assertEquals("甲硝唑服药期间严禁饮酒。", savedContent.get());
        assertTrue(savedSources.get().contains("口腔专科药品说明书"));
        assertTrue(sentFrames.stream().anyMatch(f -> f.contains("event:sources") && f.contains("口腔专科药品说明书")));
    }

    @Test
    void chatStreamWithSources_forwardsMetaEventForCacheHitAndPersistsContent() {
        String sseResp = ""
                + "event: meta\ndata: {\"cached\":true,\"cacheLayer\":\"L1\",\"similarity\":1.0}\n\n"
                + "event: sources\ndata: {\"sources\":[{\"docId\":2,\"title\":\"挂号规则\"}]}\n\n"
                + "data: {\"delta\":\"超过15分钟未支付自动取消。\"}\n\n"
                + "event: done\ndata: [COMPLETE]\n\n";

        ExchangeFunction exchange = request -> Mono.just(sseResponse(HttpStatus.OK, sseResp));
        List<String> sentFrames = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<String> savedContent = new AtomicReference<>();
        AtomicReference<String> savedSources = new AtomicReference<>();

        LlmClient client = new LlmClient(defaultConfig("token-1"), WebClient.builder().exchangeFunction(exchange).build(), Schedulers.immediate()) {
            @Override
            protected SseEmitter createSseEmitter(long timeoutMs) {
                return new RecordingSseEmitter(timeoutMs, sentFrames, completed);
            }
        };

        client.chatStreamWithSources("挂号超时多久取消", "thread-9", List.of(), 9L, "张小明", (c, s) -> {
            savedContent.set(c);
            savedSources.set(s);
        });

        assertTrue(completed.get());
        assertEquals("超过15分钟未支付自动取消。", savedContent.get());
        assertTrue(savedSources.get().contains("挂号规则"));
        assertTrue(sentFrames.stream().anyMatch(f -> f.contains("event:meta") && f.contains("\"cached\":true")));
    }

    @Test
    void triageCacheAdminMethods_sendInternalTokenAndParseJson() {
        List<ClientRequest> captured = new ArrayList<>();
        ExchangeFunction exchange = request -> {
            captured.add(request);
            String json = request.method() == HttpMethod.GET
                    ? "{\"enabled\":true,\"l1_hits\":3,\"kb_version\":2}"
                    : "{\"kb_version\":3,\"cleared_l1\":2,\"cleared_l2\":1}";
            return Mono.just(
                    ClientResponse.create(HttpStatus.OK)
                            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                            .body(json)
                            .build()
            );
        };

        LlmClient client = createClient(exchange, "cache-secret");
        Map<String, Object> stats = client.getTriageCacheStats();
        Map<String, Object> cleared = client.clearTriageCache();

        assertEquals(3, stats.get("l1_hits"));
        assertEquals(3, cleared.get("kb_version"));
        assertEquals(2, captured.size());
        assertEquals(HttpMethod.GET, captured.get(0).method());
        assertTrue(captured.get(0).url().toString().endsWith("/api/v1/knowledge/cache/stats"));
        assertEquals(HttpMethod.DELETE, captured.get(1).method());
        assertTrue(captured.get(1).url().toString().endsWith("/api/v1/knowledge/cache"));
        assertEquals("cache-secret",
                captured.get(1).headers().getFirst(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN));
    }

    // ---------- 测试辅助 ----------

    private LlmConfig defaultConfig(String token) {
        LlmConfig config = new LlmConfig();
        config.getAgent().setBaseUrl("http://127.0.0.1:8001");
        config.getAgent().setInternalToken(token);
        return config;
    }

    private LlmClient createClient(ExchangeFunction exchange, String token) {
        WebClient webClient = WebClient.builder().exchangeFunction(exchange).build();
        return new LlmClient(defaultConfig(token), webClient, Schedulers.immediate());
    }

    private ClientResponse sseResponse(HttpStatus status, String sseBody) {
        DataBuffer buffer = DefaultDataBufferFactory.sharedInstance.wrap(sseBody.getBytes(StandardCharsets.UTF_8));
        return ClientResponse.create(status)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
                .body(Flux.just(buffer))
                .build();
    }

    private String extractRequestBody(ClientRequest request) {
        MockClientHttpRequest mockRequest = new MockClientHttpRequest(request.method(), request.url());
        BodyInserter.Context context = new BodyInserter.Context() {
            @Override
            public List<HttpMessageWriter<?>> messageWriters() {
                return ExchangeStrategies.withDefaults().messageWriters();
            }

            @Override
            public Optional<org.springframework.http.server.reactive.ServerHttpRequest> serverRequest() {
                return Optional.empty();
            }

            @Override
            public Map<String, Object> hints() {
                return Collections.emptyMap();
            }
        };
        request.body().insert(mockRequest, context).block();
        return mockRequest.getBodyAsString().block();
    }

    /** 记录 SseEmitter 发出的所有事件帧与完成状态，避免依赖真实 Servlet 容器。 */
    private static class RecordingSseEmitter extends SseEmitter {
        private final List<String> sentFrames;
        private final AtomicBoolean completed;

        RecordingSseEmitter(long timeout, List<String> sentFrames, AtomicBoolean completed) {
            super(timeout);
            this.sentFrames = sentFrames;
            this.completed = completed;
        }

        @Override
        public void send(SseEventBuilder builder) {
            StringBuilder sb = new StringBuilder();
            for (DataWithMediaType part : builder.build()) {
                sb.append(part.getData());
            }
            sentFrames.add(sb.toString());
        }

        @Override
        public synchronized void complete() {
            completed.set(true);
            super.complete();
        }
    }
}

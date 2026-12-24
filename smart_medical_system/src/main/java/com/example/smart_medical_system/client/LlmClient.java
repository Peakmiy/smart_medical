package com.example.smart_medical_system.client;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.InternalAiAuthInterceptor;
import com.example.smart_medical_system.config.LlmConfig;
import com.example.smart_medical_system.entity.Department;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.Disposable;
import reactor.core.Exceptions;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

@Slf4j
@Component
public class LlmClient {

    private static final ParameterizedTypeReference<ServerSentEvent<String>> SSE_TYPE =
            new ParameterizedTypeReference<>() {};
    private static final MediaType TEXT_PLAIN_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);

    private final LlmConfig config;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WebClient webClient;
    private final Scheduler deliveryScheduler;

    @Autowired
    public LlmClient(LlmConfig config) {
        this(config, buildWebClient(config), Schedulers.boundedElastic());
    }

    /** 供单元测试注入自定义 WebClient 与调度器。 */
    LlmClient(LlmConfig config, WebClient webClient, Scheduler deliveryScheduler) {
        this.config = config;
        this.webClient = webClient;
        this.deliveryScheduler = deliveryScheduler;
    }

    private static WebClient buildWebClient(LlmConfig config) {
        LlmConfig.Agent agent = config != null && config.getAgent() != null
                ? config.getAgent()
                : new LlmConfig.Agent();
        int connectTimeoutMs = Math.max(agent.getConnectTimeoutMs(), 1000);
        long readTimeoutMs = Math.max(agent.getReadTimeoutMs(), 5000L);

        ConnectionProvider provider = ConnectionProvider.builder("ai-agent-pool")
                .maxConnections(200)
                .pendingAcquireTimeout(Duration.ofSeconds(10))
                .maxIdleTime(Duration.ofSeconds(60))
                .build();

        HttpClient httpClient = HttpClient.create(provider)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                .responseTimeout(Duration.ofMillis(readTimeoutMs))
                .doOnConnected(conn -> conn.addHandlerLast(
                        new ReadTimeoutHandler(readTimeoutMs, TimeUnit.MILLISECONDS)));

        ExchangeStrategies strategies = ExchangeStrategies.builder()
                .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
                .build();

        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .exchangeStrategies(strategies)
                .build();
    }

    /** 上游导诊 Agent 的结构化 SSE 事件。 */
    public enum EventType {
        DELTA,
        STATUS,
        SOURCES,
        META,
        ERROR,
        DONE
    }

    /** 同步导诊结果（包含正文及可选 RAG 参考依据 JSON 数组）。 */
    public static final class ChatResult {
        private final String content;
        private final String sourcesJson;

        public ChatResult(String content, String sourcesJson) {
            this.content = content;
            this.sourcesJson = sourcesJson;
        }

        public String content() {
            return content;
        }

        public String sourcesJson() {
            return sourcesJson;
        }
    }

    public record AgentStreamEvent(EventType type, String content) {
        public static AgentStreamEvent delta(String text) {
            return new AgentStreamEvent(EventType.DELTA, text);
        }

        public static AgentStreamEvent status(String status) {
            return new AgentStreamEvent(EventType.STATUS, status);
        }

        public static AgentStreamEvent sources(String sourcesArrayJson) {
            return new AgentStreamEvent(EventType.SOURCES, sourcesArrayJson);
        }

        public static AgentStreamEvent meta(String metaJson) {
            return new AgentStreamEvent(EventType.META, metaJson);
        }

        public static AgentStreamEvent error(String message) {
            return new AgentStreamEvent(EventType.ERROR, message);
        }

        public static AgentStreamEvent done() {
            return new AgentStreamEvent(EventType.DONE, "[COMPLETE]");
        }
    }

    private static class AgentHttpException extends RuntimeException {
        private final int statusCode;

        AgentHttpException(int statusCode, String body) {
            super("AI 导诊服务异常(" + statusCode + "): " + body);
            this.statusCode = statusCode;
        }

        int getStatusCode() {
            return statusCode;
        }
    }

    // ---------- 同步非流式接口（POST /api/ai/triage） ----------

    /** 非流式：调用导诊 agent，返回完整文本（用于 POST /api/ai/triage）。 */
    public String chat(String symptoms, String threadId) {
        return chat(symptoms, threadId, Collections.emptyList());
    }

    /** 非流式（含本院科室目录）：调用导诊 agent，返回完整文本。 */
    public String chat(String symptoms, String threadId, List<Department> departments) {
        return chat(symptoms, threadId, departments, null);
    }

    /** 非流式（含本院科室目录与当前登录患者 ID）：调用导诊 agent，返回完整文本。 */
    public String chat(String symptoms, String threadId, List<Department> departments, Long patientId) {
        return chat(symptoms, threadId, departments, patientId, null);
    }

    /** 非流式（含本院科室目录、当前登录患者 ID 与姓名）：调用导诊 agent，返回完整文本。 */
    public String chat(String symptoms, String threadId, List<Department> departments,
                       Long patientId, String patientName) {
        return chatWithSources(symptoms, threadId, departments, patientId, patientName).content();
    }

    /** 非流式（含本院科室目录、当前登录患者 ID、姓名及 RAG 参考依据）。 */
    public ChatResult chatWithSources(String symptoms, String threadId, List<Department> departments,
                                      Long patientId, String patientName) {
        long readTimeoutMs = Math.max(config.getAgent().getReadTimeoutMs(), 5000L);
        StringBuilder full = new StringBuilder();
        AtomicReference<String> latestSources = new AtomicReference<>();
        try {
            streamAgent(symptoms, threadId, departments, patientId, patientName)
                    .takeUntil(event -> event.type() == EventType.DONE || event.type() == EventType.ERROR)
                    .doOnNext(event -> {
                        if (event.type() == EventType.DELTA) {
                            full.append(event.content());
                        } else if (event.type() == EventType.SOURCES) {
                            latestSources.set(event.content());
                        } else if (event.type() == EventType.ERROR) {
                            throw new BusinessException(ErrorCode.INTERNAL_ERROR, event.content());
                        }
                    })
                    .then()
                    .block(Duration.ofMillis(readTimeoutMs + 5000L));
            return new ChatResult(full.toString(), latestSources.get());
        } catch (Exception ex) {
            Throwable cause = Exceptions.unwrap(ex);
            if (cause instanceof BusinessException be) {
                throw be;
            }
            if (cause instanceof AgentHttpException ahe) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "AI 导诊服务异常(" + ahe.getStatusCode() + ")");
            }
            log.error("调用导诊 agent 失败: {}", cause.getMessage(), cause);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "无法连接 AI 导诊服务，请确认 smart_medical_agent 已启动");
        }
    }

    // ---------- 异步响应式流式透传（POST /api/ai/triage/stream） ----------

    /** 异步流式透传（仅回调完整正文，保持向后兼容）。 */
    public SseEmitter chatStream(String symptoms, String threadId, List<Department> departments,
                                 Long patientId, String patientName,
                                 Consumer<String> onCompleteContent) {
        BiConsumer<String, String> callback = onCompleteContent == null
                ? null
                : (content, sourcesJson) -> onCompleteContent.accept(content);
        return chatStreamWithSources(symptoms, threadId, departments, patientId, patientName, callback);
    }

    /**
     * 异步流式透传：通过 WebClient 非阻塞消费 Python Agent SSE 流并桥接到 SseEmitter，
     * 立即释放 Tomcat 工作线程；流正常完成后在非阻塞调度线程池执行 onCompleteWithSources 落库回调（含正文与 RAG 来源）；
     * 客户端断开或超时时第一时间取消上游 HTTP 请求。
     */
    public SseEmitter chatStreamWithSources(String symptoms, String threadId, List<Department> departments,
                                            Long patientId, String patientName,
                                            BiConsumer<String, String> onCompleteWithSources) {
        long sseTimeoutMs = Math.max(config.getAgent().getSseTimeoutMs(), 10000L);
        SseEmitter emitter = createSseEmitter(sseTimeoutMs);

        StringBuilder full = new StringBuilder();
        AtomicReference<String> latestSources = new AtomicReference<>();
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicBoolean failed = new AtomicBoolean(false);
        AtomicReference<Disposable> subscriptionRef = new AtomicReference<>();

        Runnable cancelUpstream = () -> {
            Disposable d = subscriptionRef.getAndSet(null);
            if (d != null && !d.isDisposed()) {
                d.dispose();
            }
        };

        emitter.onCompletion(() -> {
            finished.set(true);
            cancelUpstream.run();
        });

        emitter.onTimeout(() -> {
            if (finished.compareAndSet(false, true)) {
                failed.set(true);
                cancelUpstream.run();
                log.warn("AI 导诊 SSE 响应超时: threadId={}", threadId);
                sendErrorAndDoneSafely(emitter, "AI 导诊响应超时，请稍后重试。");
                completeSafely(emitter);
            } else {
                cancelUpstream.run();
            }
        });

        emitter.onError(ex -> {
            finished.set(true);
            failed.set(true);
            cancelUpstream.run();
            log.info("AI 导诊 SSE 客户端连接断开: threadId={}, err={}",
                    threadId, ex == null ? "" : ex.getMessage());
        });

        Disposable disposable = streamAgent(symptoms, threadId, departments, patientId, patientName)
                .publishOn(deliveryScheduler)
                .subscribe(
                        event -> handleStreamEvent(
                                event, threadId, emitter, full, latestSources, finished, failed, cancelUpstream, onCompleteWithSources
                        ),
                        err -> handleStreamError(err, threadId, emitter, finished, failed, cancelUpstream),
                        () -> finishStreamSuccess(emitter, full, latestSources, finished, failed, cancelUpstream, onCompleteWithSources)
                );

        subscriptionRef.set(disposable);
        if (finished.get()) {
            cancelUpstream.run();
        }
        return emitter;
    }

    /** 以非阻塞 Reactive Flux 消费 Python Agent 的 SSE 事件流。 */
    public Flux<AgentStreamEvent> streamAgent(String symptoms, String threadId, List<Department> departments,
                                              Long patientId, String patientName) {
        String endpoint = config.getAgent().getBaseUrl() + config.getAgent().getChatPath();
        Map<String, Object> body = buildChatPayload(symptoms, threadId, departments, patientId, patientName);

        return webClient.post()
                .uri(URI.create(endpoint))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .headers(this::applyInternalAuthHeader)
                .bodyValue(body)
                .retrieve()
                .onStatus(status -> status.value() != 200, resp -> resp.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(errBody -> {
                            int code = resp.statusCode().value();
                            log.error("导诊 agent 返回错误: HTTP {} - {}", code, errBody);
                            return Mono.error(new AgentHttpException(code, errBody));
                        }))
                .bodyToFlux(SSE_TYPE)
                .mapNotNull(this::toAgentEvent);
    }

    /** 通知 Python Agent 清理对应 threadId 的 SQLite 对话记忆（尽最大努力，失败不影响主流程）。 */
    public void deleteThread(String threadId) {
        if (threadId == null || threadId.isBlank()) {
            return;
        }
        try {
            URI uri = UriComponentsBuilder.fromUriString(config.getAgent().getBaseUrl() + "/api/v1/chat/messages")
                    .queryParam("thread_id", threadId)
                    .build()
                    .encode(StandardCharsets.UTF_8)
                    .toUri();

            webClient.delete()
                    .uri(uri)
                    .headers(this::applyInternalAuthHeader)
                    .exchangeToMono(resp -> {
                        int code = resp.statusCode().value();
                        if (code >= 400) {
                            log.warn("清理导诊 Agent 记忆返回非 2xx: threadId={}, HTTP {}", threadId, code);
                        }
                        return resp.releaseBody();
                    })
                    .timeout(Duration.ofSeconds(5))
                    .block();
        } catch (Exception e) {
            log.warn("清理导诊 Agent 记忆失败（已忽略）: threadId={}, err={}", threadId, e.getMessage());
        }
    }

    // ---------- RAG 医疗知识库管理内部接口调用 ----------

    @SuppressWarnings("unchecked")
    public Map<String, Object> getKnowledgeStats() {
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/stats";
        return executeKnowledgeRequest(
                webClient.get()
                        .uri(URI.create(url))
                        .headers(this::applyInternalAuthHeader),
                Duration.ofSeconds(10),
                Map.class
        );
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getTriageCacheStats() {
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/cache/stats";
        return executeKnowledgeRequest(
                webClient.get()
                        .uri(URI.create(url))
                        .headers(this::applyInternalAuthHeader),
                Duration.ofSeconds(10),
                Map.class
        );
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> clearTriageCache() {
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/cache";
        return executeKnowledgeRequest(
                webClient.delete()
                        .uri(URI.create(url))
                        .headers(this::applyInternalAuthHeader),
                Duration.ofSeconds(15),
                Map.class
        );
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> upsertKnowledgeDocument(Long docId, String title, String category,
                                                       String content, String source) {
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/upsert";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("doc_id", docId);
        body.put("title", title);
        body.put("category", category);
        body.put("content", content);
        if (source != null && !source.isBlank()) {
            body.put("source", source.trim());
        }
        return executeKnowledgeRequest(
                webClient.post()
                        .uri(URI.create(url))
                        .contentType(MediaType.APPLICATION_JSON)
                        .headers(this::applyInternalAuthHeader)
                        .bodyValue(body),
                Duration.ofSeconds(60),
                Map.class
        );
    }

    public void deleteKnowledgeDocument(Long docId) {
        if (docId == null) {
            return;
        }
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/documents/" + docId;
        executeKnowledgeRequest(
                webClient.delete()
                        .uri(URI.create(url))
                        .headers(this::applyInternalAuthHeader),
                Duration.ofSeconds(15),
                Map.class
        );
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> rebuildKnowledgeIndex(List<Map<String, Object>> documents) {
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/rebuild";
        Map<String, Object> body = Map.of("documents", documents == null ? Collections.emptyList() : documents);
        return executeKnowledgeRequest(
                webClient.post()
                        .uri(URI.create(url))
                        .contentType(MediaType.APPLICATION_JSON)
                        .headers(this::applyInternalAuthHeader)
                        .bodyValue(body),
                Duration.ofSeconds(180),
                Map.class
        );
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> searchKnowledgeTest(String query, String category, int topK, double minScore) {
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/search";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        if (category != null && !category.isBlank()) {
            body.put("category", category.trim());
        }
        body.put("top_k", topK);
        body.put("min_score", minScore);
        return executeKnowledgeRequest(
                webClient.post()
                        .uri(URI.create(url))
                        .contentType(MediaType.APPLICATION_JSON)
                        .headers(this::applyInternalAuthHeader)
                        .bodyValue(body),
                Duration.ofSeconds(30),
                Map.class
        );
    }

    @SuppressWarnings("unchecked")
    public String parseKnowledgePdf(String filename, byte[] pdfBytes) {
        String url = config.getAgent().getBaseUrl() + "/api/v1/knowledge/parse-pdf";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("filename", filename);
        body.put("content_base64", Base64.getEncoder().encodeToString(pdfBytes));
        Map<String, Object> resp = executeKnowledgeRequest(
                webClient.post()
                        .uri(URI.create(url))
                        .contentType(MediaType.APPLICATION_JSON)
                        .headers(this::applyInternalAuthHeader)
                        .bodyValue(body),
                Duration.ofSeconds(45),
                Map.class
        );
        Object content = resp != null ? resp.get("content") : null;
        if (content == null || content.toString().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "PDF 文件中未提取到有效文本内容");
        }
        return content.toString();
    }

    private <T> T executeKnowledgeRequest(WebClient.RequestHeadersSpec<?> spec,
                                          Duration timeout,
                                          Class<T> responseType) {
        try {
            return spec.retrieve()
                    .onStatus(status -> !status.is2xxSuccessful(), resp -> resp.bodyToMono(String.class)
                            .defaultIfEmpty("")
                            .flatMap(errBody -> Mono.error(new AgentHttpException(resp.statusCode().value(), errBody))))
                    .bodyToMono(responseType)
                    .timeout(timeout)
                    .block();
        } catch (Exception ex) {
            Throwable cause = Exceptions.unwrap(ex);
            if (cause instanceof BusinessException be) {
                throw be;
            }
            if (cause instanceof AgentHttpException ahe) {
                String detail = extractFastApiDetail(ahe.getMessage());
                ErrorCode code = ahe.getStatusCode() == 400 ? ErrorCode.BAD_REQUEST : ErrorCode.INTERNAL_ERROR;
                throw new BusinessException(code, detail);
            }
            log.error("调用 RAG 知识库服务失败: {}", cause.getMessage(), cause);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "无法连接 AI 知识库服务，请确认 smart_medical_agent 已启动");
        }
    }

    private String extractFastApiDetail(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return "知识库服务处理失败";
        }
        int jsonStart = rawMessage.indexOf('{');
        if (jsonStart >= 0) {
            try {
                JsonNode node = objectMapper.readTree(rawMessage.substring(jsonStart));
                if (node.isObject() && node.has("detail") && node.get("detail").isTextual()) {
                    return node.get("detail").asText();
                }
            } catch (Exception ignored) {
            }
        }
        return rawMessage;
    }

    // ---------- 内部辅助 ----------

    protected SseEmitter createSseEmitter(long timeoutMs) {
        return new SseEmitter(timeoutMs);
    }

    private void handleStreamEvent(AgentStreamEvent event,
                                   String threadId,
                                   SseEmitter emitter,
                                   StringBuilder full,
                                   AtomicReference<String> latestSources,
                                   AtomicBoolean finished,
                                   AtomicBoolean failed,
                                   Runnable cancelUpstream,
                                   BiConsumer<String, String> onCompleteWithSources) {
        if (finished.get()) {
            cancelUpstream.run();
            return;
        }
        try {
            switch (event.type()) {
                case DELTA -> {
                    full.append(event.content());
                    String jsonFrame = objectMapper.writeValueAsString(Map.of("delta", event.content()));
                    emitter.send(SseEmitter.event().data(jsonFrame, TEXT_PLAIN_UTF8));
                }
                case STATUS -> {
                    String jsonFrame = objectMapper.writeValueAsString(Map.of("status", event.content()));
                    emitter.send(SseEmitter.event().name("status").data(jsonFrame, TEXT_PLAIN_UTF8));
                }
                case SOURCES -> {
                    latestSources.set(event.content());
                    String jsonFrame = "{\"sources\":" + event.content() + "}";
                    emitter.send(SseEmitter.event().name("sources").data(jsonFrame, TEXT_PLAIN_UTF8));
                }
                case META -> emitter.send(SseEmitter.event().name("meta").data(event.content(), TEXT_PLAIN_UTF8));
                case ERROR -> {
                    if (finished.compareAndSet(false, true)) {
                        failed.set(true);
                        cancelUpstream.run();
                        log.warn("导诊 agent 返回业务错误事件: threadId={}, msg={}", threadId, event.content());
                        sendErrorAndDoneSafely(emitter, event.content());
                        completeSafely(emitter);
                    }
                }
                case DONE -> finishStreamSuccess(emitter, full, latestSources, finished, failed, cancelUpstream, onCompleteWithSources);
            }
        } catch (Exception ex) {
            // 客户端断开连接时写出失败，立即中止上游流并不落库
            if (finished.compareAndSet(false, true)) {
                failed.set(true);
                cancelUpstream.run();
                log.info("AI 导诊 SSE 写出失败（客户端可能已断开）: threadId={}, err={}", threadId, ex.getMessage());
                completeSafely(emitter);
            }
        }
    }

    private void handleStreamError(Throwable err,
                                   String threadId,
                                   SseEmitter emitter,
                                   AtomicBoolean finished,
                                   AtomicBoolean failed,
                                   Runnable cancelUpstream) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        failed.set(true);
        cancelUpstream.run();
        Throwable cause = Exceptions.unwrap(err);
        String userMessage;
        if (cause instanceof AgentHttpException) {
            userMessage = "AI 导诊服务暂不可用，请稍后重试。";
        } else {
            log.error("调用导诊 agent 失败: threadId={}, err={}", threadId, cause.getMessage(), cause);
            userMessage = "AI 导诊服务连接失败，请确认 smart_medical_agent 已启动。";
        }
        sendErrorAndDoneSafely(emitter, userMessage);
        completeSafely(emitter);
    }

    private void finishStreamSuccess(SseEmitter emitter,
                                     StringBuilder full,
                                     AtomicReference<String> latestSources,
                                     AtomicBoolean finished,
                                     AtomicBoolean failed,
                                     Runnable cancelUpstream,
                                     BiConsumer<String, String> onCompleteWithSources) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        cancelUpstream.run();
        sendDoneSafely(emitter);
        completeSafely(emitter);
        if (!failed.get() && onCompleteWithSources != null) {
            String content = full.toString();
            if (!content.isBlank()) {
                try {
                    onCompleteWithSources.accept(content, latestSources.get());
                } catch (Exception ex) {
                    log.error("AI 导诊流式结果异步落库失败: {}", ex.getMessage(), ex);
                }
            }
        }
    }

    private void sendErrorAndDoneSafely(SseEmitter emitter, String errMsg) {
        try {
            String jsonFrame = objectMapper.writeValueAsString(Map.of("error", errMsg));
            emitter.send(SseEmitter.event().name("error").data(jsonFrame, TEXT_PLAIN_UTF8));
        } catch (Exception ignored) {
            // 客户端已断开时忽略
        }
        sendDoneSafely(emitter);
    }

    private void sendDoneSafely(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name("done").data("[COMPLETE]", TEXT_PLAIN_UTF8));
        } catch (Exception ignored) {
            // 客户端已断开时忽略
        }
    }

    private void completeSafely(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // 已完成或连接已关闭时忽略
        }
    }

    private Map<String, Object> buildChatPayload(String symptoms, String threadId, List<Department> departments,
                                                 Long patientId, String patientName) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", symptoms);
        body.put("thread_id", threadId);
        if (patientId != null) {
            body.put("patient_id", patientId);
        }
        if (patientName != null && !patientName.isBlank()) {
            body.put("patient_name", patientName.trim());
        }
        if (departments != null && !departments.isEmpty()) {
            List<Map<String, String>> deptPayload = new ArrayList<>(departments.size());
            for (Department d : departments) {
                if (d == null || d.getName() == null || d.getName().isBlank()) {
                    continue;
                }
                Map<String, String> item = new LinkedHashMap<>();
                item.put("name", d.getName().trim());
                item.put("description", d.getDescription() == null ? "" : d.getDescription().trim());
                deptPayload.add(item);
            }
            body.put("departments", deptPayload);
        }
        return body;
    }

    private AgentStreamEvent toAgentEvent(ServerSentEvent<String> sse) {
        if (sse == null) {
            return null;
        }
        String eventName = sse.event() == null ? null : sse.event().trim();
        String raw = sse.data();
        if (raw == null) {
            return "done".equals(eventName) ? AgentStreamEvent.done() : null;
        }
        if ("done".equals(eventName) || "[COMPLETE]".equals(raw.trim())) {
            return AgentStreamEvent.done();
        }
        if ("status".equals(eventName)) {
            String statusMsg = extractStatus(raw);
            return statusMsg.isEmpty() ? null : AgentStreamEvent.status(statusMsg);
        }
        if ("sources".equals(eventName)) {
            String sourcesJson = extractSourcesJson(raw);
            return sourcesJson == null ? null : AgentStreamEvent.sources(sourcesJson);
        }
        if ("meta".equals(eventName)) {
            String metaJson = extractMetaJson(raw);
            return metaJson == null ? null : AgentStreamEvent.meta(metaJson);
        }
        if ("error".equals(eventName)) {
            return AgentStreamEvent.error(extractError(raw));
        }
        String delta = extractDelta(raw);
        return delta.isEmpty() ? null : AgentStreamEvent.delta(delta);
    }

    private void applyInternalAuthHeader(HttpHeaders headers) {
        String token = config.getAgent() != null ? config.getAgent().getInternalToken() : null;
        if (token != null && !token.isBlank()) {
            headers.set(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN, token.trim());
        }
    }

    private String extractStatus(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                JsonNode node = objectMapper.readTree(trimmed);
                if (node.isObject() && node.has("status") && node.get("status").isTextual()) {
                    return node.get("status").asText().trim();
                }
            } catch (Exception ignored) {
            }
        }
        return trimmed;
    }

    private String extractSourcesJson(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(trimmed);
            if (node.isObject() && node.has("sources") && node.get("sources").isArray()) {
                return objectMapper.writeValueAsString(node.get("sources"));
            }
            if (node.isArray()) {
                return objectMapper.writeValueAsString(node);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String extractMetaJson(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(trimmed);
            if (node.isObject()) {
                return objectMapper.writeValueAsString(node);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String extractError(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                JsonNode node = objectMapper.readTree(trimmed);
                if (node.isObject() && node.has("error") && node.get("error").isTextual()) {
                    return node.get("error").asText();
                }
            } catch (Exception ignored) {
            }
        }
        return trimmed.isEmpty() ? "AI 导诊服务处理失败，请稍后重试。" : trimmed;
    }

    private String extractDelta(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                JsonNode node = objectMapper.readTree(trimmed);
                if (node.isObject()) {
                    if (node.has("delta") && node.get("delta").isTextual()) {
                        return node.get("delta").asText();
                    }
                    // 忽略不含 delta 字段的控制/元信息 JSON 帧，避免原始 JSON 泄露到医嘱正文
                    return "";
                }
            } catch (Exception ignored) {
                // 非 JSON 帧，按纯文本向下兼容
            }
        }
        return raw;
    }
}

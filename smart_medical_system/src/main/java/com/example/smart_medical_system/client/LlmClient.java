package com.example.smart_medical_system.client;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.InternalAiAuthInterceptor;
import com.example.smart_medical_system.config.LlmConfig;
import com.example.smart_medical_system.entity.Department;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@Slf4j
@Component
public class LlmClient {

    private final LlmConfig config;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public LlmClient(LlmConfig config) {
        this.config = config;
    }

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
        return consumeAgent(symptoms, threadId, departments, patientId, patientName, null, null, null);
    }

    /** 流式：调用导诊 agent，向 response 透传 JSON SSE，并返回完整文本（用于落库）。 */
    public String chatStream(String symptoms, String threadId, HttpServletResponse response) {
        return chatStream(symptoms, threadId, Collections.emptyList(), response);
    }

    /** 客户端主动断开 SSE 连接时的内部异常，避免二次写出 */
    private static class SseClientDisconnectedException extends RuntimeException {
        SseClientDisconnectedException(Throwable cause) {
            super("SSE 客户端已断开连接", cause);
        }
    }

    /** 通知 Python Agent 清理对应 threadId 的 SQLite 对话记忆（尽最大努力，失败不影响主流程） */
    public void deleteThread(String threadId) {
        if (threadId == null || threadId.isBlank()) return;
        HttpURLConnection conn = null;
        try {
            String baseUrl = config.getAgent().getBaseUrl();
            String encoded = URLEncoder.encode(threadId, StandardCharsets.UTF_8);
            URL url = new URL(baseUrl + "/api/v1/chat/messages?thread_id=" + encoded);
            conn = openConnection(url);
            conn.setRequestMethod("DELETE");
            applyInternalAuthHeader(conn);
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(5000);
            int code = conn.getResponseCode();
            if (code >= 400) {
                log.warn("清理导诊 Agent 记忆返回非 2xx: threadId={}, HTTP {}", threadId, code);
            }
        } catch (Exception e) {
            log.warn("清理导诊 Agent 记忆失败（已忽略）: threadId={}, err={}", threadId, e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 流式（含本院科室目录）：调用导诊 agent，向 response 透传 JSON SSE，并返回完整文本（用于落库）。 */
    public String chatStream(String symptoms, String threadId, List<Department> departments,
                             HttpServletResponse response) {
        return chatStream(symptoms, threadId, departments, null, response);
    }

    /** 流式（含本院科室目录与当前登录患者 ID）：调用导诊 agent，向 response 透传 JSON SSE（含 status/error），并返回完整文本（用于落库）。 */
    public String chatStream(String symptoms, String threadId, List<Department> departments, Long patientId,
                             HttpServletResponse response) {
        return chatStream(symptoms, threadId, departments, patientId, null, response);
    }

    /** 流式（含本院科室目录、当前登录患者 ID 与姓名）：调用导诊 agent，向 response 透传 JSON SSE（含 status/error），并返回完整文本（用于落库）。 */
    public String chatStream(String symptoms, String threadId, List<Department> departments,
                             Long patientId, String patientName, HttpServletResponse response) {
        prepareSseResponse(response);
        PrintWriter writer;
        try {
            writer = response.getWriter();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "AI 响应初始化失败");
        }
        Consumer<String> onData = (chunk) -> {
            try {
                String jsonFrame = objectMapper.writeValueAsString(Map.of("delta", chunk));
                writer.write("data: " + jsonFrame + "\n\n");
                writer.flush();
                response.flushBuffer();
            } catch (IOException ex) {
                throw new SseClientDisconnectedException(ex);
            }
        };
        Consumer<String> onStatus = (statusMsg) -> {
            try {
                String jsonFrame = objectMapper.writeValueAsString(Map.of("status", statusMsg));
                writer.write("event: status\ndata: " + jsonFrame + "\n\n");
                writer.flush();
                response.flushBuffer();
            } catch (IOException ex) {
                throw new SseClientDisconnectedException(ex);
            }
        };
        Consumer<String> onError = (errMsg) -> {
            try {
                String jsonFrame = objectMapper.writeValueAsString(Map.of("error", errMsg));
                writer.write("event: error\ndata: " + jsonFrame + "\n\n");
                writer.flush();
                response.flushBuffer();
            } catch (IOException ex) {
                throw new SseClientDisconnectedException(ex);
            }
        };
        String full;
        try {
            full = consumeAgent(symptoms, threadId, departments, patientId, patientName, onData, onStatus, onError);
        } catch (SseClientDisconnectedException dc) {
            log.info("AI 导诊 SSE 客户端已断开连接: threadId={}", threadId);
            return "";
        } catch (BusinessException be) {
            // 已通过 event: error 通知前端，返回空串避免将错误文案当作医嘱落库
            log.warn("导诊 agent 业务异常: {}", be.getMessage());
            writeSseDoneSafely(writer);
            return "";
        }
        writeSseDoneSafely(writer);
        return full;
    }

    private void writeSseDoneSafely(PrintWriter writer) {
        try {
            writer.write("event: done\ndata: [COMPLETE]\n\n");
            writer.flush();
        } catch (Exception ignored) {
            // 客户端已断开时忽略
        }
    }

    /**
     * 统一调用 Python 导诊 agent（smart_medical_agent）的流式接口。
     * 解析其 JSON SSE 帧（data: {"delta": "..."} / event: status / event: error / [COMPLETE]），
     * 完整保留换行与空格，逐块通过 onData 回调返回，并汇总完整文本。
     */
    private String consumeAgent(String symptoms, String threadId, List<Department> departments,
                                Long patientId, String patientName,
                                Consumer<String> onData, Consumer<String> onStatus, Consumer<String> onError) {
        String endpoint = config.getAgent().getBaseUrl() + config.getAgent().getChatPath();
        StringBuilder full = new StringBuilder();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(endpoint);
            conn = openConnection(url);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            applyInternalAuthHeader(conn);
            conn.setDoOutput(true);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(120000);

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
                    if (d == null || d.getName() == null || d.getName().isBlank()) continue;
                    Map<String, String> item = new LinkedHashMap<>();
                    item.put("name", d.getName().trim());
                    item.put("description", d.getDescription() == null ? "" : d.getDescription().trim());
                    deptPayload.add(item);
                }
                body.put("departments", deptPayload);
            }
            try (OutputStream os = conn.getOutputStream()) {
                os.write(objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            if (code != 200) {
                String err = readStream(conn.getErrorStream());
                log.error("导诊 agent 返回错误: HTTP {} - {}", code, err);
                if (onError != null) {
                    onError.accept("AI 导诊服务暂不可用，请稍后重试。");
                }
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "AI 导诊服务异常(" + code + ")");
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                String currentEvent = null;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank()) {
                        currentEvent = null;
                        continue;
                    }
                    if (line.startsWith("event:")) {
                        currentEvent = line.substring(6).trim();
                        continue;
                    }
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    String raw = line.startsWith("data: ") ? line.substring(6) : line.substring(5);
                    if ("[COMPLETE]".equals(raw.trim())) {
                        continue;
                    }
                    if ("status".equals(currentEvent)) {
                        String statusMsg = extractStatus(raw);
                        if (onStatus != null && !statusMsg.isEmpty()) {
                            onStatus.accept(statusMsg);
                        }
                        continue;
                    }
                    if ("error".equals(currentEvent)) {
                        String errMsg = extractError(raw);
                        if (onError != null) {
                            onError.accept(errMsg);
                        }
                        throw new BusinessException(ErrorCode.INTERNAL_ERROR, errMsg);
                    }
                    String delta = extractDelta(raw);
                    if (delta.isEmpty()) {
                        continue;
                    }
                    full.append(delta);
                    if (onData != null) {
                        onData.accept(delta);
                    }
                }
            }
            return full.toString();
        } catch (SseClientDisconnectedException | BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用导诊 agent 失败: {}", e.getMessage(), e);
            if (onError != null) {
                onError.accept("AI 导诊服务连接失败，请确认 smart_medical_agent 已启动。");
            }
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "无法连接 AI 导诊服务，请确认 smart_medical_agent 已启动");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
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

    private void prepareSseResponse(HttpServletResponse response) {
        response.setContentType("text/event-stream");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("Connection", "keep-alive");
    }

    protected HttpURLConnection openConnection(URL url) throws IOException {
        return (HttpURLConnection) url.openConnection();
    }

    private void applyInternalAuthHeader(HttpURLConnection conn) {
        String token = config.getAgent() != null ? config.getAgent().getInternalToken() : null;
        if (token != null && !token.isBlank()) {
            conn.setRequestProperty(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN, token.trim());
        }
    }

    private String readStream(InputStream stream) {
        if (stream == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        } catch (Exception e) {
            log.warn("读取错误响应流失败: {}", e.getMessage());
        }
        return sb.toString();
    }
}

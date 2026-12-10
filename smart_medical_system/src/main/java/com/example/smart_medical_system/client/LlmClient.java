package com.example.smart_medical_system.client;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.LlmConfig;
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
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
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
        return consumeAgent(symptoms, threadId, null);
    }

    /** 流式：调用导诊 agent，向 response 透传 SSE，并返回完整文本（用于落库）。 */
    public String chatStream(String symptoms, String threadId, HttpServletResponse response) {
        prepareSseResponse(response);
        PrintWriter writer;
        try {
            writer = response.getWriter();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "AI 响应初始化失败");
        }
        Consumer<String> onData = (chunk) -> {
            try {
                writer.write("data: " + chunk + "\n\n");
                writer.flush();
                response.flushBuffer();
            } catch (IOException ex) {
                throw new RuntimeException("SSE 写出失败", ex);
            }
        };
        String full;
        try {
            full = consumeAgent(symptoms, threadId, onData);
        } catch (BusinessException be) {
            // 已在 SSE 中向用户返回友好提示，响应已提交，不再抛出异常
            log.warn("导诊 agent 业务异常: {}", be.getMessage());
            return "";
        }
        // 统一的结束帧（与前端 AiTriage.vue 的解析器对齐）
        writer.write("event: done\ndata: [COMPLETE]\n\n");
        writer.flush();
        return full;
    }

    /**
     * 统一调用 Python 导诊 agent（smart_medical_agent）的流式接口。
     * 解析其 SSE（data: 文本块；结尾 data: [COMPLETE]），逐块通过 onData 回调返回，并汇总完整文本。
     */
    private String consumeAgent(String symptoms, String threadId, Consumer<String> onData) {
        String endpoint = config.getAgent().getBaseUrl() + config.getAgent().getChatPath();
        StringBuilder full = new StringBuilder();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(endpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setDoOutput(true);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(120000);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("message", symptoms);
            body.put("thread_id", threadId);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            if (code != 200) {
                String err = readStream(conn.getErrorStream());
                log.error("导诊 agent 返回错误: HTTP {} - {}", code, err);
                if (onData != null) {
                    onData.accept("AI 导诊服务暂不可用，请稍后重试。");
                }
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "AI 导诊服务异常(" + code + ")");
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data: ")) {
                        continue; // 忽略 event: 行与空行
                    }
                    String data = line.substring(6).trim();
                    if ("[COMPLETE]".equals(data)) {
                        continue; // 结束标记，不计入正文
                    }
                    full.append(data);
                    if (onData != null) {
                        onData.accept(data);
                    }
                }
            }
            return full.toString();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用导诊 agent 失败: {}", e.getMessage(), e);
            if (onData != null) {
                onData.accept("AI 导诊服务连接失败，请确认 smart_medical_agent 已启动。");
            }
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "无法连接 AI 导诊服务，请确认 smart_medical_agent 已启动");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void prepareSseResponse(HttpServletResponse response) {
        response.setContentType("text/event-stream");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("Connection", "keep-alive");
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

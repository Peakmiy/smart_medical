package com.example.smart_medical_system.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import lombok.Data;

@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class LlmConfig {
    /** 直连大模型（备用，目前导诊已委托给 smart_medical_agent）。 */
    private Openai openai = new Openai();
    /** Python 导诊 agent（smart_medical_agent）的地址。 */
    private Agent agent = new Agent();

    @Data
    public static class Openai {
        private String apiKey;
        private String baseUrl;
        private Chat chat = new Chat();
    }

    @Data
    public static class Chat {
        private Options options = new Options();
    }

    @Data
    public static class Options {
        private String model;
    }

    @Data
    public static class Agent {
        private String baseUrl = "http://localhost:8001";
        private String chatPath = "/api/v1/chat/stream";
        /** Python Agent 回调 Java 内部查询接口时携带的共享密钥（X-Internal-Token）。 */
        private String internalToken = "smart-medical-internal-dev-token";
        /** 连接 Python Agent 的建连超时（毫秒）。 */
        private int connectTimeoutMs = 10000;
        /** 等待 Python Agent 响应头及单帧空闲读取的超时（毫秒）。 */
        private long readTimeoutMs = 120000L;
        /** SseEmitter 异步连接超时（毫秒），略大于 readTimeoutMs 以便优先透传上游错误帧。 */
        private long sseTimeoutMs = 130000L;
    }
}

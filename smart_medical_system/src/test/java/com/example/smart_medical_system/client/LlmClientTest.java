package com.example.smart_medical_system.client;

import com.example.smart_medical_system.config.InternalAiAuthInterceptor;
import com.example.smart_medical_system.config.LlmConfig;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmClientTest {

    @Test
    void chatAndDeleteThread_sendInternalTokenHeader() throws Exception {
        HttpURLConnection chatConn = mock(HttpURLConnection.class);
        HttpURLConnection deleteConn = mock(HttpURLConnection.class);

        ByteArrayOutputStream reqBody = new ByteArrayOutputStream();
        byte[] sseResp = "data: {\"delta\":\"建议挂消化内科\"}\n\nevent: done\ndata: [COMPLETE]\n\n"
                .getBytes(StandardCharsets.UTF_8);
        when(chatConn.getOutputStream()).thenReturn(reqBody);
        when(chatConn.getResponseCode()).thenReturn(200);
        when(chatConn.getInputStream()).thenReturn(new ByteArrayInputStream(sseResp));

        when(deleteConn.getResponseCode()).thenReturn(200);

        LlmConfig config = new LlmConfig();
        config.getAgent().setBaseUrl("http://127.0.0.1:8001");
        config.getAgent().setInternalToken("secret-bidirectional-token");

        LlmClient client = new LlmClient(config) {
            @Override
            protected HttpURLConnection openConnection(URL url) {
                return url.getPath().endsWith("/stream") ? chatConn : deleteConn;
            }
        };

        String reply = client.chat("胃胀反酸", "thread-1", List.of(), 9L);
        client.deleteThread("thread-1");

        assertEquals("建议挂消化内科", reply);
        verify(chatConn).setRequestProperty(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN, "secret-bidirectional-token");
        verify(deleteConn).setRequestProperty(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN, "secret-bidirectional-token");
    }
}

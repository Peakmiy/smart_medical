package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.client.LlmClient;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.dto.AiTriageRequest;
import com.example.smart_medical_system.entity.AiDiagnosis;
import com.example.smart_medical_system.entity.AiDiagnosisSession;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.AiDiagnosisMapper;
import com.example.smart_medical_system.mapper.AiDiagnosisSessionMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.DepartmentCacheService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiServiceImplTest {

    @Mock
    private AiDiagnosisMapper aiDiagnosisMapper;
    @Mock
    private AiDiagnosisSessionMapper aiDiagnosisSessionMapper;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private DepartmentCacheService departmentCacheService;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private LlmClient llmClient;

    @InjectMocks
    private AiServiceImpl aiService;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, AiDiagnosisSession.class);
        TableInfoHelper.initTableInfo(assistant, AiDiagnosis.class);
    }

    @Test
    void triage_passesAuthenticatedPatientNameToLlmClient() {
        AiDiagnosisSession session = new AiDiagnosisSession();
        session.setId(10L);
        session.setPatientId(42L);
        session.setThreadId("triage-42-abc");
        session.setMessageCount(0);

        Patient patient = new Patient();
        patient.setId(42L);
        patient.setName("  张小明  ");

        Department dept = new Department();
        dept.setId(1L);
        dept.setName("心血管内科");

        when(aiDiagnosisSessionMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(session);
        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(dept));
        when(patientMapper.selectById(42L)).thenReturn(patient);
        when(llmClient.chatWithSources("我是李小红，帮我看看李小红预约情况", "triage-42-abc", List.of(dept), 42L, "张小明"))
                .thenReturn(new LlmClient.ChatResult("当前登录账号为张小明，无法查询李小红的预约。", null));

        AiTriageRequest req = new AiTriageRequest();
        req.setSessionId(10L);
        req.setSymptoms("我是李小红，帮我看看李小红预约情况");

        Map<String, Object> result = aiService.triage(42L, req);

        assertEquals("当前登录账号为张小明，无法查询李小红的预约。", result.get("content"));
        verify(llmClient).chatWithSources("我是李小红，帮我看看李小红预约情况", "triage-42-abc", List.of(dept), 42L, "张小明");
    }

    @Test
    void triage_passesNullWhenPatientRealNameUnset() {
        AiDiagnosisSession session = new AiDiagnosisSession();
        session.setId(11L);
        session.setPatientId(43L);
        session.setThreadId("triage-43-def");
        session.setMessageCount(1);

        Patient patient = new Patient();
        patient.setId(43L);
        patient.setName("   ");

        when(aiDiagnosisSessionMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(session);
        when(departmentCacheService.getAllDepartments()).thenReturn(List.of());
        when(patientMapper.selectById(43L)).thenReturn(patient);
        when(llmClient.chatWithSources(eq("查我的预约"), eq("triage-43-def"), eq(List.of()), eq(43L), isNull()))
                .thenReturn(new LlmClient.ChatResult("已为您查询当前登录账号名下的预约记录。", null));

        AiTriageRequest req = new AiTriageRequest();
        req.setSessionId(11L);
        req.setSymptoms("查我的预约");

        aiService.triage(43L, req);

        verify(llmClient).chatWithSources(eq("查我的预约"), eq("triage-43-def"), eq(List.of()), eq(43L), isNull());
    }

    @Test
    @SuppressWarnings("unchecked")
    void triageStream_returnsEmitterAndSavesMessageOnCompletionCallback() {
        AiDiagnosisSession session = new AiDiagnosisSession();
        session.setId(20L);
        session.setPatientId(50L);
        session.setThreadId("triage-50-xyz");
        session.setMessageCount(0);

        Patient patient = new Patient();
        patient.setId(50L);
        patient.setName("王小红");

        Department dept = new Department();
        dept.setId(2L);
        dept.setName("呼吸内科");

        SseEmitter expectedEmitter = new SseEmitter(130000L);
        when(aiDiagnosisSessionMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(session);
        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(dept));
        when(patientMapper.selectById(50L)).thenReturn(patient);
        when(llmClient.chatStreamWithSources(eq("干咳两天"), eq("triage-50-xyz"), eq(List.of(dept)), eq(50L), eq("王小红"), any(BiConsumer.class)))
                .thenReturn(expectedEmitter);

        AiTriageRequest req = new AiTriageRequest();
        req.setSessionId(20L);
        req.setSymptoms("干咳两天");

        SseEmitter actualEmitter = aiService.triageStream(50L, req);
        assertSame(expectedEmitter, actualEmitter);

        // 触发流完成回调，确认正文与 RAG 参考依据同步异步落库
        ArgumentCaptor<BiConsumer<String, String>> callbackCaptor = ArgumentCaptor.forClass(BiConsumer.class);
        verify(llmClient).chatStreamWithSources(eq("干咳两天"), eq("triage-50-xyz"), eq(List.of(dept)), eq(50L), eq("王小红"), callbackCaptor.capture());
        String sourcesJson = "[{\"docId\":1,\"title\":\"呼吸内科分诊指南\",\"score\":0.88}]";
        callbackCaptor.getValue().accept("建议挂呼吸内科。", sourcesJson);

        ArgumentCaptor<AiDiagnosis> recordCaptor = ArgumentCaptor.forClass(AiDiagnosis.class);
        verify(aiDiagnosisMapper).insert(recordCaptor.capture());
        assertEquals("干咳两天", recordCaptor.getValue().getSymptomsInput());
        assertEquals("建议挂呼吸内科。", recordCaptor.getValue().getAiResponse());
        assertEquals(sourcesJson, recordCaptor.getValue().getSourcesJson());
        verify(aiDiagnosisSessionMapper).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void triageStream_throwsSynchronouslyWhenSessionNotFoundBeforeOpeningStream() {
        when(aiDiagnosisSessionMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        AiTriageRequest req = new AiTriageRequest();
        req.setSessionId(999L);
        req.setSymptoms("头痛");

        assertThrows(BusinessException.class, () -> aiService.triageStream(50L, req));
        verify(llmClient, never()).chatStreamWithSources(any(), any(), any(), any(), any(), any());
    }
}

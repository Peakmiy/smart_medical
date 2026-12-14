package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DepartmentCacheServiceImplTest {

    @Mock
    private DepartmentMapper departmentMapper;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private ObjectMapper objectMapper;
    private DepartmentCacheServiceImpl cacheService;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Department.class);
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        cacheService = new DepartmentCacheServiceImpl(departmentMapper, stringRedisTemplate, objectMapper);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
    }

    @Test
    void getAllDepartments_cacheHitSkipsDatabase() throws Exception {
        Department d1 = department(1L, "内科", 1);
        Department d2 = department(2L, "外科", 2);
        String json = objectMapper.writeValueAsString(List.of(d1, d2));

        when(valueOps.get(RedisContents.DEPARTMENT_ALL_KEY)).thenReturn(json);

        List<Department> result = cacheService.getAllDepartments();

        assertEquals(2, result.size());
        assertEquals("内科", result.get(0).getName());
        assertEquals("外科", result.get(1).getName());
        verify(departmentMapper, never()).selectList(any());
        verify(valueOps, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void getAllDepartments_cacheMissQueriesDbAndBackfillsCache() throws Exception {
        Department d1 = department(1L, "内科", 1);
        when(valueOps.get(RedisContents.DEPARTMENT_ALL_KEY)).thenReturn(null);
        when(departmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(d1));

        List<Department> result = cacheService.getAllDepartments();

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getId());

        ArgumentCaptor<String> valueCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOps).set(eq(RedisContents.DEPARTMENT_ALL_KEY), valueCaptor.capture(), ttlCaptor.capture());

        assertEquals(objectMapper.writeValueAsString(List.of(d1)), valueCaptor.getValue());
        long seconds = ttlCaptor.getValue().getSeconds();
        assertTrue(seconds >= 600 && seconds < 660, "TTL should be within [600, 660) seconds");
    }

    @Test
    void getAllDepartments_legacyDoubleSerializedJsonFallsBackToDbAndOverwrites() throws Exception {
        Department d1 = department(1L, "儿科", 3);
        // 模拟旧 RedisTemplate<String, Object> 写入的双重序列化 JSON 字符串
        String legacyDoubleSerialized = objectMapper.writeValueAsString(objectMapper.writeValueAsString(List.of(d1)));
        when(valueOps.get(RedisContents.DEPARTMENT_ALL_KEY)).thenReturn(legacyDoubleSerialized);
        when(departmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(d1));

        List<Department> result = cacheService.getAllDepartments();

        assertEquals(1, result.size());
        assertEquals("儿科", result.get(0).getName());
        verify(departmentMapper).selectList(any(LambdaQueryWrapper.class));
        verify(valueOps).set(eq(RedisContents.DEPARTMENT_ALL_KEY), eq(objectMapper.writeValueAsString(List.of(d1))), any(Duration.class));
    }

    @Test
    void getAllDepartments_degradesGracefullyWhenRedisThrows() {
        Department d1 = department(1L, "内科", 1);
        when(valueOps.get(RedisContents.DEPARTMENT_ALL_KEY)).thenThrow(new RuntimeException("Redis down"));
        when(departmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(d1));
        doThrow(new RuntimeException("Redis down")).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        List<Department> result = cacheService.getAllDepartments();

        assertEquals(1, result.size());
        assertEquals("内科", result.get(0).getName());
    }

    @Test
    @SuppressWarnings("unchecked")
    void evict_deletesCurrentAndLegacyKeys() {
        cacheService.evict();

        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(stringRedisTemplate).delete(captor.capture());
        assertEquals(
                Set.of(RedisContents.DEPARTMENT_ALL_KEY, "departments:all"),
                Set.copyOf(captor.getValue())
        );
    }

    @Test
    void evict_swallowsRedisException() {
        when(stringRedisTemplate.delete(anyCollection())).thenThrow(new RuntimeException("Redis down"));

        assertDoesNotThrow(() -> cacheService.evict());
    }

    private Department department(Long id, String name, int sortOrder) {
        Department d = new Department();
        d.setId(id);
        d.setName(name);
        d.setSortOrder(sortOrder);
        return d;
    }
}

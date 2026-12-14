package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 院内科室列表统一 Redis 缓存服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DepartmentCacheServiceImpl implements DepartmentCacheService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);
    private static final String LEGACY_DEPT_ALL_KEY = "departments:all";
    private static final TypeReference<List<Department>> DEPARTMENT_LIST_TYPE = new TypeReference<>() {};

    private final DepartmentMapper departmentMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public List<Department> getAllDepartments() {
        try {
            String json = stringRedisTemplate.opsForValue().get(RedisContents.DEPARTMENT_ALL_KEY);
            if (json != null && !json.isBlank()) {
                return objectMapper.readValue(json, DEPARTMENT_LIST_TYPE);
            }
        } catch (Exception e) {
            log.warn("读取科室 Redis 缓存失败，将降级查询数据库: {}", e.getMessage());
        }

        List<Department> all = departmentMapper.selectList(
                new LambdaQueryWrapper<Department>().orderByAsc(Department::getSortOrder));

        try {
            Duration ttlWithJitter = CACHE_TTL.plusSeconds(ThreadLocalRandom.current().nextInt(60));
            stringRedisTemplate.opsForValue().set(
                    RedisContents.DEPARTMENT_ALL_KEY,
                    objectMapper.writeValueAsString(all),
                    ttlWithJitter);
        } catch (Exception e) {
            log.warn("写入科室 Redis 缓存失败: {}", e.getMessage());
        }
        return all;
    }

    @Override
    public void evict() {
        try {
            stringRedisTemplate.delete(List.of(RedisContents.DEPARTMENT_ALL_KEY, LEGACY_DEPT_ALL_KEY));
        } catch (Exception e) {
            log.warn("清理科室 Redis 缓存失败: {}", e.getMessage());
        }
    }
}

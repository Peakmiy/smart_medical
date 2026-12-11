package com.example.smart_medical_system.service;

import com.example.smart_medical_system.entity.Department;

import java.util.List;

/**
 * 院内科室列表统一 Redis 缓存服务。
 * 供 PublicController、AiServiceImpl（导诊动态科室）、AiToolQueryServiceImpl 与 AdminServiceImpl（变更失效）共同使用。
 */
public interface DepartmentCacheService {

    /** 获取全部院内科室（优先读 Redis，未命中或 Redis 异常时回源数据库并回填缓存）。 */
    List<Department> getAllDepartments();

    /** 科室增删改后统一清理缓存（含历史遗留 key）。 */
    void evict();
}

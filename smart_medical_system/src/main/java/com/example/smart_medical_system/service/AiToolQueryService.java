package com.example.smart_medical_system.service;

import java.util.Map;

/**
 * 供 AI 导诊 Agent 工具调用的内部只读聚合查询服务。
 * 统一负责：参数校验、结果聚合与截断、敏感字段脱敏。
 */
public interface AiToolQueryService {

    /**
     * 查询实时号源：
     * - 未指定科室和医生时，返回按科室汇总的摘要（SUMMARY），避免把上百条明细全部塞给大模型；
     * - 指定科室或医生时，返回医生级排班明细（DETAIL，最多截断 20 条）。
     */
    Map<String, Object> queryScheduleAvailability(String dateStr,
                                                  String endDateStr,
                                                  String deptName,
                                                  String doctorName,
                                                  String period);

    /**
     * 查询医生专长与近期可预约概况（不含账号/密码等敏感字段，最多返回 10 名医生）。
     */
    Map<String, Object> searchDoctors(String deptName, String keyword, Integer limit);

    /**
     * 查询指定患者本人的预约记录（patientId 由登录态透传，禁止暴露敏感字段，最多截断 15 条）。
     */
    Map<String, Object> listPatientAppointments(Long patientId,
                                                String status,
                                                String dateStr,
                                                boolean upcomingOnly,
                                                Integer limit);
}

package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.service.AiToolQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供 Python 导诊 Agent 工具回调的内部只读查询接口。
 * 鉴权由 InternalAiAuthInterceptor 统一校验 X-Internal-Token。
 */
@RestController
@RequestMapping("/api/internal/ai")
@RequiredArgsConstructor
public class AiInternalController {

    private final AiToolQueryService aiToolQueryService;

    /** 实时号源查询（泛查返回科室汇总，指定科室/医生返回明细并截断） */
    @GetMapping("/schedules/availability")
    public Result<?> querySchedules(@RequestParam(required = false) String date,
                                    @RequestParam(required = false) String endDate,
                                    @RequestParam(required = false) String deptName,
                                    @RequestParam(required = false) String doctorName,
                                    @RequestParam(required = false) String period) {
        return Result.ok(aiToolQueryService.queryScheduleAvailability(
                date, endDate, deptName, doctorName, period));
    }

    /** 医生专长与未来 7 天可约概况查询 */
    @GetMapping("/doctors/search")
    public Result<?> searchDoctors(@RequestParam(required = false) String deptName,
                                   @RequestParam(required = false) String keyword,
                                   @RequestParam(required = false) Integer limit) {
        return Result.ok(aiToolQueryService.searchDoctors(deptName, keyword, limit));
    }

    /** 指定患者的个人预约记录查询（patientId 须来自服务端登录态透传） */
    @GetMapping("/patients/{patientId}/appointments")
    public Result<?> listPatientAppointments(@PathVariable Long patientId,
                                             @RequestParam(required = false) String status,
                                             @RequestParam(required = false) String date,
                                             @RequestParam(defaultValue = "false") boolean upcomingOnly,
                                             @RequestParam(required = false) Integer limit) {
        return Result.ok(aiToolQueryService.listPatientAppointments(
                patientId, status, date, upcomingOnly, limit));
    }
}

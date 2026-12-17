package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.DoctorService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class PublicController {
    private final DepartmentCacheService departmentCacheService;
    private final ScheduleCacheService scheduleCacheService;
    private final DoctorService doctorService;

    @GetMapping("/api/departments")
    public Result<?> listDepartments(@RequestParam(required = false) String keyword) {
        List<Department> all = departmentCacheService.getAllDepartments();

        // 有关键词时在内存中按名称模糊过滤
        if (keyword != null && !keyword.trim().isEmpty()) {
            String k = keyword.trim();
            List<Department> filtered = all.stream()
                    .filter(d -> d.getName() != null && d.getName().contains(k))
                    .toList();
            if (filtered.isEmpty()) {
                return Result.notFound("未找到相应科室");
            }
            return Result.ok(filtered);
        }

        return Result.ok(all);
    }

    @GetMapping("/api/departments/{id}/doctors")
    public Result<?> listDoctorsByDept(@PathVariable Long id) {
        return Result.ok(doctorService.listActiveByDept(id));
    }

    @GetMapping("/api/doctors/{id}")
    public Result<?> getDoctor(@PathVariable Long id) {
        return Result.ok(doctorService.getById(id));
    }

    @GetMapping("/api/doctors")
    public Result<?> listDoctors(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return Result.ok(doctorService.listActive(page, size));
    }

    @GetMapping("/api/doctors/{id}/schedules")
    public Result<?> getDoctorSchedules(@PathVariable Long id,
                                         @RequestParam(required = false) String month) {
        YearMonth ym = month != null ? YearMonth.parse(month) : YearMonth.now();
        return Result.ok(scheduleCacheService.getDoctorMonthSchedules(id, ym));
    }

    @GetMapping("/api/doctors/search")
    public Result<?> search(@RequestParam String keyword) {
        return Result.ok(doctorService.searchActive(keyword));
    }
}

package com.example.smart_medical_system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.entity.*;
import com.example.smart_medical_system.mapper.*;
import com.example.smart_medical_system.service.DepartmentCacheService;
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
    private final DoctorMapper doctorMapper;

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
        return Result.ok(doctorMapper.selectList(
                new LambdaQueryWrapper<Doctor>()
                        .eq(Doctor::getDeptId, id).eq(Doctor::getStatus, 1)));
    }

    @GetMapping("/api/doctors/{id}")
    public Result<?> getDoctor(@PathVariable Long id) {
        return Result.ok(doctorMapper.selectById(id));
    }

    @GetMapping("/api/doctors")
    public Result<?> listDoctors(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return Result.ok(doctorMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<Doctor>().eq(Doctor::getStatus, 1)));
    }

    @GetMapping("/api/doctors/{id}/schedules")
    public Result<?> getDoctorSchedules(@PathVariable Long id,
                                         @RequestParam(required = false) String month) {
        YearMonth ym = month != null ? YearMonth.parse(month) : YearMonth.now();
        return Result.ok(scheduleCacheService.getDoctorMonthSchedules(id, ym));
    }

    @GetMapping("/api/doctors/search")
    public Result<?> search(@RequestParam String keyword) {
        return Result.ok(doctorMapper.selectList(
                new LambdaQueryWrapper<Doctor>()
                        .and(w -> w.like(Doctor::getName, keyword)
                                .or().like(Doctor::getSpecialty, keyword))
                        .eq(Doctor::getStatus, 1)));
    }
}

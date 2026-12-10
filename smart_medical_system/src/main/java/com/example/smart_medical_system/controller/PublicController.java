package com.example.smart_medical_system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.entity.*;
import com.example.smart_medical_system.mapper.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class PublicController {
    private final DepartmentMapper departmentMapper;
    private final DoctorMapper doctorMapper;
    private final ScheduleMapper scheduleMapper;
    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    private static final String DEPT_ALL_KEY = "departments:all";

    @SneakyThrows
    @GetMapping("/api/departments")
    public Result<?> listDepartments(@RequestParam(required = false) String keyword) {
        // 1. 优先从 Redis 读取全部科室列表
        String cached = (String) redisTemplate.opsForValue().get(DEPT_ALL_KEY);
        List<Department> all;
        if (cached != null) {
            all = objectMapper.readValue(cached, new TypeReference<List<Department>>() {});
        } else {
            // 2. Redis 中没有则查询数据库，并写入 Redis
            all = departmentMapper.selectList(
                    new LambdaQueryWrapper<Department>().orderByAsc(Department::getSortOrder));
            redisTemplate.opsForValue().set(DEPT_ALL_KEY, objectMapper.writeValueAsString(all), Duration.ofMinutes(10));
        }

        // 3. 有关键词时在内存中按名称模糊过滤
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
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        List<Schedule> schedules = scheduleMapper.selectList(
                new LambdaQueryWrapper<Schedule>()
                        .eq(Schedule::getDoctorId, id)
                        .ge(Schedule::getScheduleDate, start)
                        .le(Schedule::getScheduleDate, end));
        return Result.ok(schedules);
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

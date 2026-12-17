package com.example.smart_medical_system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DepartmentScheduleLoadStat;
import com.example.smart_medical_system.entity.Schedule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface ScheduleMapper extends BaseMapper<Schedule> {

    @Select("""
            SELECT
                d.dept_id AS deptId,
                COALESCE(SUM(CASE WHEN s.max_patients > 0 THEN s.max_patients ELSE 0 END), 0) AS totalCapacity,
                COALESCE(SUM(CASE WHEN s.reserved_count > 0 THEN s.reserved_count ELSE 0 END), 0) AS totalReserved
            FROM schedule s
            LEFT JOIN doctor d ON s.doctor_id = d.id
            WHERE s.status = 1
              AND s.schedule_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY d.dept_id
            """)
    List<DepartmentScheduleLoadStat> selectUpcomingLoadByDepartment(@Param("startDate") LocalDate startDate,
                                                                    @Param("endDate") LocalDate endDate);
}

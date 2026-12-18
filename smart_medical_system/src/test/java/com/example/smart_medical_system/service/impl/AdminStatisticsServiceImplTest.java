package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.AppointmentSummaryStats;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DailyAppointmentStat;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DepartmentAppointmentStat;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DepartmentScheduleLoadStat;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.mapper.AiDiagnosisMapper;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminStatisticsServiceImplTest {

    @Mock
    private DepartmentMapper departmentMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private MedicineMapper medicineMapper;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private ScheduleMapper scheduleMapper;
    @Mock
    private ConsultationMapper consultationMapper;
    @Mock
    private AiDiagnosisMapper aiDiagnosisMapper;

    @InjectMocks
    private AdminStatisticsServiceImpl adminStatisticsService;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Department.class);
        TableInfoHelper.initTableInfo(assistant, Doctor.class);
        TableInfoHelper.initTableInfo(assistant, Consultation.class);
    }

    @Test
    void getOverview_aggregatesMetricsDepartmentsAndTrendsViaSqlQueries() {
        LocalDate today = LocalDate.now();

        Department dept1 = new Department();
        dept1.setId(1L);
        dept1.setName("心血管内科");

        Department dept2 = new Department();
        dept2.setId(2L);
        dept2.setName("神经内科");

        Doctor doc1 = new Doctor();
        doc1.setId(10L);
        doc1.setDeptId(1L);
        doc1.setTitle("主任医师");
        doc1.setStatus(1);

        Doctor doc2 = new Doctor();
        doc2.setId(11L);
        doc2.setDeptId(2L);
        doc2.setTitle("主治医师");
        doc2.setStatus(1);

        Doctor disabledDoc = new Doctor();
        disabledDoc.setId(12L);
        disabledDoc.setDeptId(2L);
        disabledDoc.setTitle("主治医师");
        disabledDoc.setStatus(0);

        AppointmentSummaryStats summaryStats = new AppointmentSummaryStats(
                3L, // total
                2L, // paid
                1L, // completed
                0L, // inProgress
                1L, // unpaid
                0L, // cancelled
                1L, // paidWaiting
                1L, // today
                2L, // am
                1L, // pm
                new BigDecimal("100.00"), // totalRevenue
                new BigDecimal("50.00"),  // todayRevenue
                new BigDecimal("30.00"),  // refundedAmount
                1L  // refundedCount
        );

        when(departmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(dept1, dept2));
        when(doctorMapper.selectList(null)).thenReturn(List.of(doc1, doc2, disabledDoc));
        when(appointmentMapper.selectSummaryStats(today)).thenReturn(summaryStats);
        when(appointmentMapper.selectDailyTrend(today.minusDays(6), today.plusDays(7))).thenReturn(List.of(
                new DailyAppointmentStat(today.minusDays(1), 1, 1, 1, new BigDecimal("50.00")),
                new DailyAppointmentStat(today, 1, 1, 0, new BigDecimal("50.00")),
                new DailyAppointmentStat(today.plusDays(1), 1, 0, 0, BigDecimal.ZERO)
        ));
        when(appointmentMapper.selectDepartmentStats()).thenReturn(List.of(
                new DepartmentAppointmentStat(1L, 2L, 2L, new BigDecimal("100.00")),
                new DepartmentAppointmentStat(2L, 1L, 0L, BigDecimal.ZERO)
        ));
        when(scheduleMapper.selectUpcomingLoadByDepartment(today, today.plusDays(6))).thenReturn(List.of(
                new DepartmentScheduleLoadStat(1L, 20, 5)
        ));
        when(patientMapper.selectCount(null)).thenReturn(15L);
        when(medicineMapper.selectCount(null)).thenReturn(40L);
        when(consultationMapper.selectCount(null)).thenReturn(8L);
        when(consultationMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(6L);
        when(aiDiagnosisMapper.selectCount(null)).thenReturn(24L);

        AdminStatisticsOverviewVO vo = adminStatisticsService.getOverview("recent");

        // 确认不再全表拉取 appointment 和 schedule 实体列表
        verify(appointmentMapper, never()).selectList(any());
        verify(scheduleMapper, never()).selectList(any());

        assertEquals("recent", vo.getRange());
        assertEquals(3, vo.getSummary().getTotalAppointments());
        assertEquals(2, vo.getSummary().getPaidAppointments());
        assertEquals(1, vo.getSummary().getCompletedAppointments());
        assertEquals(1, vo.getSummary().getUnpaidAppointments());
        assertEquals(1, vo.getSummary().getTodayAppointments());
        assertEquals(66.7, vo.getSummary().getPaymentRate());
        assertEquals(50.0, vo.getSummary().getCompletionRate());
        assertEquals(2, vo.getSummary().getActiveDoctorCount());
        assertEquals(3, vo.getSummary().getTotalDoctorCount());
        assertEquals(24, vo.getSummary().getAiDiagnosisCount());
        assertEquals(25.0, vo.getSummary().getUpcomingUtilizationRate());
        assertEquals(new BigDecimal("100.00"), vo.getSummary().getTotalRevenue());
        assertEquals(new BigDecimal("50.00"), vo.getSummary().getTodayRevenue());
        assertEquals(new BigDecimal("30.00"), vo.getSummary().getRefundedAmount());
        assertEquals(1L, vo.getSummary().getRefundedAppointments());

        assertEquals(14, vo.getTrend().size());
        assertEquals(2, vo.getDepartmentStats().size());
        assertEquals("心血管内科", vo.getDepartmentStats().get(0).getDeptName());
        assertEquals(2, vo.getDepartmentStats().get(0).getAppointmentCount());
        assertEquals(new BigDecimal("100.00"), vo.getDepartmentStats().get(0).getRevenue());
        assertEquals(25.0, vo.getDepartmentStats().get(0).getUtilizationRate());

        assertEquals(2, vo.getPeriodDistribution().size());
        assertEquals(2, vo.getPeriodDistribution().get(0).getCount()); // AM
        assertEquals(1, vo.getPeriodDistribution().get(1).getCount()); // PM
    }

    @Test
    void getOverview_handlesEmptyDatabaseAndRangeModes() {
        when(departmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());
        when(doctorMapper.selectList(null)).thenReturn(Collections.emptyList());
        when(appointmentMapper.selectSummaryStats(any(LocalDate.class))).thenReturn(null);
        when(appointmentMapper.selectDailyTrend(any(LocalDate.class), any(LocalDate.class))).thenReturn(Collections.emptyList());
        when(appointmentMapper.selectDepartmentStats()).thenReturn(Collections.emptyList());
        when(scheduleMapper.selectUpcomingLoadByDepartment(any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(Collections.emptyList());
        when(patientMapper.selectCount(null)).thenReturn(0L);
        when(medicineMapper.selectCount(null)).thenReturn(0L);
        when(consultationMapper.selectCount(null)).thenReturn(0L);
        when(consultationMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(aiDiagnosisMapper.selectCount(null)).thenReturn(0L);

        AdminStatisticsOverviewVO past7 = adminStatisticsService.getOverview("past7");
        assertEquals("past7", past7.getRange());
        assertEquals(7, past7.getTrend().size());
        assertEquals(0.0, past7.getSummary().getPaymentRate());

        AdminStatisticsOverviewVO week = adminStatisticsService.getOverview("week");
        assertEquals("week", week.getRange());
        assertEquals(7, week.getTrend().size());
        assertTrue(week.getTrend().get(0).getLabel().startsWith("周一"));
    }
}

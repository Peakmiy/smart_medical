package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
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
        TableInfoHelper.initTableInfo(assistant, Schedule.class);
        TableInfoHelper.initTableInfo(assistant, Appointment.class);
        TableInfoHelper.initTableInfo(assistant, Consultation.class);
    }

    @Test
    void getOverview_aggregatesMetricsDepartmentsAndTrends() {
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

        Appointment completed = new Appointment();
        completed.setId(1L);
        completed.setDoctorId(10L);
        completed.setAppointmentDate(today.minusDays(1));
        completed.setPeriod("AM");
        completed.setStatus("COMPLETED");
        completed.setPayTime(LocalDateTime.now().minusDays(2));

        Appointment paidToday = new Appointment();
        paidToday.setId(2L);
        paidToday.setDoctorId(10L);
        paidToday.setAppointmentDate(today);
        paidToday.setPeriod("PM");
        paidToday.setStatus("PAID");
        paidToday.setPayTime(LocalDateTime.now().minusHours(2));

        Appointment unpaid = new Appointment();
        unpaid.setId(3L);
        unpaid.setDoctorId(11L);
        unpaid.setAppointmentDate(today.plusDays(1));
        unpaid.setPeriod("AM");
        unpaid.setStatus("UNPAID");

        Schedule sch1 = new Schedule();
        sch1.setDoctorId(10L);
        sch1.setScheduleDate(today);
        sch1.setMaxPatients(20);
        sch1.setReservedCount(5);
        sch1.setStatus(1);

        when(departmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(dept1, dept2));
        when(doctorMapper.selectList(null)).thenReturn(List.of(doc1, doc2, disabledDoc));
        when(appointmentMapper.selectList(null)).thenReturn(List.of(completed, paidToday, unpaid));
        when(scheduleMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(sch1));
        when(patientMapper.selectCount(null)).thenReturn(15L);
        when(medicineMapper.selectCount(null)).thenReturn(40L);
        when(consultationMapper.selectCount(null)).thenReturn(8L);
        when(consultationMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(6L);
        when(aiDiagnosisMapper.selectCount(null)).thenReturn(24L);

        AdminStatisticsOverviewVO vo = adminStatisticsService.getOverview("recent");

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

        assertEquals(14, vo.getTrend().size());
        assertEquals(2, vo.getDepartmentStats().size());
        assertEquals("心血管内科", vo.getDepartmentStats().get(0).getDeptName());
        assertEquals(2, vo.getDepartmentStats().get(0).getAppointmentCount());
        assertEquals(25.0, vo.getDepartmentStats().get(0).getUtilizationRate());

        assertEquals(2, vo.getPeriodDistribution().size());
        assertEquals(2, vo.getPeriodDistribution().get(0).getCount()); // AM
        assertEquals(1, vo.getPeriodDistribution().get(1).getCount()); // PM
    }

    @Test
    void getOverview_handlesEmptyDatabaseAndRangeModes() {
        when(departmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());
        when(doctorMapper.selectList(null)).thenReturn(Collections.emptyList());
        when(appointmentMapper.selectList(null)).thenReturn(Collections.emptyList());
        when(scheduleMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());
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

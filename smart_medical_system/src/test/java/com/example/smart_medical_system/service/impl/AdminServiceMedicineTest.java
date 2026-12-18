package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.AdminMedicineRequest;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PrescriptionMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceMedicineTest {

    @Mock
    private MedicineMapper medicineMapper;
    @Mock
    private PrescriptionMapper prescriptionMapper;

    @InjectMocks
    private AdminServiceImpl adminService;

    @BeforeAll
    static void initMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Medicine.class);
        TableInfoHelper.initTableInfo(assistant, Prescription.class);
    }

    @Test
    void deleteMedicine_rejectsWhenReferencedByPrescription() {
        Medicine med = new Medicine();
        med.setId(5L);
        med.setName("阿莫西林胶囊");

        when(medicineMapper.selectById(5L)).thenReturn(med);
        when(prescriptionMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(3L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> adminService.deleteMedicine(5L));

        assertEquals(ErrorCode.CONFLICT.getCode(), ex.getCode());
        verify(medicineMapper, never()).deleteById(5L);
    }

    @Test
    void deleteMedicine_deletesWhenNotReferenced() {
        Medicine med = new Medicine();
        med.setId(6L);
        med.setName("未使用药品");

        when(medicineMapper.selectById(6L)).thenReturn(med);
        when(prescriptionMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);

        adminService.deleteMedicine(6L);

        verify(medicineMapper).deleteById(6L);
    }

    @Test
    void toggleMedicineStatus_flipsBetweenOnAndOffShelf() {
        Medicine med = new Medicine();
        med.setId(7L);
        med.setStatus(1);

        when(medicineMapper.selectById(7L)).thenReturn(med);

        adminService.toggleMedicineStatus(7L);

        assertEquals(0, med.getStatus());
        verify(medicineMapper).updateById(med);
    }

    @Test
    void addMedicine_appliesDefaultStockAndOnShelfStatus() {
        AdminMedicineRequest req = new AdminMedicineRequest();
        req.setName("新药品");
        req.setReferencePrice(new BigDecimal("19.9"));

        Medicine created = adminService.addMedicine(req);

        assertEquals(100, created.getStock());
        assertEquals(1, created.getStatus());
        assertEquals(new BigDecimal("19.90"), created.getReferencePrice());
        verify(medicineMapper).insert(created);
    }
}

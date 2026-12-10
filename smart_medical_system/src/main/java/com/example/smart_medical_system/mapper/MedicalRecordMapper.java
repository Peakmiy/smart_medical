package com.example.smart_medical_system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.smart_medical_system.entity.MedicalRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MedicalRecordMapper extends BaseMapper<MedicalRecord> {}

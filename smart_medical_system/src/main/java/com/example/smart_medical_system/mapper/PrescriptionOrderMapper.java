package com.example.smart_medical_system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.smart_medical_system.entity.PrescriptionOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PrescriptionOrderMapper extends BaseMapper<PrescriptionOrder> {

    @Select("SELECT pickup_code FROM prescription_order " +
            "WHERE pickup_code LIKE CONCAT(#{prefix}, '%') " +
            "ORDER BY CHAR_LENGTH(pickup_code) DESC, pickup_code DESC LIMIT 1")
    String selectLatestPickupCodeByPrefix(@Param("prefix") String prefix);
}

package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AdminMedicineRequest {

    @NotBlank(message = "药品名称不能为空")
    @Size(max = 100, message = "药品名称不能超过 100 个字符")
    private String name;

    @Size(max = 100, message = "药品规格不能超过 100 个字符")
    private String specification;

    @Size(max = 200, message = "生产厂家不能超过 200 个字符")
    private String manufacturer;

    @DecimalMin(value = "0.00", message = "参考价格不能为负数")
    private BigDecimal referencePrice;

    @Min(value = 0, message = "库存数量不能为负数")
    @Max(value = 999999, message = "库存数量不能超过 999999")
    private Integer stock;

    @Min(value = 0, message = "药品状态仅支持 0（下架）或 1（上架）")
    @Max(value = 1, message = "药品状态仅支持 0（下架）或 1（上架）")
    private Integer status;
}

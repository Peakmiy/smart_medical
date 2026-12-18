package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Optional;

/**
 * 挂号支付方式枚举。
 */
public enum PayMethod {
    WECHAT("WECHAT", "微信支付"),
    ALIPAY("ALIPAY", "支付宝"),
    MEDICAL_INSURANCE("MEDICAL_INSURANCE", "医保个人账户"),
    FREE("FREE", "免费义诊");

    @EnumValue
    @JsonValue
    private final String code;
    private final String label;

    PayMethod(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public boolean matches(String value) {
        return value != null && this.code.equalsIgnoreCase(value.trim());
    }

    public static Optional<PayMethod> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (PayMethod method : values()) {
            if (method.code.equalsIgnoreCase(normalized)) {
                return Optional.of(method);
            }
        }
        return Optional.empty();
    }

    /**
     * 患者在收银台可主动选择的支付渠道（FREE 仅限 0 元义诊由服务端自动写入）。
     */
    public static boolean isSelectableForPay(PayMethod method) {
        return method == WECHAT || method == ALIPAY || method == MEDICAL_INSURANCE;
    }

    public static String formatLabel(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return fromCode(code).map(PayMethod::getLabel).orElse(code);
    }
}

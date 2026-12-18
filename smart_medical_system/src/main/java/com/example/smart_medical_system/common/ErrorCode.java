package com.example.smart_medical_system.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 业务错误码枚举
 * <p>
 * code 规则：
 * - 1000~1999：通用
 * - 2000~2999：患者/认证相关
 * - 3000~3999：医生相关
 * - 4000~4999：预约相关
 * - 5000~5999：问诊/消息相关
 * - 6000~6999：病历/处方相关
 * - 7000~7999：管理员相关
 */
@Getter
public enum ErrorCode {

    // 通用
    SUCCESS(200, HttpStatus.OK, "success"),
    BAD_REQUEST(1001, HttpStatus.BAD_REQUEST, "请求参数错误"),
    UNAUTHORIZED(1002, HttpStatus.UNAUTHORIZED, "未登录或登录已过期"),
    FORBIDDEN(1003, HttpStatus.FORBIDDEN, "无权限访问该资源"),
    NOT_FOUND(1004, HttpStatus.NOT_FOUND, "资源不存在"),
    CONFLICT(1005, HttpStatus.CONFLICT, "资源冲突"),
    INTERNAL_ERROR(1006, HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误"),
    TOO_MANY_REQUESTS(1007, HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁"),

    // 认证/登录
    INVALID_CREDENTIALS(2001, HttpStatus.UNAUTHORIZED, "用户名或密码错误"),
    INVALID_VERIFY_CODE(2002, HttpStatus.BAD_REQUEST, "验证码错误或已过期"),
    ACCOUNT_DISABLED(2003, HttpStatus.FORBIDDEN, "账号已被禁用"),
    TOKEN_INVALID(2004, HttpStatus.UNAUTHORIZED, "登录凭证无效"),

    // 患者
    PATIENT_NOT_FOUND(2100, HttpStatus.NOT_FOUND, "患者不存在"),
    PATIENT_PHONE_EXISTS(2101, HttpStatus.CONFLICT, "手机号已被注册"),

    // 医生
    DOCTOR_NOT_FOUND(3100, HttpStatus.NOT_FOUND, "医生不存在"),

    // 预约
    APPOINTMENT_NOT_FOUND(4100, HttpStatus.NOT_FOUND, "预约记录不存在"),
    APPOINTMENT_CONFLICT(4101, HttpStatus.CONFLICT, "该时段已存在预约"),

    // 问诊/消息
    CONSULTATION_NOT_FOUND(5000, HttpStatus.NOT_FOUND, "问诊会话不存在"),
    CONSULTATION_CREATE_FAILED(5001, HttpStatus.INTERNAL_SERVER_ERROR, "创建问诊会话失败"),
    CONSULTATION_FINISHED(5002, HttpStatus.BAD_REQUEST, "问诊已结束"),
    MESSAGE_SEND_FAILED(5003, HttpStatus.INTERNAL_SERVER_ERROR, "消息发送失败"),

    // 病历/处方
    MEDICAL_RECORD_NOT_FOUND(6000, HttpStatus.NOT_FOUND, "病历不存在"),
    MEDICAL_RECORD_EDIT_EXPIRED(6001, HttpStatus.BAD_REQUEST, "病历已超过可编辑时间"),
    MEDICAL_RECORD_DATA_CORRUPTED(6002, HttpStatus.INTERNAL_SERVER_ERROR, "病历数据异常，请联系管理员"),
    MEDICAL_RECORD_REQUIRED(6003, HttpStatus.BAD_REQUEST, "请先填写并保存电子病历后再完成问诊"),
    PRESCRIPTION_NOT_FOUND(6100, HttpStatus.NOT_FOUND, "处方不存在"),
    PRESCRIPTION_ORDER_NOT_FOUND(6101, HttpStatus.NOT_FOUND, "处方结算单不存在"),
    PRESCRIPTION_LOCKED(6102, HttpStatus.BAD_REQUEST, "处方已缴费或已发药，无法修改或删除"),
    MEDICINE_OUT_OF_STOCK(6103, HttpStatus.CONFLICT, "药品库存不足"),
    MEDICINE_OFF_SHELF(6104, HttpStatus.BAD_REQUEST, "该药品已下架，暂不可开具"),

    // 管理员
    ADMIN_NOT_FOUND(7100, HttpStatus.NOT_FOUND, "管理员不存在");

    private final int code;
    private final HttpStatus httpStatus;
    private final String message;

    ErrorCode(int code, HttpStatus httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }
}

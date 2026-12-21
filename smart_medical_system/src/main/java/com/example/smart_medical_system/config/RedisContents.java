package com.example.smart_medical_system.config;

public class RedisContents {
    public static final String DEPARTMENT_ALL_KEY = "department:all";
    public static final String SCHEDULE_DATE_PREFIX = "schedule:date:";
    public static final String SCHEDULE_DOCTOR_MONTH_PREFIX = "schedule:doctor:";
    public static final String APPOINTMENT_STOCK_PREFIX = "appt:stock:";
    public static final String APPOINTMENT_BOOKED_PREFIX = "appt:booked:";
    public static final String APPOINTMENT_STOCK_INIT_LOCK_PREFIX = "lock:appt:stock:init:";
    public static final String LOGIN_CODE_KEY = "sms:code:";
    public static final String LOGIN_CODE_COOL_DOWN_KEY = "sms:cooldown:";
    public static final String SMS_VERIFY_FAIL_KEY = "sms:verify:fail:";
    public static final String SMS_VERIFY_PHONE_LIMIT_KEY = "sms:verify:limit:phone:";
    public static final String SMS_VERIFY_IP_LIMIT_KEY = "sms:verify:limit:ip:";
    public static final String SMS_SEND_DAILY_LIMIT_KEY = "sms:send:daily:";
    public static final String SMS_SEND_IP_LIMIT_KEY = "sms:send:limit:ip:";
    public static final String AI_TRIAGE_RATE_LIMIT_KEY = "ai:triage:ratelimit:";
    public static final String PRESCRIPTION_PICKUP_SEQ_PREFIX = "rx:pickup:seq:";
}

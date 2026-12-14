package com.example.smart_medical_system.service;

import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO;

public interface AdminStatisticsService {

    /**
     * 获取管理端统计看板综合数据。
     *
     * @param range 趋势时间范围：recent（近7天+未来7天）、past7（近7天）、week（本周一至周日）
     */
    AdminStatisticsOverviewVO getOverview(String range);
}

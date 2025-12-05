package com.bbanana.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminDashboardResponse {
    private Long totalUsers;
    private Long activeUsers;
    private Long totalAssets;
    private Long totalVideos;

    private Long totalPayments;
    private BigDecimal totalRevenue;
    private BigDecimal todayRevenue;
    private BigDecimal weekRevenue;
    private BigDecimal monthRevenue;

    private Long todayNewUsers;
    private Long weekNewUsers;
    private Long monthNewUsers;

    private Long storageUsedBytes;
    private String storageUsedFormatted;
}

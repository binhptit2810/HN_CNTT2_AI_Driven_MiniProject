package com.pawcare.dto;

import java.util.Map;

public record DailyReportResponse(
    String date, Map<String, KennelCapacity> capacity, RevenueSummary revenue) {

  public record KennelCapacity(int used, int available, int max) {}

  public record RevenueSummary(
      int completedCount,
      int baseRevenue,
      int totalRescheduleFee,
      int totalDiscount,
      int netRevenue) {}
}

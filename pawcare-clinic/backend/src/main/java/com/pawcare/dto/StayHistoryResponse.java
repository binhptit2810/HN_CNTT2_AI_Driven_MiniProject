package com.pawcare.dto;

import com.pawcare.model.RescheduleLog;
import com.pawcare.model.Stay;
import java.util.List;

public record StayHistoryResponse(Stay stay, List<RescheduleLog> history) {}

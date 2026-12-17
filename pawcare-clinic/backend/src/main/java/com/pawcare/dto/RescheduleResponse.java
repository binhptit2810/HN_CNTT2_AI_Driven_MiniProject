package com.pawcare.dto;

import com.pawcare.model.RescheduleLog;
import com.pawcare.model.Stay;
import java.util.List;

public record RescheduleResponse(Stay stay, int fee, List<RescheduleLog> history) {}

package com.pawcare.service;

import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.DailyReportResponse;
import com.pawcare.dto.DailyReportResponse.KennelCapacity;
import com.pawcare.dto.DailyReportResponse.RevenueSummary;
import com.pawcare.dto.RescheduleResponse;
import com.pawcare.dto.StayHistoryResponse;
import com.pawcare.exception.ApiException;
import com.pawcare.model.KennelType;
import com.pawcare.model.RescheduleLog;
import com.pawcare.model.Stay;
import com.pawcare.model.StayStatus;
import com.pawcare.repository.RescheduleLogRepository;
import com.pawcare.repository.StayRepository;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StayService {

  public static final int MAX_CAPACITY_PER_TYPE = 4;
  public static final int MAX_RESCHEDULE_COUNT = 2;
  public static final int MIN_NIGHTS = 1;
  public static final int MAX_NIGHTS = 30;
  public static final String LOYALTY_CODE_PAW10 = "PAW10";
  public static final int PAW10_MIN_NIGHTS = 2;
  public static final int PAW10_MAX_DISCOUNT = 100_000;

  private static final DateTimeFormatter STRICT_DATE_FORMATTER =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

  private final StayRepository stayRepository;
  private final RescheduleLogRepository rescheduleLogRepository;
  private final LocalDate today;

  public StayService(
      StayRepository stayRepository,
      RescheduleLogRepository rescheduleLogRepository,
      @Value("${pawcare.today:2026-12-20}") String configuredToday) {
    this.stayRepository = stayRepository;
    this.rescheduleLogRepository = rescheduleLogRepository;
    this.today = parseStrictDate(configuredToday, "pawcare.today");
  }

  public List<Stay> listStays(String rawPetName, String rawStatus) {
    String normalizedPetName =
        (rawPetName != null && !rawPetName.trim().isEmpty()) ? rawPetName.trim() : null;

    StayStatus statusFilter = null;
    if (rawStatus != null && !rawStatus.trim().isEmpty()) {
      try {
        statusFilter = StayStatus.valueOf(rawStatus.trim());
      } catch (IllegalArgumentException ex) {
        throw new ApiException(
            HttpStatus.BAD_REQUEST,
            "Invalid status filter. Allowed values: BOOKED, CANCELLED, COMPLETED");
      }
    }

    return stayRepository.searchStays(normalizedPetName, statusFilter);
  }

  @Transactional
  public Stay createStay(CreateStayRequest request) {
    if (request == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Request body is required");
    }

    String petName = requireNonBlank(request.petName(), "petName");
    String ownerName = requireNonBlank(request.ownerName(), "ownerName");
    KennelType kennelType = parseKennelType(request.kennelType());
    LocalDate checkInDate = parseStrictDate(request.checkInDate(), "checkInDate");

    if (checkInDate.isBefore(today)) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "checkInDate cannot be before today (" + today + ")");
    }

    Integer nights = request.nights();
    if (nights == null || nights < MIN_NIGHTS || nights > MAX_NIGHTS) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "nights must be an integer between " + MIN_NIGHTS + " and " + MAX_NIGHTS);
    }

    long usedCapacity =
        stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            checkInDate, kennelType, StayStatus.BOOKED);
    if (usedCapacity >= MAX_CAPACITY_PER_TYPE) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "Kennel capacity full for " + kennelType + " on " + checkInDate);
    }

    Stay stay = new Stay();
    stay.setPetName(petName);
    stay.setOwnerName(ownerName);
    stay.setKennelType(kennelType);
    stay.setCheckInDate(checkInDate);
    stay.setNights(nights);
    stay.setTotalPrice(kennelType.getPricePerNight() * nights);
    stay.setStatus(StayStatus.BOOKED);
    stay.setRescheduleCount(0);
    stay.setTotalFee(0);
    stay.setDiscount(0);
    stay.setFinalAmount(null);
    stay.setLoyaltyCode(null);

    return stayRepository.save(stay);
  }

  @Transactional
  public Stay cancelStay(Long stayId) {
    Stay stay = findStayOrThrow(stayId);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be cancelled");
    }
    stay.setStatus(StayStatus.CANCELLED);
    return stayRepository.save(stay);
  }

  @Transactional
  public RescheduleResponse rescheduleStay(Long stayId, String rawNewDate) {
    Stay stay = findStayOrThrow(stayId);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be rescheduled");
    }

    LocalDate newDate = parseStrictDate(rawNewDate, "newDate");
    if (newDate.isBefore(today)) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "newDate cannot be before today (" + today + ")");
    }
    if (newDate.equals(stay.getCheckInDate())) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "newDate must be different from current checkInDate");
    }

    long daysBefore = ChronoUnit.DAYS.between(today, stay.getCheckInDate());
    if (daysBefore < 0) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Cannot reschedule a stay whose check-in date has already passed");
    }

    if (stay.getRescheduleCount() >= MAX_RESCHEDULE_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum reschedule limit (2) reached");
    }

    long usedCapacity =
        stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            newDate, stay.getKennelType(), StayStatus.BOOKED);
    if (usedCapacity >= MAX_CAPACITY_PER_TYPE) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "Kennel capacity full for " + stay.getKennelType() + " on " + newDate);
    }

    int fee;
    if (daysBefore >= 3) {
      fee = 0;
    } else if (daysBefore >= 1) {
      fee = (int) Math.round(stay.getTotalPrice() * 0.15);
    } else {
      fee = (int) Math.round(stay.getTotalPrice() * 0.30);
    }

    LocalDate oldDate = stay.getCheckInDate();
    stay.setCheckInDate(newDate);
    stay.setRescheduleCount(stay.getRescheduleCount() + 1);
    stay.setTotalFee(stay.getTotalFee() + fee);
    Stay updatedStay = stayRepository.save(stay);

    RescheduleLog log =
        new RescheduleLog(stayId, oldDate, newDate, (int) daysBefore, fee, today);
    rescheduleLogRepository.save(log);

    List<RescheduleLog> history = rescheduleLogRepository.findByStayIdOrderByIdAsc(stayId);
    return new RescheduleResponse(updatedStay, fee, history);
  }

  public StayHistoryResponse getStayHistory(Long stayId) {
    Stay stay = findStayOrThrow(stayId);
    List<RescheduleLog> history = rescheduleLogRepository.findByStayIdOrderByIdAsc(stayId);
    return new StayHistoryResponse(stay, history);
  }

  @Transactional
  public Stay completeStay(Long stayId, String rawLoyaltyCode) {
    Stay stay = findStayOrThrow(stayId);
    if (stay.getStatus() != StayStatus.BOOKED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be completed");
    }

    String code = rawLoyaltyCode == null ? "" : rawLoyaltyCode.trim();
    int discount = 0;
    String appliedCode = null;

    if (!code.isEmpty()) {
      if (!LOYALTY_CODE_PAW10.equals(code)) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid loyalty code: " + code);
      }
      if (stay.getNights() < PAW10_MIN_NIGHTS) {
        throw new ApiException(
            HttpStatus.BAD_REQUEST, "Loyalty code PAW10 requires at least 2 nights");
      }
      int rawDiscount = (int) Math.round(stay.getTotalPrice() * 0.10);
      discount = Math.min(rawDiscount, PAW10_MAX_DISCOUNT);
      appliedCode = LOYALTY_CODE_PAW10;
    }

    int finalAmount = stay.getTotalPrice() + stay.getTotalFee() - discount;
    stay.setStatus(StayStatus.COMPLETED);
    stay.setDiscount(discount);
    stay.setFinalAmount(finalAmount);
    stay.setLoyaltyCode(appliedCode);

    return stayRepository.save(stay);
  }

  public DailyReportResponse getDailyReport(String rawDate) {
    LocalDate reportDate = parseStrictDate(rawDate, "date");

    int smallUsed =
        (int)
            stayRepository.countByCheckInDateAndKennelTypeAndStatus(
                reportDate, KennelType.SMALL, StayStatus.BOOKED);
    int largeUsed =
        (int)
            stayRepository.countByCheckInDateAndKennelTypeAndStatus(
                reportDate, KennelType.LARGE, StayStatus.BOOKED);

    Map<String, KennelCapacity> capacity = new LinkedHashMap<>();
    capacity.put(
        "SMALL",
        new KennelCapacity(
            smallUsed, Math.max(0, MAX_CAPACITY_PER_TYPE - smallUsed), MAX_CAPACITY_PER_TYPE));
    capacity.put(
        "LARGE",
        new KennelCapacity(
            largeUsed, Math.max(0, MAX_CAPACITY_PER_TYPE - largeUsed), MAX_CAPACITY_PER_TYPE));

    List<Stay> completedStays =
        stayRepository.findByCheckInDateAndStatusOrderByIdAsc(reportDate, StayStatus.COMPLETED);

    int baseRevenue = 0;
    int totalRescheduleFee = 0;
    int totalDiscount = 0;
    int netRevenue = 0;

    for (Stay stay : completedStays) {
      baseRevenue += stay.getTotalPrice();
      totalRescheduleFee += stay.getTotalFee();
      totalDiscount += stay.getDiscount();
      int stayNet =
          stay.getFinalAmount() != null
              ? stay.getFinalAmount()
              : stay.getTotalPrice() + stay.getTotalFee() - stay.getDiscount();
      netRevenue += stayNet;
    }

    RevenueSummary revenue =
        new RevenueSummary(
            completedStays.size(), baseRevenue, totalRescheduleFee, totalDiscount, netRevenue);

    return new DailyReportResponse(reportDate.toString(), capacity, revenue);
  }

  private Stay findStayOrThrow(Long stayId) {
    return stayRepository
        .findById(stayId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Stay not found: " + stayId));
  }

  private String requireNonBlank(String value, String fieldName) {
    if (value == null || value.trim().isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is required");
    }
    return value.trim();
  }

  private KennelType parseKennelType(String rawKennelType) {
    if (rawKennelType == null || rawKennelType.trim().isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "kennelType is required (SMALL or LARGE)");
    }
    try {
      return KennelType.valueOf(rawKennelType.trim());
    } catch (IllegalArgumentException ex) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "Invalid kennelType. Allowed values: SMALL, LARGE");
    }
  }

  private LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || rawDate.trim().isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is required (YYYY-MM-DD)");
    }
    try {
      return LocalDate.parse(rawDate.trim(), STRICT_DATE_FORMATTER);
    } catch (DateTimeParseException ex) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "Invalid " + fieldName + ": expected a valid calendar date in YYYY-MM-DD format");
    }
  }
}

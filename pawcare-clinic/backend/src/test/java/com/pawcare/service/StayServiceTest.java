package com.pawcare.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.pawcare.dto.CreateStayRequest;
import com.pawcare.dto.DailyReportResponse;
import com.pawcare.dto.RescheduleResponse;
import com.pawcare.exception.ApiException;
import com.pawcare.model.KennelType;
import com.pawcare.model.RescheduleLog;
import com.pawcare.model.Stay;
import com.pawcare.model.StayStatus;
import com.pawcare.repository.RescheduleLogRepository;
import com.pawcare.repository.StayRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class StayServiceTest {

  @Mock private StayRepository stayRepository;
  @Mock private RescheduleLogRepository rescheduleLogRepository;

  private StayService stayService;

  @BeforeEach
  void setUp() {
    stayService = new StayService(stayRepository, rescheduleLogRepository, "2026-12-20");
  }

  @Test
  void listStays_trimsPetNameAndRejectsInvalidStatus() {
    when(stayRepository.searchStays("milo", StayStatus.BOOKED)).thenReturn(List.of());
    assertThat(stayService.listStays("  milo  ", "BOOKED")).isEmpty();

    assertThatThrownBy(() -> stayService.listStays(null, "PENDING"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void createStay_validatesInputCapacityAndComputesTotalPrice() {
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 24), KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(2L);
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));

    Stay created =
        stayService.createStay(
            new CreateStayRequest("  Corgi ", " Le Van A ", "LARGE", "2026-12-24", 3));

    assertThat(created.getPetName()).isEqualTo("Corgi");
    assertThat(created.getOwnerName()).isEqualTo("Le Van A");
    assertThat(created.getTotalPrice()).isEqualTo(750_000);
    assertThat(created.getStatus()).isEqualTo(StayStatus.BOOKED);

    // Invalid calendar date -> 400
    assertThatThrownBy(
            () ->
                stayService.createStay(
                    new CreateStayRequest("Corgi", "A", "SMALL", "2026-02-31", 2)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    // Past date -> 400
    assertThatThrownBy(
            () ->
                stayService.createStay(
                    new CreateStayRequest("Corgi", "A", "SMALL", "2026-12-19", 2)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    // Full capacity -> 409
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(4L);
    assertThatThrownBy(
            () ->
                stayService.createStay(
                    new CreateStayRequest("Corgi", "A", "SMALL", "2026-12-26", 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void cancelStay_blocksNonBookedAndNotFound() {
    Stay cancelled = sampleStay(4L, KennelType.SMALL, LocalDate.of(2026, 12, 28), 1, 200_000, StayStatus.CANCELLED);
    when(stayRepository.findById(4L)).thenReturn(Optional.of(cancelled));
    when(stayRepository.findById(999L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> stayService.cancelStay(4L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.CONFLICT);

    assertThatThrownBy(() -> stayService.cancelStay(999L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void rescheduleStay_calculatesFeeTiersAndEnforcesLimit() {
    // 5 days before -> 0% fee
    Stay milo = sampleStay(1L, KennelType.SMALL, LocalDate.of(2026, 12, 25), 2, 400_000, StayStatus.BOOKED);
    when(stayRepository.findById(1L)).thenReturn(Optional.of(milo));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 27), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(0L);
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(1L))
        .thenReturn(List.of(new RescheduleLog(1L, LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 27), 5, 0, LocalDate.of(2026, 12, 20))));

    RescheduleResponse res1 = stayService.rescheduleStay(1L, "2026-12-27");
    assertThat(res1.fee()).isZero();
    assertThat(res1.stay().getRescheduleCount()).isEqualTo(1);

    // 2 days before -> 15% fee (600,000 * 0.15 = 90,000)
    Stay bong = sampleStay(2L, KennelType.SMALL, LocalDate.of(2026, 12, 22), 3, 600_000, StayStatus.BOOKED);
    when(stayRepository.findById(2L)).thenReturn(Optional.of(bong));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 29), KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(0L);
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(2L)).thenReturn(List.of());

    RescheduleResponse res2 = stayService.rescheduleStay(2L, "2026-12-29");
    assertThat(res2.fee()).isEqualTo(90_000);
    assertThat(res2.stay().getTotalFee()).isEqualTo(90_000);

    // 0 days before -> 30% fee (500,000 * 0.30 = 150,000), LARGE on 2026-12-26 succeeds
    Stay lucky = sampleStay(3L, KennelType.LARGE, LocalDate.of(2026, 12, 20), 2, 500_000, StayStatus.BOOKED);
    when(stayRepository.findById(3L)).thenReturn(Optional.of(lucky));
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(
            LocalDate.of(2026, 12, 26), KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(0L);
    when(rescheduleLogRepository.findByStayIdOrderByIdAsc(3L)).thenReturn(List.of());

    RescheduleResponse res3 = stayService.rescheduleStay(3L, "2026-12-26");
    assertThat(res3.fee()).isEqualTo(150_000);
    assertThat(res3.stay().getCheckInDate()).isEqualTo(LocalDate.of(2026, 12, 26));

    // 3rd reschedule -> 409
    lucky.setRescheduleCount(2);
    assertThatThrownBy(() -> stayService.rescheduleStay(3L, "2026-12-30"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void completeStay_appliesPaw10CapAndRejectsInvalidCodes() {
    Stay bong = sampleStay(2L, KennelType.SMALL, LocalDate.of(2026, 12, 29), 3, 600_000, StayStatus.BOOKED);
    bong.setTotalFee(90_000);
    when(stayRepository.findById(2L)).thenReturn(Optional.of(bong));
    when(stayRepository.save(any(Stay.class))).thenAnswer(inv -> inv.getArgument(0));

    Stay completed = stayService.completeStay(2L, "PAW10");
    assertThat(completed.getStatus()).isEqualTo(StayStatus.COMPLETED);
    assertThat(completed.getDiscount()).isEqualTo(60_000);
    assertThat(completed.getFinalAmount()).isEqualTo(630_000);

    // Cap at 100,000 for high totalPrice (6 nights LARGE = 1,500,000 -> 10% = 150k -> cap 100k)
    Stay big = sampleStay(10L, KennelType.LARGE, LocalDate.of(2026, 12, 29), 6, 1_500_000, StayStatus.BOOKED);
    when(stayRepository.findById(10L)).thenReturn(Optional.of(big));
    Stay bigCompleted = stayService.completeStay(10L, "PAW10");
    assertThat(bigCompleted.getDiscount()).isEqualTo(100_000);
    assertThat(bigCompleted.getFinalAmount()).isEqualTo(1_400_000);

    // 1 night with PAW10 -> 400
    Stay oneNight = sampleStay(6L, KennelType.SMALL, LocalDate.of(2026, 12, 26), 1, 200_000, StayStatus.BOOKED);
    when(stayRepository.findById(6L)).thenReturn(Optional.of(oneNight));
    assertThatThrownBy(() -> stayService.completeStay(6L, "PAW10"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    // Invalid code -> 400
    assertThatThrownBy(() -> stayService.completeStay(6L, "INVALID"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void dailyReport_computesCapacityAndRevenue() {
    LocalDate date = LocalDate.of(2026, 12, 29);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(date, KennelType.SMALL, StayStatus.BOOKED))
        .thenReturn(1L);
    when(stayRepository.countByCheckInDateAndKennelTypeAndStatus(date, KennelType.LARGE, StayStatus.BOOKED))
        .thenReturn(0L);

    Stay completed = sampleStay(2L, KennelType.SMALL, date, 3, 600_000, StayStatus.COMPLETED);
    completed.setTotalFee(90_000);
    completed.setDiscount(60_000);
    completed.setFinalAmount(630_000);
    when(stayRepository.findByCheckInDateAndStatusOrderByIdAsc(date, StayStatus.COMPLETED))
        .thenReturn(List.of(completed));

    DailyReportResponse report = stayService.getDailyReport("2026-12-29");
    assertThat(report.capacity().get("SMALL").used()).isEqualTo(1);
    assertThat(report.capacity().get("SMALL").available()).isEqualTo(3);
    assertThat(report.capacity().get("LARGE").used()).isEqualTo(0);
    assertThat(report.capacity().get("LARGE").available()).isEqualTo(4);
    assertThat(report.revenue().completedCount()).isEqualTo(1);
    assertThat(report.revenue().baseRevenue()).isEqualTo(600_000);
    assertThat(report.revenue().totalRescheduleFee()).isEqualTo(90_000);
    assertThat(report.revenue().totalDiscount()).isEqualTo(60_000);
    assertThat(report.revenue().netRevenue()).isEqualTo(630_000);

    // Invalid date -> 400
    assertThatThrownBy(() -> stayService.getDailyReport("2026-02-31"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).getStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  private Stay sampleStay(
      Long id, KennelType type, LocalDate checkIn, int nights, int totalPrice, StayStatus status) {
    Stay s = new Stay();
    s.setId(id);
    s.setPetName("Pet" + id);
    s.setOwnerName("Owner" + id);
    s.setKennelType(type);
    s.setCheckInDate(checkIn);
    s.setNights(nights);
    s.setTotalPrice(totalPrice);
    s.setStatus(status);
    return s;
  }
}

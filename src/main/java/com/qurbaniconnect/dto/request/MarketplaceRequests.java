package com.qurbaniconnect.dto.request;

import com.qurbaniconnect.enums.SlotStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class MarketplaceRequests {
    private MarketplaceRequests() {}

    public record BookingLine(
            @NotNull @Positive Long animalCategoryId,
            @Min(1) @Max(20) int quantity) {}

    public record CreateBooking(
            @NotNull @Positive Long qasaiId,
            @NotNull @Positive Long availabilityId,
            @NotNull @Positive Long cityId,
            @NotNull @Positive Long areaId,
            @NotBlank @Size(max = 300) String serviceAddress,
            @NotBlank @Pattern(regexp = "(03[0-9]{9}|\\+923[0-9]{9})") String customerPhone,
            @NotNull @FutureOrPresent LocalDate preferredDate,
            @NotEmpty @Size(max = 5) List<@Valid BookingLine> items,
            @Size(max = 500) String customerNotes) {}

    public record Availability(
            @NotNull @FutureOrPresent LocalDate availableDate,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime) {}

    public record AvailabilityStatus(@NotNull SlotStatus status) {}

    public record ServicePrice(
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal servicePrice,
            boolean available) {}

    public record PriceLimit(
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal minimumPrice,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal maximumPrice,
            boolean active) {}

    public enum BookingAction { ACCEPT, REJECT, COMPLETE }

    public record BookingStatusChange(
            @NotNull BookingAction action,
            @Size(max = 500) String reason) {}

    public record CancelBooking(@Size(max = 500) String reason) {}

    public record Verification(
            @NotNull com.qurbaniconnect.enums.VerificationStatus status,
            @Size(max = 500) String reason) {}

    public record Review(
            @NotNull @Positive Long bookingId,
            @Min(1) @Max(5) int rating,
            @Size(max = 1000) String reviewText) {}
}
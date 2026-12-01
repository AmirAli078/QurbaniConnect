package com.qurbaniconnect.controller;

import com.qurbaniconnect.dto.request.MarketplaceRequests;
import com.qurbaniconnect.dto.response.ApiResponse;
import com.qurbaniconnect.dto.response.MarketplaceResponses;
import com.qurbaniconnect.security.CurrentUser;
import com.qurbaniconnect.service.MarketplaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Marketplace")
public class MarketplaceController {
    private final MarketplaceService marketplaceService;

    @GetMapping("/public/catalog")
    @Operation(summary = "Get cities and animal categories")
    public ApiResponse<MarketplaceResponses.Catalog> catalog() {
        return ApiResponse.ok(marketplaceService.getCatalog());
    }

    @GetMapping("/public/areas")
    @Operation(summary = "Get active areas in a city")
    public ApiResponse<List<MarketplaceResponses.Area>> areas(@RequestParam Long cityId) {
        return ApiResponse.ok(marketplaceService.getAreas(cityId));
    }

    @GetMapping("/public/qasai")
    @Operation(summary = "Find approved Qasai profiles")
    public ApiResponse<List<MarketplaceResponses.Qasai>> qasai(
            @RequestParam(required = false) Long cityId,
            @RequestParam(required = false) Long areaId) {
        return ApiResponse.ok(marketplaceService.findQasais(cityId, areaId));
    }

    @GetMapping("/public/qasai/{qasaiId}")
    @Operation(summary = "View an approved Qasai profile and reviews")
    public ApiResponse<MarketplaceResponses.QasaiDetail> qasaiDetail(@PathVariable Long qasaiId) {
        return ApiResponse.ok(marketplaceService.getQasai(qasaiId));
    }

    @GetMapping("/customers/dashboard")
    @Operation(summary = "Get customer dashboard summary")
    public ApiResponse<MarketplaceResponses.CustomerDashboard> customerDashboard() {
        return ApiResponse.ok(marketplaceService.getCustomerDashboard(CurrentUser.id()));
    }

    @GetMapping("/bookings/my-bookings")
    @Operation(summary = "List the signed-in customer's bookings")
    public ApiResponse<List<MarketplaceResponses.Booking>> customerBookings() {
        return ApiResponse.ok(marketplaceService.getCustomerBookings(CurrentUser.id()));
    }

    @PostMapping("/bookings/direct")
    @Operation(summary = "Book an approved Qasai availability slot")
    public ResponseEntity<ApiResponse<MarketplaceResponses.Booking>> createBooking(
            @Valid @RequestBody MarketplaceRequests.CreateBooking request) {
        MarketplaceResponses.Booking booking = marketplaceService.createBooking(CurrentUser.id(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Booking request created", booking));
    }

    @PatchMapping("/bookings/{bookingId}/cancel")
    @Operation(summary = "Cancel one of the signed-in customer's eligible bookings")
    public ApiResponse<MarketplaceResponses.Booking> cancelBooking(@PathVariable Long bookingId,
            @Valid @RequestBody(required = false) MarketplaceRequests.CancelBooking request) {
        return ApiResponse.ok("Booking cancelled", marketplaceService.cancelBooking(CurrentUser.id(), bookingId,
                request == null ? null : request.reason()));
    }

    @PostMapping("/reviews")
    @Operation(summary = "Review a completed booking")
    public ResponseEntity<ApiResponse<MarketplaceResponses.Review>> review(
            @Valid @RequestBody MarketplaceRequests.Review request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Review submitted", marketplaceService.createReview(CurrentUser.id(), request)));
    }

    @GetMapping("/qasai/dashboard")
    @Operation(summary = "Get Qasai dashboard summary")
    public ApiResponse<MarketplaceResponses.QasaiDashboard> qasaiDashboard() {
        return ApiResponse.ok(marketplaceService.getQasaiDashboard(CurrentUser.id()));
    }

    @GetMapping("/qasai/bookings")
    @Operation(summary = "List bookings for the signed-in Qasai")
    public ApiResponse<List<MarketplaceResponses.Booking>> qasaiBookings() {
        return ApiResponse.ok(marketplaceService.getQasaiBookings(CurrentUser.id()));
    }

    @GetMapping("/qasai/availability")
    @Operation(summary = "List upcoming availability for the signed-in Qasai")
    public ApiResponse<List<MarketplaceResponses.Availability>> qasaiAvailability() {
        return ApiResponse.ok(marketplaceService.getQasaiAvailability(CurrentUser.id()));
    }

    @PatchMapping("/qasai/bookings/{bookingId}/status")
    @Operation(summary = "Accept, reject, or complete a Qasai booking")
    public ApiResponse<MarketplaceResponses.Booking> updateQasaiBooking(@PathVariable Long bookingId,
            @Valid @RequestBody MarketplaceRequests.BookingStatusChange request) {
        return ApiResponse.ok("Booking updated", marketplaceService.changeQasaiBookingStatus(CurrentUser.id(), bookingId, request));
    }

    @PostMapping("/qasai/availability")
    @Operation(summary = "Create an availability slot")
    public ResponseEntity<ApiResponse<MarketplaceResponses.Availability>> addAvailability(
            @Valid @RequestBody MarketplaceRequests.Availability request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Availability added", marketplaceService.addAvailability(CurrentUser.id(), request)));
    }

    @PatchMapping("/qasai/availability/{slotId}/status")
    @Operation(summary = "Block or reopen an availability slot")
    public ApiResponse<MarketplaceResponses.Availability> updateAvailability(@PathVariable Long slotId,
            @Valid @RequestBody MarketplaceRequests.AvailabilityStatus request) {
        return ApiResponse.ok("Availability updated", marketplaceService.changeAvailabilityStatus(CurrentUser.id(), slotId, request));
    }

    @PutMapping("/qasai/prices/{categoryId}")
    @Operation(summary = "Set a Qasai animal service price")
    public ApiResponse<MarketplaceResponses.Price> setQasaiPrice(@PathVariable Long categoryId,
            @Valid @RequestBody MarketplaceRequests.ServicePrice request) {
        return ApiResponse.ok("Price saved", marketplaceService.setQasaiPrice(CurrentUser.id(), categoryId, request));
    }

    @GetMapping("/admin/dashboard")
    @Operation(summary = "Get administrator dashboard summary")
    public ApiResponse<MarketplaceResponses.AdminDashboard> adminDashboard() {
        return ApiResponse.ok(marketplaceService.getAdminDashboard());
    }

    @GetMapping("/admin/qasai/pending")
    @Operation(summary = "List Qasai profiles awaiting review")
    public ApiResponse<List<MarketplaceResponses.Qasai>> pendingQasai() {
        return ApiResponse.ok(marketplaceService.getPendingQasai());
    }

    @PatchMapping("/admin/qasai/{qasaiId}/verification")
    @Operation(summary = "Approve, reject, or suspend a Qasai profile")
    public ApiResponse<MarketplaceResponses.Qasai> verifyQasai(@PathVariable Long qasaiId,
            @Valid @RequestBody MarketplaceRequests.Verification request) {
        return ApiResponse.ok("Qasai verification updated", marketplaceService.verifyQasai(CurrentUser.id(), qasaiId, request));
    }

    @GetMapping("/admin/bookings")
    @Operation(summary = "List all bookings for administration")
    public ApiResponse<List<MarketplaceResponses.Booking>> allBookings() {
        return ApiResponse.ok(marketplaceService.getAllBookings());
    }

    @GetMapping("/admin/price-limits")
    @Operation(summary = "List platform price limits")
    public ApiResponse<List<MarketplaceResponses.AdminPriceLimit>> priceLimits() {
        return ApiResponse.ok(marketplaceService.getPriceLimits());
    }

    @PutMapping("/admin/price-limits/{categoryId}")
    @Operation(summary = "Set platform price limits for an animal category")
    public ApiResponse<MarketplaceResponses.AdminPriceLimit> setPriceLimit(@PathVariable Long categoryId,
            @Valid @RequestBody MarketplaceRequests.PriceLimit request) {
        return ApiResponse.ok("Price limit saved", marketplaceService.setPriceLimit(categoryId, request));
    }
}
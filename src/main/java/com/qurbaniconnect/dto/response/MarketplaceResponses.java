package com.qurbaniconnect.dto.response;

import com.qurbaniconnect.enums.BookingStatus;
import com.qurbaniconnect.enums.BookingType;
import com.qurbaniconnect.enums.SlotStatus;
import com.qurbaniconnect.enums.VerificationStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public final class MarketplaceResponses {
    private MarketplaceResponses() {}

    public record City(Long id, String name, String province) {}
    public record Area(Long id, Long cityId, String name) {}
    public record Animal(Long id, String code, String name, String urduName, String description) {}
    public record Catalog(List<City> cities, List<Animal> animals) {}
    public record Price(Long animalCategoryId, String animalName, String urduName, BigDecimal servicePrice,
                        BigDecimal minimumPrice, BigDecimal maximumPrice, boolean available) {}
    public record Availability(Long id, LocalDate date, LocalTime startTime, LocalTime endTime, SlotStatus status) {}
    public record Qasai(Long id, String name, String phoneNumber, String city, String area,
                        int yearsOfExperience, String description, VerificationStatus verificationStatus,
                        Double averageRating, long reviewCount, List<Price> prices,
                        List<Availability> availability) {}
    public record QasaiDetail(Qasai profile, List<Review> reviews) {}
    public record Review(Long id, String customerName, int rating, String reviewText, LocalDateTime createdAt) {}
    public record BookingItem(Long animalCategoryId, String animalName, int quantity,
                              BigDecimal unitPrice, BigDecimal subtotal) {}
    public record Booking(Long id, String reference, BookingType type, BookingStatus status,
                          LocalDate preferredDate, LocalTime startTime, LocalTime endTime,
                          String customerName, String customerPhone, String qasaiName,
                          String city, String area, String serviceAddress, BigDecimal totalAmount,
                          String customerNotes, String cancellationReason, LocalDateTime createdAt,
                          List<BookingItem> items, boolean reviewSubmitted) {}
    public record CustomerDashboard(String name, long totalBookings, long activeBookings,
                                    long completedBookings, List<Booking> recentBookings) {}
    public record QasaiDashboard(Long profileId, String name, VerificationStatus verificationStatus,
                                 int yearsOfExperience, long pendingBookings, long confirmedBookings,
                                 long completedBookings, List<Price> prices,
                                 List<Availability> upcomingAvailability) {}
    public record AdminDashboard(long users, long pendingQasai, long totalBookings,
                                 long activeBookings, long completedBookings, long reviews) {}
    public record AdminPriceLimit(Long animalCategoryId, String animalName, String urduName,
                                  BigDecimal minimumPrice, BigDecimal maximumPrice, boolean active) {}
}
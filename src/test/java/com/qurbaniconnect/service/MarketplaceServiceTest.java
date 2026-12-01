package com.qurbaniconnect.service;

import com.qurbaniconnect.dto.request.MarketplaceRequests;
import com.qurbaniconnect.dto.response.MarketplaceResponses;
import com.qurbaniconnect.entity.*;
import com.qurbaniconnect.enums.*;
import com.qurbaniconnect.exception.InvalidPriceException;
import com.qurbaniconnect.repository.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MarketplaceServiceTest {
    @Mock private CityRepository cityRepository;
    @Mock private AreaRepository areaRepository;
    @Mock private AnimalCategoryRepository animalCategoryRepository;
    @Mock private AdminPriceLimitRepository adminPriceLimitRepository;
    @Mock private QasaiAnimalPriceRepository qasaiAnimalPriceRepository;
    @Mock private QasaiAvailabilityRepository qasaiAvailabilityRepository;
    @Mock private QasaiProfileRepository qasaiProfileRepository;
    @Mock private CustomerProfileRepository customerProfileRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private BookingStatusHistoryRepository bookingStatusHistoryRepository;
    @Mock private ReviewRepository reviewRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks private MarketplaceService marketplaceService;

    @Test
    void createsBookingWithRateSnapshotAndReservesSlot() {
        BookingScenario scenario = stubBookingScenario(new BigDecimal("2000.00"));
        User customerUser = scenario.customer().getUser();
        when(userRepository.getReferenceById(1L)).thenReturn(customerUser);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> {
            Booking booking = invocation.getArgument(0);
            booking.setId(21L);
            return booking;
        });
        when(reviewRepository.existsByBooking_Id(21L)).thenReturn(false);

        MarketplaceResponses.Booking result = marketplaceService.createBooking(1L, scenario.request());

        assertTrue(result.reference().startsWith("QC-"));
        assertEquals(BookingStatus.PENDING, result.status());
        assertEquals(new BigDecimal("4000.00"), result.totalAmount());
        assertEquals(new BigDecimal("4000.00"), result.items().getFirst().subtotal());
        assertEquals(SlotStatus.RESERVED, scenario.slot().getSlotStatus());
        verify(bookingStatusHistoryRepository).save(any(BookingStatusHistory.class));
    }

    @Test
    void rejectsBookingWhenQasaiRateFallsOutsideAdminLimit() {
        BookingScenario scenario = stubBookingScenario(new BigDecimal("7000.00"));

        assertThrows(InvalidPriceException.class,
                () -> marketplaceService.createBooking(1L, scenario.request()));

        assertEquals(SlotStatus.AVAILABLE, scenario.slot().getSlotStatus());
        verify(bookingRepository, never()).save(any(Booking.class));
    }

    private BookingScenario stubBookingScenario(BigDecimal servicePrice) {
        City city = new City();
        city.setId(4L);
        city.setCityName("Karachi");
        city.setStateOrProvince("Sindh");

        Area area = new Area();
        area.setId(5L);
        area.setCity(city);
        area.setAreaName("Gulshan-e-Iqbal");

        User customerUser = user(1L, "Customer One", "03000000001");
        CustomerProfile customer = new CustomerProfile();
        customer.setId(11L);
        customer.setUser(customerUser);

        User qasaiUser = user(2L, "Qasai One", "03000000002");
        QasaiProfile qasai = new QasaiProfile();
        qasai.setId(12L);
        qasai.setUser(qasaiUser);
        qasai.setCity(city);
        qasai.setArea(area);
        qasai.setVerificationStatus(VerificationStatus.APPROVED);

        QasaiAvailability slot = new QasaiAvailability();
        slot.setId(13L);
        slot.setQasai(qasai);
        slot.setAvailableDate(LocalDate.now().plusDays(2));
        slot.setStartTime(LocalTime.of(10, 0));
        slot.setEndTime(LocalTime.of(12, 0));
        slot.setSlotStatus(SlotStatus.AVAILABLE);

        AnimalCategory category = new AnimalCategory();
        category.setId(6L);
        category.setAnimalName("GOAT");
        category.setUrduName("Bakra");
        category.setActive(true);

        QasaiAnimalPrice qasaiPrice = new QasaiAnimalPrice();
        qasaiPrice.setQasai(qasai);
        qasaiPrice.setAnimalCategory(category);
        qasaiPrice.setServicePrice(servicePrice);
        qasaiPrice.setAvailable(true);

        AdminPriceLimit limit = new AdminPriceLimit();
        limit.setAnimalCategory(category);
        limit.setMinimumPrice(new BigDecimal("1500.00"));
        limit.setMaximumPrice(new BigDecimal("6000.00"));
        limit.setActive(true);

        when(customerProfileRepository.findByUser_Id(1L)).thenReturn(Optional.of(customer));
        when(qasaiProfileRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(qasai));
        when(qasaiAvailabilityRepository.findByIdForUpdate(13L)).thenReturn(Optional.of(slot));
        when(cityRepository.findById(4L)).thenReturn(Optional.of(city));
        when(areaRepository.findById(5L)).thenReturn(Optional.of(area));
        when(animalCategoryRepository.findById(6L)).thenReturn(Optional.of(category));
        when(qasaiAnimalPriceRepository.findByQasai_IdAndAnimalCategory_Id(12L, 6L)).thenReturn(Optional.of(qasaiPrice));
        when(adminPriceLimitRepository.findByAnimalCategory_Id(6L)).thenReturn(Optional.of(limit));
        MarketplaceRequests.CreateBooking request = new MarketplaceRequests.CreateBooking(
                12L, 13L, 4L, 5L, "12 Test Street", "03000000001", slot.getAvailableDate(),
                List.of(new MarketplaceRequests.BookingLine(6L, 2)), null);
        return new BookingScenario(request, slot, customer);
    }

    private User user(Long id, String name, String phone) {
        User user = new User();
        user.setId(id);
        user.setFullName(name);
        user.setPhoneNumber(phone);
        user.setAccountStatus(AccountStatus.ACTIVE);
        return user;
    }

    private record BookingScenario(MarketplaceRequests.CreateBooking request, QasaiAvailability slot,
                                   CustomerProfile customer) {}
}
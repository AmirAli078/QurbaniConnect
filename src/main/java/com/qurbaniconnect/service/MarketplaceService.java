package com.qurbaniconnect.service;

import com.qurbaniconnect.dto.request.MarketplaceRequests;
import com.qurbaniconnect.dto.response.MarketplaceResponses;
import com.qurbaniconnect.entity.*;
import com.qurbaniconnect.enums.*;
import com.qurbaniconnect.exception.*;
import com.qurbaniconnect.repository.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MarketplaceService {
    private final CityRepository cityRepository;
    private final AreaRepository areaRepository;
    private final AnimalCategoryRepository animalCategoryRepository;
    private final AdminPriceLimitRepository adminPriceLimitRepository;
    private final QasaiAnimalPriceRepository qasaiAnimalPriceRepository;
    private final QasaiAvailabilityRepository qasaiAvailabilityRepository;
    private final QasaiProfileRepository qasaiProfileRepository;
    private final CustomerProfileRepository customerProfileRepository;
    private final BookingRepository bookingRepository;
    private final BookingStatusHistoryRepository bookingStatusHistoryRepository;
    private final ReviewRepository reviewRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public MarketplaceResponses.Catalog getCatalog() {
        List<MarketplaceResponses.City> cities = cityRepository.findByActiveTrueOrderByCityNameAsc().stream()
                .map(city -> new MarketplaceResponses.City(city.getId(), city.getCityName(), city.getStateOrProvince()))
                .toList();
        List<MarketplaceResponses.Animal> animals = animalCategoryRepository.findByActiveTrueOrderByIdAsc().stream()
                .map(this::toAnimal).toList();
        return new MarketplaceResponses.Catalog(cities, animals);
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.Area> getAreas(Long cityId) {
        City city = cityRepository.findById(cityId)
                .filter(City::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("City not found"));
        return areaRepository.findByCity_IdAndActiveTrueOrderByAreaNameAsc(city.getId()).stream()
                .map(area -> new MarketplaceResponses.Area(area.getId(), city.getId(), area.getAreaName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.Qasai> findQasais(Long cityId, Long areaId) {
        List<QasaiProfile> profiles = cityId == null
                ? qasaiProfileRepository.findByVerificationStatusAndUser_AccountStatusOrderByIdDesc(
                        VerificationStatus.APPROVED, AccountStatus.ACTIVE)
                : qasaiProfileRepository.findByVerificationStatusAndCity_IdAndUser_AccountStatusOrderByIdDesc(
                        VerificationStatus.APPROVED, cityId, AccountStatus.ACTIVE);
        return profiles.stream()
                .filter(profile -> areaId == null || profile.getArea() == null || areaId.equals(profile.getArea().getId()))
                .map(profile -> toQasai(profile, true))
                .toList();
    }

    @Transactional(readOnly = true)
    public MarketplaceResponses.QasaiDetail getQasai(Long qasaiId) {
        QasaiProfile profile = qasaiProfileRepository.findById(qasaiId)
                .filter(q -> q.getVerificationStatus() == VerificationStatus.APPROVED
                        && q.getUser().getAccountStatus() == AccountStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Verified Qasai not found"));
        List<MarketplaceResponses.Review> reviews = reviewRepository
                .findByQasai_IdAndVisibleTrueOrderByCreatedAtDesc(qasaiId).stream()
                .map(this::toReview)
                .toList();
        return new MarketplaceResponses.QasaiDetail(toQasai(profile, true), reviews);
    }

    @Transactional(readOnly = true)
    public MarketplaceResponses.CustomerDashboard getCustomerDashboard(Long userId) {
        CustomerProfile customer = getCustomerProfile(userId);
        List<Booking> bookings = bookingRepository.findByCustomer_IdOrderByCreatedAtDesc(customer.getId());
        long active = bookings.stream().filter(b -> b.getBookingStatus().holdsSlot()).count();
        long completed = bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED).count();
        return new MarketplaceResponses.CustomerDashboard(customer.getUser().getFullName(), bookings.size(), active,
                completed, bookings.stream().limit(5).map(this::toBooking).toList());
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.Booking> getCustomerBookings(Long userId) {
        CustomerProfile customer = getCustomerProfile(userId);
        return bookingRepository.findByCustomer_IdOrderByCreatedAtDesc(customer.getId()).stream()
                .map(this::toBooking).toList();
    }

    @Transactional
    public MarketplaceResponses.Booking createBooking(Long userId, MarketplaceRequests.CreateBooking request) {
        CustomerProfile customer = getCustomerProfile(userId);
        QasaiProfile qasai = qasaiProfileRepository.findByIdForUpdate(request.qasaiId())
                .filter(q -> q.getVerificationStatus() == VerificationStatus.APPROVED
                        && q.getUser().getAccountStatus() == AccountStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Verified Qasai not found"));
        QasaiAvailability slot = qasaiAvailabilityRepository.findByIdForUpdate(request.availabilityId())
                .orElseThrow(() -> new ResourceNotFoundException("Availability slot not found"));
        if (!slot.getQasai().getId().equals(qasai.getId()) || slot.getSlotStatus() != SlotStatus.AVAILABLE
                || !slot.getAvailableDate().equals(request.preferredDate())) {
            throw new SlotAlreadyBookedException("That time slot is no longer available");
        }
        if (request.preferredDate().isBefore(LocalDate.now())
                || (request.preferredDate().equals(LocalDate.now()) && !slot.getStartTime().isAfter(LocalTime.now()))) {
            throw new InvalidBookingException("Choose a future availability slot");
        }
        City city = cityRepository.findById(request.cityId())
                .filter(City::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("City not found"));
        Area area = areaRepository.findById(request.areaId())
                .filter(Area::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Area not found"));
        if (!area.getCity().getId().equals(city.getId()) || !qasai.getCity().getId().equals(city.getId())) {
            throw new InvalidBookingException("Selected Qasai and service area must be in the same city");
        }
        if (bookingRepository.existsByAvailability_IdAndBookingStatusIn(slot.getId(), BookingStatus.SLOT_HOLDING)) {
            throw new SlotAlreadyBookedException("That time slot has already been reserved");
        }

        Set<Long> categoryIds = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        List<BookingItem> items = new ArrayList<>();
        for (MarketplaceRequests.BookingLine line : request.items()) {
            if (!categoryIds.add(line.animalCategoryId())) {
                throw new InvalidBookingException("Each animal category can only be added once");
            }
            AnimalCategory category = animalCategoryRepository.findById(line.animalCategoryId())
                    .filter(AnimalCategory::isActive)
                    .orElseThrow(() -> new ResourceNotFoundException("Animal category not found"));
            QasaiAnimalPrice price = qasaiAnimalPriceRepository
                    .findByQasai_IdAndAnimalCategory_Id(qasai.getId(), category.getId())
                    .filter(QasaiAnimalPrice::isAvailable)
                    .orElseThrow(() -> new InvalidPriceException("This Qasai does not currently offer " + category.getAnimalName()));
            validatePrice(category.getId(), price.getServicePrice());
            BigDecimal subtotal = price.getServicePrice().multiply(BigDecimal.valueOf(line.quantity()));
            total = total.add(subtotal);
            BookingItem item = new BookingItem();
            item.setAnimalCategory(category);
            item.setAnimalNameSnapshot(category.getAnimalName());
            item.setQuantity(line.quantity());
            item.setUnitPrice(price.getServicePrice());
            item.setSubtotal(subtotal);
            items.add(item);
        }

        Booking booking = new Booking();
        booking.setBookingReference("QC-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT));
        booking.setCustomer(customer);
        booking.setQasai(qasai);
        booking.setBookingType(BookingType.DIRECT);
        booking.setCity(city);
        booking.setArea(area);
        booking.setServiceAddress(request.serviceAddress().trim());
        booking.setCustomerPhone(request.customerPhone().trim());
        booking.setPreferredDate(request.preferredDate());
        booking.setAvailability(slot);
        booking.setTotalAmount(total);
        booking.setPriceStatus(PriceStatus.FINAL);
        booking.setBookingStatus(BookingStatus.PENDING);
        booking.setCustomerNotes(blankToNull(request.customerNotes()));
        items.forEach(booking::addItem);
        booking = bookingRepository.save(booking);
        slot.setSlotStatus(SlotStatus.RESERVED);
        qasaiAvailabilityRepository.save(slot);
        saveStatusHistory(booking, null, BookingStatus.PENDING, userId, "Direct booking submitted");
        return toBooking(booking);
    }

    @Transactional
    public MarketplaceResponses.Booking cancelBooking(Long userId, Long bookingId, String reason) {
        CustomerProfile customer = getCustomerProfile(userId);
        Booking booking = getBookingForUpdate(bookingId);
        if (!booking.getCustomer().getId().equals(customer.getId())) {
            throw new ForbiddenException("You can only cancel your own bookings");
        }
        String cancellationReason = blankToNull(reason) == null ? "Cancelled by customer" : reason.trim();
        booking.setCancellationReason(cancellationReason);
        transition(booking, BookingStatus.CANCELLED, userId, cancellationReason);
        releaseSlot(booking, SlotStatus.AVAILABLE);
        return toBooking(booking);
    }

    @Transactional
    public MarketplaceResponses.Review createReview(Long userId, MarketplaceRequests.Review request) {
        CustomerProfile customer = getCustomerProfile(userId);
        Booking booking = getBookingForUpdate(request.bookingId());
        if (!booking.getCustomer().getId().equals(customer.getId())) {
            throw new ForbiddenException("You can only review your own bookings");
        }
        if (booking.getBookingStatus() != BookingStatus.COMPLETED || booking.getQasai() == null) {
            throw new InvalidBookingException("Only completed Qasai bookings can be reviewed");
        }
        if (reviewRepository.existsByBooking_Id(booking.getId())) {
            throw new InvalidBookingException("This booking already has a review");
        }
        Review review = new Review();
        review.setBooking(booking);
        review.setCustomer(customer);
        review.setQasai(booking.getQasai());
        review.setRating(request.rating());
        review.setReviewText(blankToNull(request.reviewText()));
        return toReview(reviewRepository.save(review));
    }

    @Transactional(readOnly = true)
    public MarketplaceResponses.QasaiDashboard getQasaiDashboard(Long userId) {
        QasaiProfile qasai = getQasaiProfile(userId, false);
        List<Booking> bookings = bookingRepository.findByQasai_IdOrderByCreatedAtDesc(qasai.getId());
        List<MarketplaceResponses.Availability> upcoming = qasaiAvailabilityRepository
                .findByQasai_IdOrderByAvailableDateAscStartTimeAsc(qasai.getId()).stream()
                .filter(slot -> !slot.getAvailableDate().isBefore(LocalDate.now()))
                .limit(10).map(this::toAvailability).toList();
        return new MarketplaceResponses.QasaiDashboard(qasai.getId(), qasai.getUser().getFullName(),
                qasai.getVerificationStatus(), qasai.getYearsOfExperience(),
                bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.PENDING).count(),
                bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.CONFIRMED).count(),
                bookings.stream().filter(b -> b.getBookingStatus() == BookingStatus.COMPLETED).count(),
                getPrices(qasai), upcoming);
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.Booking> getQasaiBookings(Long userId) {
        QasaiProfile qasai = getQasaiProfile(userId, false);
        return bookingRepository.findByQasai_IdOrderByCreatedAtDesc(qasai.getId()).stream()
                .map(this::toBooking).toList();
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.Availability> getQasaiAvailability(Long userId) {
        QasaiProfile qasai = getQasaiProfile(userId, false);
        return qasaiAvailabilityRepository.findByQasai_IdOrderByAvailableDateAscStartTimeAsc(qasai.getId()).stream()
                .filter(slot -> !slot.getAvailableDate().isBefore(LocalDate.now()))
                .map(this::toAvailability).toList();
    }

    @Transactional
    public MarketplaceResponses.Booking changeQasaiBookingStatus(Long userId, Long bookingId,
            MarketplaceRequests.BookingStatusChange request) {
        QasaiProfile qasai = getQasaiProfileForUpdate(userId, true);
        Booking booking = getBookingForUpdate(bookingId);
        if (booking.getQasai() == null || !booking.getQasai().getId().equals(qasai.getId())) {
            throw new ForbiddenException("This booking does not belong to your Qasai account");
        }
        BookingStatus target;
        String remarks;
        switch (request.action()) {
            case ACCEPT -> {
                target = BookingStatus.CONFIRMED;
                remarks = "Booking accepted by Qasai";
            }
            case REJECT -> {
                if (blankToNull(request.reason()) == null) {
                    throw new InvalidBookingException("Please provide a reason when rejecting a booking");
                }
                target = BookingStatus.REJECTED;
                remarks = request.reason().trim();
            }
            case COMPLETE -> {
                QasaiAvailability availability = booking.getAvailability();
                if (availability == null || booking.getPreferredDate().isAfter(LocalDate.now())
                        || (booking.getPreferredDate().equals(LocalDate.now())
                        && availability.getEndTime().isAfter(LocalTime.now()))) {
                    throw new InvalidBookingException("A booking can only be completed after its scheduled service time");
                }
                target = BookingStatus.COMPLETED;
                remarks = "Service marked complete by Qasai";
            }
            default -> throw new InvalidBookingException("Unsupported booking action");
        }
        if (target == BookingStatus.REJECTED) booking.setCancellationReason(remarks);
        transition(booking, target, userId, remarks);
        if (target == BookingStatus.REJECTED) releaseSlot(booking, SlotStatus.AVAILABLE);
        if (target == BookingStatus.COMPLETED) releaseSlot(booking, SlotStatus.BLOCKED);
        return toBooking(booking);
    }

    @Transactional
    public MarketplaceResponses.Availability addAvailability(Long userId, MarketplaceRequests.Availability request) {
        QasaiProfile qasai = getQasaiProfileForUpdate(userId, true);
        validateSlotTime(request.availableDate(), request.startTime(), request.endTime());
        if (qasaiAvailabilityRepository.existsOverlap(qasai.getId(), request.availableDate(),
                request.startTime(), request.endTime(), null)) {
            throw new InvalidBookingException("This availability overlaps an existing time slot");
        }
        QasaiAvailability slot = new QasaiAvailability();
        slot.setQasai(qasai);
        slot.setAvailableDate(request.availableDate());
        slot.setStartTime(request.startTime());
        slot.setEndTime(request.endTime());
        slot.setSlotStatus(SlotStatus.AVAILABLE);
        return toAvailability(qasaiAvailabilityRepository.save(slot));
    }

    @Transactional
    public MarketplaceResponses.Availability changeAvailabilityStatus(Long userId, Long slotId,
            MarketplaceRequests.AvailabilityStatus request) {
        QasaiProfile qasai = getQasaiProfileForUpdate(userId, true);
        QasaiAvailability slot = qasaiAvailabilityRepository.findByIdForUpdate(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Availability slot not found"));
        if (!slot.getQasai().getId().equals(qasai.getId())) {
            throw new ForbiddenException("This availability slot does not belong to your Qasai account");
        }
        if (request.status() == SlotStatus.RESERVED) {
            throw new InvalidBookingException("A slot can only be reserved by creating a booking");
        }
        if (request.status() == SlotStatus.BLOCKED
                && bookingRepository.existsByAvailability_IdAndBookingStatusIn(slotId, BookingStatus.SLOT_HOLDING)) {
            throw new InvalidBookingException("A slot with an active booking cannot be blocked");
        }
        slot.setSlotStatus(request.status());
        return toAvailability(qasaiAvailabilityRepository.save(slot));
    }

    @Transactional
    public MarketplaceResponses.Price setQasaiPrice(Long userId, Long categoryId, MarketplaceRequests.ServicePrice request) {
        QasaiProfile qasai = getQasaiProfileForUpdate(userId, true);
        AnimalCategory category = getAnimal(categoryId);
        validatePrice(categoryId, request.servicePrice());
        QasaiAnimalPrice price = qasaiAnimalPriceRepository.findByQasai_IdAndAnimalCategory_Id(qasai.getId(), categoryId)
                .orElseGet(QasaiAnimalPrice::new);
        price.setQasai(qasai);
        price.setAnimalCategory(category);
        price.setServicePrice(request.servicePrice());
        price.setAvailable(request.available());
        qasaiAnimalPriceRepository.save(price);
        return toPrice(price);
    }

    @Transactional(readOnly = true)
    public MarketplaceResponses.AdminDashboard getAdminDashboard() {
        long activeBookings = bookingRepository.countByBookingStatus(BookingStatus.PENDING)
                + bookingRepository.countByBookingStatus(BookingStatus.ACCEPTED)
                + bookingRepository.countByBookingStatus(BookingStatus.ASSIGNED)
                + bookingRepository.countByBookingStatus(BookingStatus.CONFIRMED);
        return new MarketplaceResponses.AdminDashboard(userRepository.count(),
                qasaiProfileRepository.countByVerificationStatus(VerificationStatus.PENDING),
                bookingRepository.count(), activeBookings,
                bookingRepository.countByBookingStatus(BookingStatus.COMPLETED), reviewRepository.count());
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.Qasai> getPendingQasai() {
        return qasaiProfileRepository.findByVerificationStatusAndUser_AccountStatusOrderByIdDesc(
                        VerificationStatus.PENDING, AccountStatus.ACTIVE).stream()
                .map(profile -> toQasai(profile, false)).toList();
    }

    @Transactional
    public MarketplaceResponses.Qasai verifyQasai(Long userId, Long qasaiId, MarketplaceRequests.Verification request) {
        QasaiProfile qasai = qasaiProfileRepository.findByIdForUpdate(qasaiId)
                .orElseThrow(() -> new ResourceNotFoundException("Qasai profile not found"));
        VerificationStatus target = request.status();
        if (target != VerificationStatus.APPROVED && target != VerificationStatus.REJECTED
                && target != VerificationStatus.SUSPENDED) {
            throw new ValidationException("Verification status must be APPROVED, REJECTED, or SUSPENDED");
        }
        if (target == VerificationStatus.REJECTED && blankToNull(request.reason()) == null) {
            throw new ValidationException("A rejection reason is required");
        }
        if (target == VerificationStatus.SUSPENDED && qasai.getVerificationStatus() != VerificationStatus.APPROVED) {
            throw new ValidationException("Only an approved Qasai can be suspended");
        }
        if (target != VerificationStatus.SUSPENDED && qasai.getVerificationStatus() == VerificationStatus.APPROVED) {
            throw new ValidationException("This Qasai profile has already been reviewed");
        }
        qasai.setVerificationStatus(target);
        qasai.setRejectionReason(target == VerificationStatus.REJECTED ? request.reason().trim() : null);
        qasai.setApprovedAt(target == VerificationStatus.APPROVED ? LocalDateTime.now() : qasai.getApprovedAt());
        qasaiProfileRepository.save(qasai);
        return toQasai(qasai, false);
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.Booking> getAllBookings() {
        return bookingRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::toBooking).toList();
    }

    @Transactional(readOnly = true)
    public List<MarketplaceResponses.AdminPriceLimit> getPriceLimits() {
        return adminPriceLimitRepository.findAll().stream()
                .map(limit -> new MarketplaceResponses.AdminPriceLimit(limit.getAnimalCategory().getId(),
                        limit.getAnimalCategory().getAnimalName(), limit.getAnimalCategory().getUrduName(),
                        limit.getMinimumPrice(), limit.getMaximumPrice(), limit.isActive()))
                .toList();
    }

    @Transactional
    public MarketplaceResponses.AdminPriceLimit setPriceLimit(Long categoryId, MarketplaceRequests.PriceLimit request) {
        AnimalCategory category = getAnimal(categoryId);
        if (request.minimumPrice().compareTo(request.maximumPrice()) > 0) {
            throw new ValidationException("Minimum price cannot be greater than maximum price");
        }
        AdminPriceLimit limit = adminPriceLimitRepository.findByAnimalCategory_Id(categoryId)
                .orElseGet(AdminPriceLimit::new);
        limit.setAnimalCategory(category);
        limit.setMinimumPrice(request.minimumPrice());
        limit.setMaximumPrice(request.maximumPrice());
        limit.setActive(request.active());
        limit = adminPriceLimitRepository.save(limit);
        return new MarketplaceResponses.AdminPriceLimit(categoryId, category.getAnimalName(), category.getUrduName(),
                limit.getMinimumPrice(), limit.getMaximumPrice(), limit.isActive());
    }

    private CustomerProfile getCustomerProfile(Long userId) {
        return customerProfileRepository.findByUser_Id(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer profile not found"));
    }

    private QasaiProfile getQasaiProfile(Long userId, boolean requireApproved) {
        QasaiProfile qasai = qasaiProfileRepository.findByUser_Id(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Qasai profile not found"));
        if (requireApproved && qasai.getVerificationStatus() != VerificationStatus.APPROVED) {
            throw new ForbiddenException("Your Qasai profile must be approved before using this feature");
        }
        return qasai;
    }

    private QasaiProfile getQasaiProfileForUpdate(Long userId, boolean requireApproved) {
        QasaiProfile qasai = qasaiProfileRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Qasai profile not found"));
        if (requireApproved && qasai.getVerificationStatus() != VerificationStatus.APPROVED) {
            throw new ForbiddenException("Your Qasai profile must be approved before using this feature");
        }
        return qasai;
    }

    private Booking getBookingForUpdate(Long bookingId) {
        return bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }

    private AnimalCategory getAnimal(Long id) {
        return animalCategoryRepository.findById(id).filter(AnimalCategory::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Animal category not found"));
    }

    private void validatePrice(Long categoryId, BigDecimal price) {
        AdminPriceLimit limit = adminPriceLimitRepository.findByAnimalCategory_Id(categoryId)
                .filter(AdminPriceLimit::isActive)
                .orElseThrow(() -> new InvalidPriceException("An active platform price range is not configured for this animal"));
        if (price.compareTo(limit.getMinimumPrice()) < 0 || price.compareTo(limit.getMaximumPrice()) > 0) {
            throw new InvalidPriceException("Price must be between PKR " + limit.getMinimumPrice()
                    + " and PKR " + limit.getMaximumPrice());
        }
    }

    private void validateSlotTime(LocalDate date, LocalTime start, LocalTime end) {
        if (!end.isAfter(start)) throw new ValidationException("End time must be later than start time");
        if (date.isBefore(LocalDate.now()) || (date.equals(LocalDate.now()) && !start.isAfter(LocalTime.now()))) {
            throw new ValidationException("Availability must start in the future");
        }
    }

    private void transition(Booking booking, BookingStatus target, Long userId, String remarks) {
        BookingStatus previous = booking.getBookingStatus();
        if (!previous.canTransitionTo(target)) {
            throw new InvalidBookingException("Booking cannot move from " + previous + " to " + target);
        }
        booking.setBookingStatus(target);
        bookingRepository.save(booking);
        saveStatusHistory(booking, previous, target, userId, remarks);
    }

    private void saveStatusHistory(Booking booking, BookingStatus previous, BookingStatus next, Long userId, String remarks) {
        BookingStatusHistory history = new BookingStatusHistory();
        history.setBooking(booking);
        history.setPreviousStatus(previous);
        history.setNewStatus(next);
        history.setChangedBy(userRepository.getReferenceById(userId));
        history.setRemarks(remarks);
        history.setCreatedAt(LocalDateTime.now());
        bookingStatusHistoryRepository.save(history);
    }

    private void releaseSlot(Booking booking, SlotStatus status) {
        if (booking.getAvailability() != null) {
            QasaiAvailability slot = qasaiAvailabilityRepository.findByIdForUpdate(booking.getAvailability().getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Booking availability slot not found"));
            if (slot.getSlotStatus() == SlotStatus.RESERVED) {
                slot.setSlotStatus(status);
                qasaiAvailabilityRepository.save(slot);
            }
        }
    }

    private List<MarketplaceResponses.Price> getPrices(QasaiProfile qasai) {
        return qasaiAnimalPriceRepository.findByQasai_Id(qasai.getId()).stream()
                .map(this::toPrice).toList();
    }

    private MarketplaceResponses.Price toPrice(QasaiAnimalPrice price) {
        AdminPriceLimit limit = adminPriceLimitRepository.findByAnimalCategory_Id(price.getAnimalCategory().getId())
                .filter(AdminPriceLimit::isActive).orElse(null);
        return new MarketplaceResponses.Price(price.getAnimalCategory().getId(), price.getAnimalCategory().getAnimalName(),
                price.getAnimalCategory().getUrduName(), price.getServicePrice(),
                limit == null ? null : limit.getMinimumPrice(), limit == null ? null : limit.getMaximumPrice(),
                price.isAvailable());
    }

    private MarketplaceResponses.Qasai toQasai(QasaiProfile qasai, boolean includeAvailability) {
        List<MarketplaceResponses.Availability> availability = includeAvailability
                ? qasaiAvailabilityRepository.findByQasai_IdAndSlotStatusAndAvailableDateGreaterThanEqualOrderByAvailableDateAscStartTimeAsc(
                        qasai.getId(), SlotStatus.AVAILABLE, LocalDate.now()).stream().limit(10)
                        .map(this::toAvailability).toList()
                : List.of();
        return new MarketplaceResponses.Qasai(qasai.getId(), qasai.getUser().getFullName(),
                qasai.getUser().getPhoneNumber(), qasai.getCity().getCityName(),
                qasai.getArea() == null ? null : qasai.getArea().getAreaName(), qasai.getYearsOfExperience(),
                qasai.getProfessionalDescription(), qasai.getVerificationStatus(),
                reviewRepository.averageRating(qasai.getId()), reviewRepository.countByQasai_IdAndVisibleTrue(qasai.getId()),
                getPrices(qasai), availability);
    }


    private MarketplaceResponses.Animal toAnimal(AnimalCategory animal) {
        return new MarketplaceResponses.Animal(animal.getId(), animal.getAnimalName(), animal.getAnimalName(),
                animal.getUrduName(), animal.getDescription());
    }

    private MarketplaceResponses.Availability toAvailability(QasaiAvailability slot) {
        return new MarketplaceResponses.Availability(slot.getId(), slot.getAvailableDate(), slot.getStartTime(),
                slot.getEndTime(), slot.getSlotStatus());
    }

    private MarketplaceResponses.Review toReview(Review review) {
        return new MarketplaceResponses.Review(review.getId(), review.getCustomer().getUser().getFullName(),
                review.getRating(), review.getReviewText(), review.getCreatedAt());
    }

    private MarketplaceResponses.Booking toBooking(Booking booking) {
        QasaiAvailability slot = booking.getAvailability();
        List<MarketplaceResponses.BookingItem> items = booking.getItems().stream()
                .map(item -> new MarketplaceResponses.BookingItem(item.getAnimalCategory().getId(),
                        item.getAnimalNameSnapshot(), item.getQuantity(), item.getUnitPrice(), item.getSubtotal()))
                .toList();
        return new MarketplaceResponses.Booking(booking.getId(), booking.getBookingReference(), booking.getBookingType(),
                booking.getBookingStatus(), booking.getPreferredDate(), slot == null ? null : slot.getStartTime(),
                slot == null ? null : slot.getEndTime(), booking.getCustomer().getUser().getFullName(),
                booking.getCustomerPhone(), booking.getQasai() == null ? null : booking.getQasai().getUser().getFullName(),
                booking.getCity().getCityName(), booking.getArea().getAreaName(), booking.getServiceAddress(),
                booking.getTotalAmount(), booking.getCustomerNotes(), booking.getCancellationReason(), booking.getCreatedAt(),
                items, reviewRepository.existsByBooking_Id(booking.getId()));
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
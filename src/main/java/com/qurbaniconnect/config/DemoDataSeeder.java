package com.qurbaniconnect.config;

import com.qurbaniconnect.entity.*;
import com.qurbaniconnect.enums.RoleName;
import com.qurbaniconnect.enums.SlotStatus;
import com.qurbaniconnect.enums.VerificationStatus;
import com.qurbaniconnect.repository.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev")
@RequiredArgsConstructor
@Slf4j
public class DemoDataSeeder implements ApplicationRunner {
    private static final String DEMO_PASSWORD = "DemoPass123!";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final CustomerProfileRepository customerProfileRepository;
    private final QasaiProfileRepository qasaiProfileRepository;
    private final CityRepository cityRepository;
    private final AreaRepository areaRepository;
    private final AnimalCategoryRepository animalCategoryRepository;
    private final QasaiAnimalPriceRepository qasaiAnimalPriceRepository;
    private final QasaiAvailabilityRepository qasaiAvailabilityRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        City karachi = requireCity("Karachi", "Sindh");
        City lahore = requireCity("Lahore", "Punjab");
        City islamabad = requireCity("Islamabad", "Islamabad Capital Territory");

        createCustomer("Demo Customer", "demo.customer@qurbaniconnect.test", "03009990001",
                karachi, requireArea(karachi, "Gulshan-e-Iqbal"));

        Map<String, AnimalCategory> categories = animalCategoryRepository.findByActiveTrueOrderByIdAsc().stream()
                .collect(java.util.stream.Collectors.toMap(category -> category.getAnimalName().toUpperCase(), category -> category));
        createApprovedQasai("Ahmed Demo Qasai", "demo.qasai.ahmed@qurbaniconnect.test", "03009990002",
                "42101-2345678-1", karachi, requireArea(karachi, "Gulshan-e-Iqbal"), 8,
                "Experienced Qasai offering goat, sheep, cow, bull, and camel services.", categories,
                Map.of("GOAT", price("3000"), "SHEEP", price("3200"), "COW", price("10000"),
                        "BULL", price("11000"), "CAMEL", price("20000")));
        createApprovedQasai("Bilal Demo Qasai", "demo.qasai.bilal@qurbaniconnect.test", "03009990003",
                "35202-3456789-2", lahore, requireArea(lahore, "Gulberg"), 5,
                "Local Qasai with flexible appointment times and transparent service rates.", categories,
                Map.of("GOAT", price("3500"), "SHEEP", price("3800"), "COW", price("12000"),
                        "BULL", price("12500"), "CAMEL", price("24000")));
        createPendingQasai("Saad Demo Qasai", "demo.qasai.pending@qurbaniconnect.test", "03009990004",
                "61101-4567890-3", islamabad, requireArea(islamabad, "F-10"));
    }

    private void createCustomer(String name, String email, String phone, City city, Area area) {
        User user = createUser(name, email, phone, RoleName.ROLE_CUSTOMER);
        if (user == null) return;

        CustomerProfile profile = new CustomerProfile();
        profile.setUser(user);
        profile.setCity(city);
        profile.setArea(area);
        profile.setCompleteAddress(area.getAreaName() + ", " + city.getCityName());
        customerProfileRepository.save(profile);
        log.info("[DemoData] Created demo customer account {}", email);
    }

    private void createApprovedQasai(String name, String email, String phone, String cnic, City city, Area area,
                                     int experience, String description, Map<String, AnimalCategory> categories,
                                     Map<String, BigDecimal> prices) {
        User user = createUser(name, email, phone, RoleName.ROLE_QASAI);
        if (user == null) return;

        QasaiProfile profile = createQasaiProfile(user, cnic, city, area, experience, description,
                VerificationStatus.APPROVED);
        profile.setApprovedAt(LocalDateTime.now());
        qasaiProfileRepository.save(profile);
        for (Map.Entry<String, BigDecimal> entry : prices.entrySet()) {
            AnimalCategory category = Optional.ofNullable(categories.get(entry.getKey()))
                    .orElseThrow(() -> new IllegalStateException("Missing animal category " + entry.getKey()));
            QasaiAnimalPrice qasaiPrice = new QasaiAnimalPrice();
            qasaiPrice.setQasai(profile);
            qasaiPrice.setAnimalCategory(category);
            qasaiPrice.setServicePrice(entry.getValue());
            qasaiPrice.setAvailable(true);
            qasaiAnimalPriceRepository.save(qasaiPrice);
        }
        createAvailability(profile);
        log.info("[DemoData] Created approved demo Qasai account {} with rates and availability", email);
    }

    private void createPendingQasai(String name, String email, String phone, String cnic, City city, Area area) {
        User user = createUser(name, email, phone, RoleName.ROLE_QASAI);
        if (user == null) return;

        createQasaiProfile(user, cnic, city, area, 3,
                "Demo profile awaiting administrator verification.", VerificationStatus.PENDING);
        log.info("[DemoData] Created pending demo Qasai account {}", email);
    }

    private QasaiProfile createQasaiProfile(User user, String cnic, City city, Area area, int experience,
                                            String description, VerificationStatus status) {
        QasaiProfile profile = new QasaiProfile();
        profile.setUser(user);
        profile.setCity(city);
        profile.setArea(area);
        profile.setCnicNumber(cnic);
        profile.setYearsOfExperience(experience);
        profile.setProfessionalDescription(description);
        profile.setVerificationStatus(status);
        return qasaiProfileRepository.save(profile);
    }

    private void createAvailability(QasaiProfile profile) {
        LocalDate firstDate = LocalDate.now().plusDays(7);
        for (int day = 0; day < 3; day++) {
            createSlot(profile, firstDate.plusDays(day), LocalTime.of(9, 0), LocalTime.of(12, 0));
            createSlot(profile, firstDate.plusDays(day), LocalTime.of(14, 0), LocalTime.of(17, 0));
        }
    }

    private void createSlot(QasaiProfile profile, LocalDate date, LocalTime start, LocalTime end) {
        QasaiAvailability slot = new QasaiAvailability();
        slot.setQasai(profile);
        slot.setAvailableDate(date);
        slot.setStartTime(start);
        slot.setEndTime(end);
        slot.setSlotStatus(SlotStatus.AVAILABLE);
        qasaiAvailabilityRepository.save(slot);
    }

    private User createUser(String name, String email, String phone, RoleName roleName) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            log.info("[DemoData] Demo account already exists; preserving {}", email);
            return null;
        }
        if (userRepository.existsByPhoneNumber(phone)) {
            log.warn("[DemoData] Demo account {} not created because its phone number is already in use", email);
            return null;
        }

        User user = new User();
        user.setFullName(name);
        user.setEmail(email);
        user.setPhoneNumber(phone);
        user.setPassword(passwordEncoder.encode(DEMO_PASSWORD));
        user.setEmailVerified(true);
        user.setPhoneVerified(true);
        user.getRoles().add(roleRepository.findByRoleName(roleName)
                .orElseThrow(() -> new IllegalStateException("Missing role " + roleName)));
        return userRepository.save(user);
    }

    private City requireCity(String name, String province) {
        return cityRepository.findByActiveTrueOrderByCityNameAsc().stream()
                .filter(city -> city.getCityName().equalsIgnoreCase(name)
                        && city.getStateOrProvince().equalsIgnoreCase(province))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing demo city " + name));
    }

    private Area requireArea(City city, String name) {
        return areaRepository.findByCity_IdAndActiveTrueOrderByAreaNameAsc(city.getId()).stream()
                .filter(area -> area.getAreaName().equalsIgnoreCase(name))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing demo area " + name + " in " + city.getCityName()));
    }

    private BigDecimal price(String value) {
        return new BigDecimal(value);
    }
}
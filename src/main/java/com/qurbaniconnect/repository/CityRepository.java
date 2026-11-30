package com.qurbaniconnect.repository;

import com.qurbaniconnect.entity.*;
import com.qurbaniconnect.enums.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.*;
import jakarta.persistence.LockModeType;
import java.util.*;
import java.time.*;

public interface CityRepository extends JpaRepository<City, Long> {
    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN TRUE ELSE FALSE END FROM City c WHERE LOWER(c.cityName) = LOWER(:cityName) AND LOWER(c.stateOrProvince) = LOWER(:state)")
    boolean existsByCityNameIgnoreCaseAndStateOrProvinceIgnoreCase(@Param("cityName") String cityName, @Param("state") String state);
    List<City> findByActiveTrueOrderByCityNameAsc();
}

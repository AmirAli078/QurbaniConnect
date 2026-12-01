package com.qurbaniconnect.repository;

import com.qurbaniconnect.entity.*;
import com.qurbaniconnect.enums.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.*;
import jakarta.persistence.LockModeType;
import java.util.*;
import java.time.*;

public interface QasaiProfileRepository extends JpaRepository<QasaiProfile, Long> {
    Optional<QasaiProfile> findByUser_Id(Long userId);
    boolean existsByCnicNumber(String cnicNumber);
    Page<QasaiProfile> findByVerificationStatus(VerificationStatus status, Pageable pageable);
    List<QasaiProfile> findByVerificationStatusAndUser_AccountStatusOrderByIdDesc(VerificationStatus status, AccountStatus accountStatus);
    List<QasaiProfile> findByVerificationStatusAndCity_IdAndUser_AccountStatusOrderByIdDesc(VerificationStatus status, Long cityId, AccountStatus accountStatus);
    long countByVerificationStatus(VerificationStatus status);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from QasaiProfile q where q.id = :id")
    Optional<QasaiProfile> findByIdForUpdate(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from QasaiProfile q where q.user.id = :userId")
    Optional<QasaiProfile> findByUserIdForUpdate(@Param("userId") Long userId);
}

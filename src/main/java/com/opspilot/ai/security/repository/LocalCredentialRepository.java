package com.opspilot.ai.security.repository;

import com.opspilot.ai.security.model.LocalCredential;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LocalCredentialRepository
        extends JpaRepository<LocalCredential, Long> {

    @EntityGraph(attributePaths = {"user"})
    Optional<LocalCredential> findWithUserByUserId(Long userId);

    @EntityGraph(attributePaths = {"user"})
    Optional<LocalCredential> findWithUserByUser_Email(String email);


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT lc FROM LocalCredential lc WHERE lc.userId = :userId")
    Optional<LocalCredential> findByUserIdForUpdate(
            @Param("userId") Long userId
    );
}


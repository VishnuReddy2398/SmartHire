package com.smarthire.candidate.repository;

import com.smarthire.candidate.entity.CandidateProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CandidateProfileRepository extends JpaRepository<CandidateProfile, UUID> {
    Optional<CandidateProfile> findByUserId(UUID userId);
    Optional<CandidateProfile> findByEmail(String email);
    boolean existsByUserId(UUID userId);
}

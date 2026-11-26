package com.smarthire.candidate.repository;

import com.smarthire.candidate.entity.CandidateProfile;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CandidateProfileRepository extends JpaRepository<CandidateProfile, UUID> {
    // Eagerly fetch experiences in a single SQL JOIN to eliminate N+1 lazy queries when OSIV is disabled.
    @EntityGraph(attributePaths = "experiences")
    Optional<CandidateProfile> findByUserId(UUID userId);

    @Override
    @EntityGraph(attributePaths = "experiences")
    Optional<CandidateProfile> findById(UUID id);

    Optional<CandidateProfile> findByEmail(String email);
    boolean existsByUserId(UUID userId);
}

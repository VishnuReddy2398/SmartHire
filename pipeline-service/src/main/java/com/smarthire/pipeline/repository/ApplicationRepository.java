package com.smarthire.pipeline.repository;

import com.smarthire.pipeline.entity.Application;
import com.smarthire.pipeline.entity.ApplicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApplicationRepository extends JpaRepository<Application, UUID> {
    Optional<Application> findByJobIdAndCandidateId(UUID jobId, UUID candidateId);
    Page<Application> findByJobId(UUID jobId, Pageable pageable);
    Page<Application> findByJobIdAndCompanyId(UUID jobId, UUID companyId, Pageable pageable);
    Page<Application> findByCompanyId(UUID companyId, Pageable pageable);
    Page<Application> findByCandidateId(UUID candidateId, Pageable pageable);
    Page<Application> findByCompanyIdAndStatus(UUID companyId, ApplicationStatus status, Pageable pageable);
    boolean existsByJobIdAndCandidateId(UUID jobId, UUID candidateId);
}

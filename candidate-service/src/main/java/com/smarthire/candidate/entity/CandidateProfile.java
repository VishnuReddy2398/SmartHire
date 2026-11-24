package com.smarthire.candidate.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "candidate_profiles", indexes = {
        @Index(name = "idx_candidate_user", columnList = "user_id", unique = true),
        @Index(name = "idx_candidate_email", columnList = "email")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CandidateProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(nullable = false, length = 150)
    private String email;

    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 80)
    private String lastName;

    @Column(length = 30)
    private String phone;

    @Column(length = 200)
    private String headline;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(name = "skills", columnDefinition = "TEXT")
    private String skills; // comma separated list of extracted/entered skills

    @Column(name = "experience_years")
    private Integer experienceYears;

    @Column(name = "current_location", length = 120)
    private String currentLocation;

    @Column(name = "preferred_locations", length = 300)
    private String preferredLocations;

    @Builder.Default
    @Column(name = "open_to_relocation", nullable = false)
    private boolean openToRelocation = true;

    @Column(name = "linkedin_url", length = 250)
    private String linkedinUrl;

    @Column(name = "github_url", length = 250)
    private String githubUrl;

    @Column(name = "resume_file_key", length = 300)
    private String resumeFileKey;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "profile_visibility", nullable = false, length = 30)
    private ProfileVisibility profileVisibility = ProfileVisibility.RECRUITER_ONLY;

    @OneToMany(mappedBy = "profile", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<WorkExperience> experiences = new ArrayList<>();

    @Version
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false, nullable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}

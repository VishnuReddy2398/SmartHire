package com.smarthire.auth.dto;

import com.smarthire.auth.entity.Role;
import java.time.Instant;
import java.util.UUID;

public record UserDto(
        UUID id,
        String email,
        String firstName,
        String lastName,
        Role role,
        UUID companyId,
        boolean enabled,
        Instant createdAt
) {}

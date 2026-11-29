package com.lil.safetagv2reviewservice.models;

import java.time.LocalDateTime;
import java.util.UUID;

public record PublicReviewResponseDTO(
        UUID id,
        String comment,
        LocalDateTime createdAt
) {}

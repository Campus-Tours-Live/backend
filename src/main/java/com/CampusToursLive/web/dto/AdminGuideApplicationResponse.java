package com.CampusToursLive.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * One row of GET /admin/guides. Deliberately limited to what an admin needs to decide an
 * application; no other account or profile data belongs here.
 */
@Schema(
        name = "AdminGuideApplicationResponse",
        description = "A guide application, with only the details needed to decide it.")
public record AdminGuideApplicationResponse(
        @Schema(
                        description =
                                "The guide's user id. Use it with POST"
                                        + " /admin/guides/{userId}/decision.",
                        example = "a1a2c3d4-0000-4000-8000-000000000001",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String userId,
        @Schema(
                        description = "The applicant's display name.",
                        example = "Maya Chen",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String displayName,
        @Schema(
                        description = "The applicant's account email.",
                        example = "maya@example.com",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                String email,
        @Schema(
                        description = "Guide application status.",
                        example = "PENDING",
                        allowableValues = {"PENDING", "VERIFIED", "REJECTED"},
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String status,
        @Schema(
                        description = "When the application was submitted (UTC).",
                        example = "2026-11-20T18:30:00Z",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Instant submittedAt,
        @Schema(
                        description =
                                "Universities submitted for verification. Ones the guide added"
                                        + " without submitting are left out.",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<AdminGuideApplicationUniversity> universities) {}

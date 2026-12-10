package com.CampusToursLive.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A university on a guide application (GET /admin/guides). */
@Schema(
        name = "AdminGuideApplicationUniversity",
        description = "A university the guide submitted for verification.")
public record AdminGuideApplicationUniversity(
        @Schema(
                        description = "University id.",
                        example = "c1a2c3d4-0000-4000-8000-000000000003",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String universityId,
        @Schema(
                        description = "University name.",
                        example = "University of Michigan",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String name,
        @Schema(
                        description = "School email given for verification.",
                        example = "maya@umich.edu",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                String schoolEmail,
        @Schema(
                        description = "Degree.",
                        example = "Bachelor's Degree",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                String degree,
        @Schema(
                        description = "Major.",
                        example = "History",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                String major,
        @Schema(
                        description = "Verification status at this university.",
                        example = "PENDING",
                        allowableValues = {"PENDING", "VERIFIED", "REJECTED", "EXPIRED"},
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String verificationStatus) {}

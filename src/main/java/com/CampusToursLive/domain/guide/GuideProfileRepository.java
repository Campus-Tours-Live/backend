package com.CampusToursLive.domain.guide;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GuideProfileRepository extends JpaRepository<GuideProfileEntity, UUID> {
    Optional<GuideProfileEntity> findByUserId(UUID userId);

    /**
     * Guide applications by status, excluding deleted accounts. With {@code
     * requirePendingUniversity}, only those with a PENDING university, which an admin decision
     * needs.
     */
    @Query(
            """
            select g from GuideProfileEntity g
             where g.status = :status
               and exists (
                   select 1 from UserEntity u
                    where u.id = g.userId
                      and u.deletedAt is null
                      and u.accountStatus <>
                              com.CampusToursLive.domain.user.AccountStatus.DELETED)
               and (:requirePendingUniversity = false
                    or exists (
                        select 1 from GuideUniversityEntity gu
                         where gu.guideProfileId = g.id
                           and gu.verificationStatus =
                                   com.CampusToursLive.domain.guide.GuideVerificationStatus.PENDING))
            """)
    Page<GuideProfileEntity> findApplications(
            @Param("status") GuideStatus status,
            @Param("requirePendingUniversity") boolean requirePendingUniversity,
            Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            """
            update GuideProfileEntity g
               set g.status = com.CampusToursLive.domain.guide.GuideStatus.VERIFIED,
                   g.approvedAt = :approvedAt
             where g.id = :id
               and g.status = com.CampusToursLive.domain.guide.GuideStatus.PENDING
            """)
    int approveIfPending(@Param("id") UUID id, @Param("approvedAt") Instant approvedAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            """
            update GuideProfileEntity g
               set g.status = com.CampusToursLive.domain.guide.GuideStatus.REJECTED
             where g.id = :id
               and g.status = com.CampusToursLive.domain.guide.GuideStatus.PENDING
            """)
    int rejectIfPending(@Param("id") UUID id);
}

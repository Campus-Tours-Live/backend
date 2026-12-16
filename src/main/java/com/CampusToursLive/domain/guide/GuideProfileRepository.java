package com.CampusToursLive.domain.guide;

import java.time.Instant;
import java.util.List;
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

    /**
     * Recompute {@code avg_rating} / {@code review_count} for one guide from the source of truth —
     * its PUBLISHED reviews. Call inside the review-write transaction.
     *
     * <p><b>Locks the row first (CTL-139).</b> Under READ COMMITTED a single {@code UPDATE … SET x
     * = (SELECT … FROM reviews)} that waits on a concurrent writer's row lock re-applies with its
     * original statement snapshot, so its sub-selects miss the other transaction's review and the
     * aggregate undercounts. Taking a row lock ({@code FOR NO KEY UPDATE}, see {@link
     * #lockForRatingRecompute}) in a separate statement means the recompute statement starts only
     * after any concurrent review writer has committed, so it sees that review. Lock order is
     * always guide then offering (both review writers recompute in that order), and the lock mode
     * does not conflict with the foreign-key locks the review INSERT already holds, so two writers
     * cannot deadlock on these rows.
     */
    default void recomputeRatingAggregate(UUID guideId) {
        lockForRatingRecompute(guideId);
        updateRatingAggregate(guideId);
    }

    /**
     * Row lock for {@link #recomputeRatingAggregate}; not meant to be called on its own. {@code FOR
     * NO KEY UPDATE}, not {@code FOR UPDATE}: the review INSERT that precedes the recompute already
     * holds a foreign-key {@code KEY SHARE} lock on this row, and {@code FOR UPDATE} conflicts with
     * another writer's {@code KEY SHARE}, so two writers that both inserted first would deadlock.
     * {@code FOR NO KEY UPDATE} is compatible with {@code KEY SHARE} yet still conflicts with
     * itself, so the recomputes are still serialized (CTL-139 review follow-up).
     */
    @Query(
            value = "SELECT 1 FROM guide_profiles WHERE id = :guideId FOR NO KEY UPDATE",
            nativeQuery = true)
    List<Integer> lockForRatingRecompute(@Param("guideId") UUID guideId);

    /**
     * The recompute statement; call {@link #recomputeRatingAggregate}, which locks the row first.
     */
    @Modifying
    @Query(
            value =
                    "UPDATE guide_profiles SET"
                            + " avg_rating = COALESCE((SELECT AVG(overall_rating) FROM reviews WHERE"
                            + " guide_id = :guideId AND status = 'PUBLISHED'), 0),"
                            + " review_count = (SELECT COUNT(*) FROM reviews WHERE guide_id = :guideId"
                            + " AND status = 'PUBLISHED')"
                            + " WHERE id = :guideId",
            nativeQuery = true)
    void updateRatingAggregate(@Param("guideId") UUID guideId);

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

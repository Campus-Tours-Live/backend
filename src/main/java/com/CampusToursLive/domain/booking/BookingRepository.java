package com.CampusToursLive.domain.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<BookingEntity, UUID> {

    /** Bounded claim; concurrent schedulers skip rows already owned by another transaction. */
    @Query(
            value =
                    "SELECT * FROM bookings WHERE status = 'PENDING_GUIDE_ACCEPTANCE' "
                            + "AND guide_response_deadline_at <= :now "
                            + "ORDER BY guide_response_deadline_at, id LIMIT 100 FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<BookingEntity> claimExpiredGuideRequests(@Param("now") Instant now);

    /**
     * Next confirmed tour: the single soonest CONFIRMED booking for a participant that has not yet
     * started. Used for the "Next Tour" card on the participant dashboard.
     */
    Optional<BookingEntity>
            findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                    UUID participantUserId, BookingStatus status, Instant after);

    /**
     * Upcoming bookings: all active-lifecycle bookings for a participant that have not yet started,
     * ordered chronologically. Callers pass the statuses they consider "upcoming" (e.g. CONFIRMED +
     * PENDING_GUIDE_ACCEPTANCE + PENDING_PAYMENT_AUTH).
     */
    List<BookingEntity>
            findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                    UUID participantUserId, List<BookingStatus> statuses, Instant after);

    /**
     * Count bookings in any of the given statuses for a participant. Used to compute the
     * pending-actions counts (payments to finish, waiting for guide).
     */
    long countByParticipantUserIdAndStatusIn(UUID participantUserId, List<BookingStatus> statuses);

    /** A participant's own booking — scopes every write so users can only touch their own rows. */
    Optional<BookingEntity> findByIdAndParticipantUserId(UUID id, UUID participantUserId);

    /** One cart item: the participant's own booking in a given status (cart = status DRAFT). */
    Optional<BookingEntity> findByIdAndParticipantUserIdAndStatus(
            UUID id, UUID participantUserId, BookingStatus status);

    /**
     * An existing cart item for the same tour and start time — the idempotency key for add-to-cart
     * (participant + offering + scheduledStartAt + status DRAFT). Re-adding returns this row rather
     * than inserting a duplicate (CTL-83). {@code findFirst ... OrderByCreatedAtAsc} so a duplicate
     * left over from before add-to-cart was serialized resolves to the oldest row instead of
     * failing with a non-unique result.
     */
    Optional<BookingEntity>
            findFirstByParticipantUserIdAndTourOfferingIdAndScheduledStartAtAndStatusOrderByCreatedAtAsc(
                    UUID participantUserId,
                    UUID tourOfferingId,
                    Instant scheduledStartAt,
                    BookingStatus status);

    /** All of a participant's bookings in one status, oldest first (cart listing / checkout). */
    List<BookingEntity> findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
            UUID participantUserId, BookingStatus status);

    /** Cart size, for the max-items cap. */
    long countByParticipantUserIdAndStatus(UUID participantUserId, BookingStatus status);

    /**
     * Stale cart items to retire (CTL-91): DRAFT bookings whose scheduled start is already in the
     * past, OR that were created before {@code cutoff} (the cart-retention horizon). Used by the
     * scheduled expiry sweep across all participants.
     */
    @Query(
            "select b from BookingEntity b where b.status = :status "
                    + "and (b.scheduledStartAt < :now or b.createdAt < :cutoff)")
    List<BookingEntity> findStaleDrafts(
            @Param("status") BookingStatus status,
            @Param("now") Instant now,
            @Param("cutoff") Instant cutoff);

    /**
     * A guide's bookings in one status scheduled to start at or after {@code from}, chronological.
     * CTL-54 Task 7 ("(A) allow + notify") uses this — scoped to {@code CONFIRMED} — to find future
     * bookings an availability edit may have left uncovered, so the write's response can warn the
     * guide without ever mutating the booking.
     */
    List<BookingEntity>
            findByGuideIdAndStatusAndScheduledStartAtGreaterThanEqualOrderByScheduledStartAtAsc(
                    UUID guideId, BookingStatus status, Instant from);

    /** A guide's own booking — scopes guide accept/decline so guides can only touch their rows. */
    Optional<BookingEntity> findByIdAndGuideId(UUID id, UUID guideId);

    /** Pending requests that can still be answered, even before the expiry sweep runs. */
    @Query(
            """
            select b from BookingEntity b where b.guideId = :guideId
              and b.status = com.CampusToursLive.domain.booking.BookingStatus.PENDING_GUIDE_ACCEPTANCE
              and (b.guideResponseDeadlineAt is null or b.guideResponseDeadlineAt > :now)
            order by b.scheduledStartAt asc, b.id asc
            """)
    List<BookingEntity> findActionablePendingForGuide(
            @Param("guideId") UUID guideId, @Param("now") Instant now);

    /** Dashboard count uses the same response-window boundary as the pending list. */
    @Query(
            """
            select count(b) from BookingEntity b where b.guideId = :guideId
              and b.status = com.CampusToursLive.domain.booking.BookingStatus.PENDING_GUIDE_ACCEPTANCE
              and (b.guideResponseDeadlineAt is null or b.guideResponseDeadlineAt > :now)
            """)
    long countActionablePendingForGuide(@Param("guideId") UUID guideId, @Param("now") Instant now);

    /**
     * Guide active tours: matching statuses ending at/after {@code from}, including ongoing tours.
     */
    List<BookingEntity>
            findByGuideIdAndStatusInAndScheduledEndAtGreaterThanEqualOrderByScheduledStartAtAsc(
                    UUID guideId, List<BookingStatus> statuses, Instant from);

    /** Guide past terminal outcomes (completed / no-show): newest scheduled start first. */
    List<BookingEntity> findByGuideIdAndStatusInOrderByScheduledStartAtDesc(
            UUID guideId, List<BookingStatus> statuses);

    /**
     * Guide overdue confirmed tours: statuses whose scheduled end is already past, newest first.
     */
    List<BookingEntity>
            findByGuideIdAndStatusInAndScheduledEndAtLessThanOrderByScheduledStartAtDesc(
                    UUID guideId, List<BookingStatus> statuses, Instant before);

    /**
     * Does any slot-holding booking already reserve part of [{@code newStart}, {@code newEnd}) for
     * this guide? Two intervals overlap iff existing.start &lt; new.end AND existing.end &gt;
     * new.start — hence the (end, start) argument order. Pre-checks the DB exclusion constraint
     * {@code excl_guide_no_overlap} so the common case fails with a friendly 422 instead of a
     * constraint violation.
     */
    boolean existsByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
            UUID guideId, List<BookingStatus> statuses, Instant newEnd, Instant newStart);

    /**
     * The guide's slot-holding bookings whose RESERVED interval overlaps {@code [windowStart,
     * windowEnd)} — same overlap direction/argument order as {@link
     * #existsByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan} but returns
     * the rows (not just existence): CTL-54 Task 8 slot generation needs each held booking's own
     * reserved interval to test against every candidate slot individually.
     */
    List<BookingEntity>
            findByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
                    UUID guideId,
                    List<BookingStatus> statuses,
                    Instant windowEnd,
                    Instant windowStart);

    /**
     * Participant-side twin of the guide overlap check (constraint: excl_participant_no_overlap).
     */
    boolean
            existsByParticipantUserIdAndStatusInAndScheduledStartAtLessThanAndScheduledEndAtGreaterThan(
                    UUID participantUserId,
                    List<BookingStatus> statuses,
                    Instant newEnd,
                    Instant newStart);

    boolean existsByIdNotAndGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
            UUID excludedBookingId,
            UUID guideId,
            List<BookingStatus> statuses,
            Instant newEnd,
            Instant newStart);

    boolean
            existsByIdNotAndParticipantUserIdAndStatusInAndScheduledStartAtLessThanAndScheduledEndAtGreaterThan(
                    UUID excludedBookingId,
                    UUID participantUserId,
                    List<BookingStatus> statuses,
                    Instant newEnd,
                    Instant newStart);

    /**
     * Count COMPLETED bookings for a participant that have no review yet. Uses a native SQL NOT
     * EXISTS subquery because ReviewEntity does not exist in the JPA model yet.
     */
    @Query(
            value =
                    "SELECT COUNT(*) FROM bookings b "
                            + "WHERE b.participant_user_id = :userId "
                            + "AND b.status = 'COMPLETED' "
                            + "AND NOT EXISTS ("
                            + "  SELECT 1 FROM reviews r WHERE r.booking_id = b.id"
                            + ")",
            nativeQuery = true)
    long countCompletedWithoutReview(@Param("userId") UUID userId);
}

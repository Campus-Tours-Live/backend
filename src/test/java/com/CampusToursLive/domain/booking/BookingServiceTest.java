package com.CampusToursLive.domain.booking;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.CampusToursLive.domain.availability.GuideAvailabilityOccurrenceRepository;
import com.CampusToursLive.domain.availability.GuideBookingSettingsEntity;
import com.CampusToursLive.domain.availability.GuideBookingSettingsRepository;
import com.CampusToursLive.domain.guide.GuideProfileEntity;
import com.CampusToursLive.domain.guide.GuideProfileRepository;
import com.CampusToursLive.domain.guide.GuideStatus;
import com.CampusToursLive.domain.tour.TourOfferingEntity;
import com.CampusToursLive.domain.tour.TourOfferingRepository;
import com.CampusToursLive.domain.tour.TourStatus;
import com.CampusToursLive.domain.university.UniversityEntity;
import com.CampusToursLive.domain.university.UniversityRepository;
import com.CampusToursLive.domain.university.UniversityStatus;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRepository;
import com.CampusToursLive.error.NotFoundException;
import com.CampusToursLive.error.ValidationException;
import com.CampusToursLive.web.dto.BookingDetailResponse;
import com.CampusToursLive.web.dto.CancelBookingRequest;
import com.CampusToursLive.web.dto.CartItemResponse;
import com.CampusToursLive.web.dto.CreateBookingRequest;
import com.CampusToursLive.web.dto.PendingActionsResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock BookingRepository bookings;
    @Mock TourOfferingRepository offerings;
    @Mock GuideProfileRepository guides;
    @Mock UserRepository users;
    @Mock UniversityRepository universities;
    @Mock BookingStatusHistoryRepository statusHistory;
    @Mock GuideAvailabilityOccurrenceRepository availabilityOccurrences;
    @Mock GuideBookingSettingsRepository settings;
    @Mock ParticipantCartLock cartLock;

    private BookingService service() {
        return new BookingService(
                bookings,
                offerings,
                guides,
                users,
                universities,
                statusHistory,
                availabilityOccurrences,
                settings,
                cartLock);
    }

    // ── entity builders ──────────────────────────────────────────────────────

    private static BookingEntity booking(
            UUID id,
            UUID guideProfileId,
            UUID offeringId,
            UUID universityId,
            BookingStatus status,
            Instant start,
            Instant end) {
        BookingEntity b = new BookingEntity();
        b.setId(id);
        b.setParticipantUserId(UUID.randomUUID());
        b.setGuideId(guideProfileId);
        b.setTourOfferingId(offeringId);
        b.setUniversityId(universityId);
        b.setStatus(status);
        b.setScheduledStartAt(start);
        b.setScheduledEndAt(end);
        b.setBasePriceCents(5000L);
        b.setCurrency("USD");
        b.setBookingNumber("CTL-TEST-001");
        return b;
    }

    private static TourOfferingEntity offering(UUID id, String title) {
        TourOfferingEntity o = new TourOfferingEntity();
        o.setId(id);
        o.setTitle(title);
        return o;
    }

    private static GuideProfileEntity guideProfile(UUID id, UUID userId) {
        GuideProfileEntity g = new GuideProfileEntity();
        g.setId(id);
        g.setUserId(userId);
        return g;
    }

    private static UserEntity user(UUID id, String displayName) {
        UserEntity u = new UserEntity();
        u.setId(id);
        u.setDisplayName(displayName);
        return u;
    }

    private static UniversityEntity university(UUID id, String name) {
        UniversityEntity u = new UniversityEntity();
        u.setId(id);
        u.setName(name);
        return u;
    }

    // ── getNextTour ──────────────────────────────────────────────────────────

    @Test
    void getNextTour_returnsEmpty_whenNoConfirmedBookingExists() {
        UUID uid = UUID.randomUUID();
        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class)))
                .thenReturn(Optional.empty());

        assertTrue(service().getNextTour(uid).isEmpty());
    }

    @Test
    void getNextTour_returnsMappedResponse_whenBookingFound() {
        UUID uid = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        Instant end = start.plus(60, ChronoUnit.MINUTES);

        BookingEntity b =
                booking(
                        bookingId,
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        start,
                        end);
        b.setParticipantUserId(uid);

        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class)))
                .thenReturn(Optional.of(b));
        when(offerings.findById(offeringId))
                .thenReturn(Optional.of(offering(offeringId, "Campus Walk")));
        when(guides.findById(guideProfileId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findById(guideUserId)).thenReturn(Optional.of(user(guideUserId, "Jane Guide")));
        when(universities.findById(universityId))
                .thenReturn(Optional.of(university(universityId, "Test University")));

        BookingDetailResponse resp = service().getNextTour(uid).orElseThrow();
        assertEquals(bookingId.toString(), resp.id());
        assertEquals("CONFIRMED", resp.status());
        assertEquals(start.toString(), resp.scheduledAt());
        assertEquals(offeringId.toString(), resp.offeringId());
        assertEquals("Campus Walk", resp.offeringTitle());
        assertEquals("Jane Guide", resp.guideName());
        assertNull(resp.guideResponseDeadline());
        assertEquals("Test University", resp.universityName());
        assertEquals(60, resp.durationMin());
        assertEquals(5000L, resp.priceCents());
        assertEquals("USD", resp.currency());
    }

    @Test
    void getNextTour_onlyQueriesConfirmedStatus() {
        UUID uid = UUID.randomUUID();
        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class)))
                .thenReturn(Optional.empty());

        service().getNextTour(uid);

        verify(bookings)
                .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                        eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class));
        verify(bookings, never())
                .findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                        any(), any(), any());
    }

    // ── getUpcomingBookings ──────────────────────────────────────────────────

    @Test
    void getUpcomingBookings_returnsEmptyList_whenNoneFound() {
        UUID uid = UUID.randomUUID();
        when(bookings
                        .findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), any(), any(Instant.class)))
                .thenReturn(List.of());

        assertTrue(service().getUpcomingBookings(uid).isEmpty());
    }

    @Test
    void getUpcomingBookings_returnsMappedList() {
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = Instant.parse("2026-08-01T14:00:00Z");
        Instant end = start.plus(45, ChronoUnit.MINUTES);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        start,
                        end);
        b.setParticipantUserId(uid);

        when(bookings
                        .findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), any(), any(Instant.class)))
                .thenReturn(List.of(b));
        // List path resolves names via the batched findAllById (CTL-35), not per-row findById.
        when(offerings.findAllById(any())).thenReturn(List.of(offering(offeringId, "Lab Tour")));
        when(guides.findAllById(any()))
                .thenReturn(List.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findAllById(any())).thenReturn(List.of(user(guideUserId, "Alex Guide")));
        when(universities.findAllById(any()))
                .thenReturn(List.of(university(universityId, "Tech U")));

        List<BookingDetailResponse> result = service().getUpcomingBookings(uid);
        assertEquals(1, result.size());
        assertEquals("WAITING_FOR_GUIDE", result.get(0).status());
        assertEquals(45, result.get(0).durationMin());
        assertEquals("Lab Tour", result.get(0).offeringTitle());
        assertEquals("Alex Guide", result.get(0).guideName());
    }

    @Test
    void getUpcomingBookings_batchesNameLookups_noPerRowFindById() {
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = Instant.now().plus(1, ChronoUnit.DAYS);
        // Two bookings sharing one guide/offering/university: the distinct-id prefetch fetches each
        // related entity ONCE for the whole list rather than per row (CTL-35).
        BookingEntity b1 =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        BookingEntity b2 =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        start.plus(2, ChronoUnit.HOURS),
                        start.plus(3, ChronoUnit.HOURS));
        b1.setParticipantUserId(uid);
        b2.setParticipantUserId(uid);
        when(bookings
                        .findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), any(), any(Instant.class)))
                .thenReturn(List.of(b1, b2));
        when(offerings.findAllById(any())).thenReturn(List.of(offering(offeringId, "Campus Walk")));
        when(guides.findAllById(any()))
                .thenReturn(List.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findAllById(any())).thenReturn(List.of(user(guideUserId, "Jane Guide")));
        when(universities.findAllById(any()))
                .thenReturn(List.of(university(universityId, "Test University")));

        List<BookingDetailResponse> result = service().getUpcomingBookings(uid);

        assertEquals(2, result.size());
        assertEquals("Jane Guide", result.get(0).guideName());
        assertEquals("Campus Walk", result.get(1).offeringTitle());
        assertEquals("Test University", result.get(0).universityName());
        // Batched: one findAllById per related repo, and NO per-row findById fan-out.
        verify(offerings).findAllById(any());
        verify(guides).findAllById(any());
        verify(users).findAllById(any());
        verify(universities).findAllById(any());
        verify(offerings, never()).findById(any());
        verify(guides, never()).findById(any());
        verify(users, never()).findById(any());
        verify(universities, never()).findById(any());
    }

    @Test
    void getUpcomingBookings_missingRelatedRows_fallBackToDefaults() {
        // Batched lookups return nothing for this booking's offering/guide/university → the
        // per-name fallbacks ("Tour" / "" / "") are used (CTL-35 offeringTitleOf/guideNameOf/
        // universityNameOf null branches).
        UUID uid = UUID.randomUUID();
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        Instant.now().plus(1, ChronoUnit.DAYS),
                        Instant.now().plus(1, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(uid);
        when(bookings
                        .findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), any(), any(Instant.class)))
                .thenReturn(List.of(b));
        when(offerings.findAllById(any())).thenReturn(List.of());
        when(guides.findAllById(any())).thenReturn(List.of());
        when(users.findAllById(any())).thenReturn(List.of());
        when(universities.findAllById(any())).thenReturn(List.of());

        BookingDetailResponse resp = service().getUpcomingBookings(uid).get(0);
        assertEquals("Tour", resp.offeringTitle());
        assertEquals("", resp.guideName());
        assertEquals("", resp.universityName());
    }

    @Test
    void getUpcomingBookings_guidePresentButUserMissing_guideNameEmpty() {
        // The guide profile resolves but its user row does not → guideNameOf's missing-user branch.
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        Instant.now().plus(1, ChronoUnit.DAYS),
                        Instant.now().plus(1, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(uid);
        when(bookings
                        .findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), any(), any(Instant.class)))
                .thenReturn(List.of(b));
        when(offerings.findAllById(any())).thenReturn(List.of(offering(offeringId, "Campus Walk")));
        when(guides.findAllById(any()))
                .thenReturn(List.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findAllById(any())).thenReturn(List.of()); // user row gone
        when(universities.findAllById(any()))
                .thenReturn(List.of(university(universityId, "Tech U")));

        assertEquals("", service().getUpcomingBookings(uid).get(0).guideName());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getUpcomingBookings_includesAllFourExpectedStatuses() {
        UUID uid = UUID.randomUUID();
        ArgumentCaptor<List<BookingStatus>> captor =
                (ArgumentCaptor<List<BookingStatus>>)
                        (ArgumentCaptor<?>) ArgumentCaptor.forClass(List.class);
        when(bookings
                        .findByParticipantUserIdAndStatusInAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), captor.capture(), any(Instant.class)))
                .thenReturn(List.of());

        service().getUpcomingBookings(uid);

        List<BookingStatus> statuses = captor.getValue();
        assertTrue(statuses.contains(BookingStatus.CONFIRMED));
        assertTrue(statuses.contains(BookingStatus.PENDING_GUIDE_ACCEPTANCE));
        assertTrue(statuses.contains(BookingStatus.PENDING_PAYMENT_AUTH));
        assertTrue(statuses.contains(BookingStatus.PAYMENT_ACTION_REQUIRED));
    }

    // ── getPendingActions ────────────────────────────────────────────────────

    @Test
    void getPendingActions_mapsAllThreeCountsToResponse() {
        UUID uid = UUID.randomUUID();
        when(bookings.countByParticipantUserIdAndStatusIn(
                        eq(uid),
                        argThat(list -> list.contains(BookingStatus.PENDING_PAYMENT_AUTH))))
                .thenReturn(3L);
        when(bookings.countByParticipantUserIdAndStatusIn(
                        eq(uid),
                        argThat(
                                list ->
                                        list.contains(BookingStatus.PENDING_GUIDE_ACCEPTANCE)
                                                && !list.contains(
                                                        BookingStatus.PENDING_PAYMENT_AUTH))))
                .thenReturn(2L);
        when(bookings.countCompletedWithoutReview(uid)).thenReturn(1L);

        PendingActionsResponse resp = service().getPendingActions(uid);
        assertEquals(3L, resp.paymentsToFinish());
        assertEquals(2L, resp.waitingForGuide());
        assertEquals(1L, resp.reviewsToWrite());
    }

    @Test
    void getPendingActions_allZeros_whenNoOutstandingActions() {
        UUID uid = UUID.randomUUID();
        when(bookings.countByParticipantUserIdAndStatusIn(eq(uid), any())).thenReturn(0L);
        when(bookings.countCompletedWithoutReview(uid)).thenReturn(0L);

        PendingActionsResponse resp = service().getPendingActions(uid);
        assertEquals(0L, resp.paymentsToFinish());
        assertEquals(0L, resp.waitingForGuide());
        assertEquals(0L, resp.reviewsToWrite());
    }

    // ── toDetailResponse: field mapping and fallbacks ────────────────────────

    @Test
    void toDetailResponse_computesDurationFromBookingTimestamps() {
        UUID uid = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        // 90-minute tour — not reading from offering
        BookingEntity b =
                buildBookingWithFullLookupStubs(
                        uid, BookingStatus.CONFIRMED, start, start.plus(90, ChronoUnit.MINUTES));

        BookingDetailResponse resp = service().getNextTour(uid).orElseThrow();
        assertEquals(90, resp.durationMin());
    }

    @Test
    void toDetailResponse_guideResponseDeadline_isIsoString_whenSet() {
        UUID uid = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        Instant deadline = Instant.parse("2026-06-30T18:00:00Z");
        BookingEntity b =
                buildBookingWithFullLookupStubs(
                        uid, BookingStatus.CONFIRMED, start, start.plus(60, ChronoUnit.MINUTES));
        b.setGuideResponseDeadlineAt(deadline);

        BookingDetailResponse resp = service().getNextTour(uid).orElseThrow();
        assertEquals(deadline.toString(), resp.guideResponseDeadline());
    }

    @Test
    void toDetailResponse_guideResponseDeadline_isNull_whenNotSet() {
        UUID uid = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        // guideResponseDeadlineAt not set on the booking (defaults to null)
        buildBookingWithFullLookupStubs(
                uid, BookingStatus.CONFIRMED, start, start.plus(60, ChronoUnit.MINUTES));

        BookingDetailResponse resp = service().getNextTour(uid).orElseThrow();
        assertNull(resp.guideResponseDeadline());
    }

    @Test
    void toDetailResponse_offeringTitle_defaultsToTour_whenOfferingNotFound() {
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(uid);

        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class)))
                .thenReturn(Optional.of(b));
        when(offerings.findById(offeringId)).thenReturn(Optional.empty());
        when(guides.findById(guideProfileId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findById(guideUserId)).thenReturn(Optional.of(user(guideUserId, "Guide")));
        when(universities.findById(universityId))
                .thenReturn(Optional.of(university(universityId, "U")));

        assertEquals("Tour", service().getNextTour(uid).orElseThrow().offeringTitle());
    }

    @Test
    void toDetailResponse_guideName_defaultsToEmpty_whenGuideProfileNotFound() {
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(uid);

        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class)))
                .thenReturn(Optional.of(b));
        when(guides.findById(guideProfileId)).thenReturn(Optional.empty());
        when(offerings.findById(offeringId)).thenReturn(Optional.of(offering(offeringId, "Tour")));
        when(universities.findById(universityId))
                .thenReturn(Optional.of(university(universityId, "U")));

        assertEquals("", service().getNextTour(uid).orElseThrow().guideName());
        // Short-circuits before reaching UserRepository
        verifyNoInteractions(users);
    }

    @Test
    void toDetailResponse_guideName_defaultsToEmpty_whenUserNotFound() {
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(uid);

        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class)))
                .thenReturn(Optional.of(b));
        when(guides.findById(guideProfileId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findById(guideUserId)).thenReturn(Optional.empty());
        when(offerings.findById(offeringId)).thenReturn(Optional.of(offering(offeringId, "Tour")));
        when(universities.findById(universityId))
                .thenReturn(Optional.of(university(universityId, "U")));

        assertEquals("", service().getNextTour(uid).orElseThrow().guideName());
    }

    @Test
    void toDetailResponse_universityName_defaultsToEmpty_whenUniversityNotFound() {
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = Instant.parse("2026-07-01T10:00:00Z");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(uid);

        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(uid), eq(BookingStatus.CONFIRMED), any(Instant.class)))
                .thenReturn(Optional.of(b));
        when(offerings.findById(offeringId)).thenReturn(Optional.of(offering(offeringId, "Tour")));
        when(guides.findById(guideProfileId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findById(guideUserId)).thenReturn(Optional.of(user(guideUserId, "Guide")));
        when(universities.findById(universityId)).thenReturn(Optional.empty());

        assertEquals("", service().getNextTour(uid).orElseThrow().universityName());
    }

    // ── createBooking ────────────────────────────────────────────────────────

    @Test
    void createBooking_happyPath_persistsSnapshotAndAuditRow() {
        UserEntity participant = user(UUID.randomUUID(), "Pat Participant");
        Bookable ctx = stubBookableOffering();
        when(users.findById(ctx.guideUserId()))
                .thenReturn(Optional.of(user(ctx.guideUserId(), "Jane Guide")));
        when(bookings
                        .existsByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
                                eq(ctx.guideProfileId()), any(), any(), any()))
                .thenReturn(false);
        when(bookings
                        .existsByParticipantUserIdAndStatusInAndScheduledStartAtLessThanAndScheduledEndAtGreaterThan(
                                eq(participant.getId()), any(), any(), any()))
                .thenReturn(false);

        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        BookingDetailResponse resp =
                service()
                        .createBooking(
                                participant,
                                new CreateBookingRequest(
                                        ctx.offeringId().toString(),
                                        start.toString(),
                                        "  meet at the fountain  "));

        ArgumentCaptor<BookingEntity> saved = ArgumentCaptor.forClass(BookingEntity.class);
        verify(bookings).saveAndFlush(saved.capture());
        BookingEntity b = saved.getValue();
        assertEquals(BookingStatus.PENDING_GUIDE_ACCEPTANCE, b.getStatus());
        assertEquals(AcceptanceMode.MANUAL, b.getAcceptanceModeSnap());
        assertEquals(participant.getId(), b.getParticipantUserId());
        assertEquals(ctx.guideProfileId(), b.getGuideId());
        assertEquals(ctx.offeringId(), b.getTourOfferingId());
        assertEquals(ctx.universityId(), b.getUniversityId());
        assertEquals(start, b.getScheduledStartAt());
        assertEquals(start.plus(60, ChronoUnit.MINUTES), b.getScheduledEndAt());
        // reserved interval = scheduled + 15-min post-tour buffer
        assertEquals(start, b.getReservedStartAt());
        assertEquals(start.plus(75, ChronoUnit.MINUTES), b.getReservedEndAt());
        assertNotNull(b.getGuideResponseDeadlineAt());
        assertTrue(b.getBookingNumber().startsWith("BK-"));
        assertEquals("BK-".length() + 10, b.getBookingNumber().length());
        // price snapshot: no fees while payments are unbuilt
        assertEquals(5000L, b.getBasePriceCents());
        assertEquals(5000L, b.getTotalCents());
        assertEquals(5000L, b.getGuideAmountCents());
        assertEquals(0L, b.getPlatformFeeCents());
        assertEquals(0L, b.getServiceFeeCents());
        assertEquals(0L, b.getTaxCents());
        assertEquals("USD", b.getCurrency());
        assertEquals("meet at the fountain", b.getParticipantNotes());

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals(b.getId(), audit.getValue().getBookingId());
        assertNull(audit.getValue().getPreviousStatus());
        assertEquals(BookingStatus.PENDING_GUIDE_ACCEPTANCE, audit.getValue().getNewStatus());
        assertEquals(BookingActor.PARTICIPANT, audit.getValue().getActorType());
        assertEquals(participant.getId(), audit.getValue().getActorUserId());
        assertEquals("PARTICIPANT_CREATED", audit.getValue().getReasonCode());

        assertEquals("WAITING_FOR_GUIDE", resp.status());
        assertEquals(60, resp.durationMin());
        assertEquals("Jane Guide", resp.guideName());
    }

    @Test
    void createBooking_blankOfferingId_isRequired() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant, new CreateBookingRequest("   ", null, null)));
    }

    @Test
    void createBooking_blankScheduledStartAt_isRequired() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                ctx.offeringId().toString(), "   ", null)));
    }

    @Test
    void createBooking_blankNotes_storedAsNull() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(users.findById(ctx.guideUserId()))
                .thenReturn(Optional.of(user(ctx.guideUserId(), "G")));
        stubNoOverlaps();

        service().createBooking(participant, validRequest(ctx, "   "));

        ArgumentCaptor<BookingEntity> saved = ArgumentCaptor.forClass(BookingEntity.class);
        verify(bookings).saveAndFlush(saved.capture());
        assertNull(saved.getValue().getParticipantNotes());
    }

    @Test
    void createBooking_rejectsMissingOrMalformedOfferingId() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant, new CreateBookingRequest(null, null, null)));
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest("not-a-uuid", null, null)));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createBooking_unknownOffering_isNotFound() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        UUID offeringId = UUID.randomUUID();
        when(offerings.findById(offeringId)).thenReturn(Optional.empty());

        assertThrows(
                NotFoundException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                offeringId.toString(), null, null)));
    }

    @Test
    void createBooking_nonActiveOffering_isNotFound() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        UUID offeringId = UUID.randomUUID();
        TourOfferingEntity o = offering(offeringId, "Draft Tour");
        o.setStatus(TourStatus.DRAFT);
        when(offerings.findById(offeringId)).thenReturn(Optional.of(o));

        assertThrows(
                NotFoundException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                offeringId.toString(), null, null)));
    }

    @Test
    void createBooking_unapprovedGuide_isNotBookable() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        UUID offeringId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        TourOfferingEntity o = offering(offeringId, "Tour");
        o.setStatus(TourStatus.ACTIVE);
        o.setGuideId(guideProfileId);
        when(offerings.findById(offeringId)).thenReturn(Optional.of(o));
        GuideProfileEntity g = guideProfile(guideProfileId, UUID.randomUUID());
        g.setStatus(GuideStatus.PENDING);
        when(guides.findById(guideProfileId)).thenReturn(Optional.of(g));

        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                offeringId.toString(), null, null)));
    }

    @Test
    void createBooking_nonActiveUniversity_isNotBookable() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        UUID offeringId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        TourOfferingEntity o = offering(offeringId, "Tour");
        o.setStatus(TourStatus.ACTIVE);
        o.setGuideId(guideProfileId);
        o.setUniversityId(universityId);
        when(offerings.findById(offeringId)).thenReturn(Optional.of(o));
        GuideProfileEntity g = guideProfile(guideProfileId, UUID.randomUUID());
        g.setStatus(GuideStatus.VERIFIED);
        when(guides.findById(guideProfileId)).thenReturn(Optional.of(g));
        UniversityEntity u = university(universityId, "Paused U");
        u.setStatus(UniversityStatus.PAUSED);
        when(universities.findById(universityId)).thenReturn(Optional.of(u));

        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                offeringId.toString(), null, null)));
    }

    @Test
    void createBooking_ownTour_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Guide-as-participant");
        Bookable ctx = stubBookableOffering(participant.getId());

        assertThrows(
                ValidationException.class,
                () -> service().createBooking(participant, validRequest(ctx, null)));
    }

    @Test
    void createBooking_rejectsMissingOrMalformedStart() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();

        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                ctx.offeringId().toString(), null, null)));
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                ctx.offeringId().toString(),
                                                "tomorrow at noon",
                                                null)));
    }

    @Test
    void createBooking_enforcesNoticeAndAdvanceWindows() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();

        // Less than 24h notice
        String tooSoon = Instant.now().plus(2, ChronoUnit.HOURS).toString();
        ValidationException tooSoonEx =
                assertThrows(
                        ValidationException.class,
                        () ->
                                service()
                                        .createBooking(
                                                participant,
                                                new CreateBookingRequest(
                                                        ctx.offeringId().toString(),
                                                        tooSoon,
                                                        null)));
        // Default minNoticeMin (schema default 1440min = 24h, a whole number of hours) must still
        // read "24 hours" -- byte-identical to before the CTL-54 minutes-rendering fix.
        assertTrue(tooSoonEx.getMessage().contains("24 hours"));

        // More than 30 days out
        String tooFar = Instant.now().plus(45, ChronoUnit.DAYS).toString();
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .createBooking(
                                        participant,
                                        new CreateBookingRequest(
                                                ctx.offeringId().toString(), tooFar, null)));
    }

    // ── createBooking: guide-configured notice/advance/buffers ─────────

    @Test
    void createBooking_customMaxAdvanceDays_acceptsBookingBeyondDefaultThirtyDayLimit() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(users.findById(ctx.guideUserId()))
                .thenReturn(Optional.of(user(ctx.guideUserId(), "Jane Guide")));
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setMaxAdvanceDays(180);
        when(settings.findByGuideId(ctx.guideProfileId())).thenReturn(Optional.of(guideSettings));
        stubNoOverlaps();

        // 90 days out -- would 422 against the OLD hardcoded 30-day MAX_ADVANCE, but this guide's
        // own settings allow 180 days, so createBooking must accept it (the "listed-but-unbookable"
        // bug this fix closes: SlotGenerationService already honored maxAdvanceDays here).
        String ninetyDaysOut =
                Instant.now().plus(90, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES).toString();

        BookingDetailResponse resp =
                service()
                        .createBooking(
                                participant,
                                new CreateBookingRequest(
                                        ctx.offeringId().toString(), ninetyDaysOut, null));

        assertEquals("WAITING_FOR_GUIDE", resp.status());
    }

    @Test
    void createBooking_customMinNoticeMin_rejectsBookingInsideGuidesStricterWindow() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setMinNoticeMin((int) Duration.ofHours(48).toMinutes());
        when(settings.findByGuideId(ctx.guideProfileId())).thenReturn(Optional.of(guideSettings));

        // 25h out -- would be ACCEPTED against the OLD hardcoded 24h MIN_NOTICE, but this guide's
        // own settings require 48h, so createBooking must reject it (the unenforced-policy half of
        // the bug: a guide who tightens notice must actually see it enforced at create).
        String twentyFiveHoursOut = Instant.now().plus(25, ChronoUnit.HOURS).toString();

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () ->
                                service()
                                        .createBooking(
                                                participant,
                                                new CreateBookingRequest(
                                                        ctx.offeringId().toString(),
                                                        twentyFiveHoursOut,
                                                        null)));
        assertTrue(ex.getMessage().contains("48"));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createBooking_minNoticeMinNotHourAligned_rendersMinutesNotTruncatedHours() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setMinNoticeMin(90);
        when(settings.findByGuideId(ctx.guideProfileId())).thenReturn(Optional.of(guideSettings));

        // 60 min out -- inside this guide's 90-min window. Duration.toHours() TRUNCATES 90 minutes
        // to "1 hours" (wrong value, wrong grammar); the message must read "90 minutes" instead.
        String sixtyMinutesOut = Instant.now().plus(60, ChronoUnit.MINUTES).toString();

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () ->
                                service()
                                        .createBooking(
                                                participant,
                                                new CreateBookingRequest(
                                                        ctx.offeringId().toString(),
                                                        sixtyMinutesOut,
                                                        null)));
        assertTrue(ex.getMessage().contains("90 minutes"));
        assertFalse(ex.getMessage().contains("1 hours"));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createBooking_customBuffers_reservedIntervalUsesGuidesOwnSettings() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(users.findById(ctx.guideUserId()))
                .thenReturn(Optional.of(user(ctx.guideUserId(), "Jane Guide")));
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setBufferBeforeMin(30);
        guideSettings.setBufferAfterMin(45);
        when(settings.findByGuideId(ctx.guideProfileId())).thenReturn(Optional.of(guideSettings));
        stubNoOverlaps();

        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        service()
                .createBooking(
                        participant,
                        new CreateBookingRequest(
                                ctx.offeringId().toString(), start.toString(), null));

        ArgumentCaptor<BookingEntity> saved = ArgumentCaptor.forClass(BookingEntity.class);
        verify(bookings).saveAndFlush(saved.capture());
        BookingEntity b = saved.getValue();
        assertEquals(start.minus(30, ChronoUnit.MINUTES), b.getReservedStartAt());
        assertEquals(
                start.plus(60, ChronoUnit.MINUTES).plus(45, ChronoUnit.MINUTES),
                b.getReservedEndAt());
    }

    @Test
    void createBooking_guideSlotTaken_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(bookings
                        .existsByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
                                eq(ctx.guideProfileId()), any(), any(), any()))
                .thenReturn(true);

        assertThrows(
                ValidationException.class,
                () -> service().createBooking(participant, validRequest(ctx, null)));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createBooking_participantOverlap_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(bookings
                        .existsByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
                                eq(ctx.guideProfileId()), any(), any(), any()))
                .thenReturn(false);
        when(bookings
                        .existsByParticipantUserIdAndStatusInAndScheduledStartAtLessThanAndScheduledEndAtGreaterThan(
                                eq(participant.getId()), any(), any(), any()))
                .thenReturn(true);

        assertThrows(
                ValidationException.class,
                () -> service().createBooking(participant, validRequest(ctx, null)));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createBooking_outsideAvailability_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        // Overrides the default (lenient) "covered" stub from stubBookableOffering(): this guide
        // has no availability occurrence containing the requested scheduled interval.
        when(availabilityOccurrences.existsContaining(eq(ctx.guideProfileId()), any(), any()))
                .thenReturn(false);

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () -> service().createBooking(participant, validRequest(ctx, null)));
        assertEquals(BookingService.OUTSIDE_AVAILABILITY_MESSAGE, ex.getMessage());
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createBooking_lostInsertRace_surfacesAsSlotTaken_andWritesNoAudit() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        stubNoOverlaps();
        when(bookings.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("excl_guide_no_overlap"));

        assertThrows(
                ValidationException.class,
                () -> service().createBooking(participant, validRequest(ctx, null)));
        verifyNoInteractions(statusHistory);
    }

    @Test
    void createBooking_nonExclusionIntegrityViolation_propagates_notMislabelledAsSlotTaken() {
        // CTL-36: a booking_number UNIQUE collision (or any non-exclusion violation) must NOT be
        // dressed up as a "slot taken" 422 — it propagates to the generic 500 handler.
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        stubNoOverlaps();
        when(bookings.saveAndFlush(any()))
                .thenThrow(
                        new DataIntegrityViolationException(
                                "duplicate key value violates unique constraint"
                                        + " \"bookings_booking_number_key\""));

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service().createBooking(participant, validRequest(ctx, null)));
        verifyNoInteractions(statusHistory);
    }

    @Test
    void createBooking_notesOverLengthCap_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();

        assertThrows(
                ValidationException.class,
                () -> service().createBooking(participant, validRequest(ctx, "x".repeat(1001))));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void cancelBooking_reasonOverLengthCap_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity b = upcomingBooking(participant.getId(), BookingStatus.CONFIRMED);
        when(bookings.findByIdAndParticipantUserId(b.getId(), participant.getId()))
                .thenReturn(Optional.of(b));

        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .cancelBooking(
                                        participant,
                                        b.getId(),
                                        new CancelBookingRequest("x".repeat(1001))));
        verify(bookings, never()).save(any());
    }

    // ── cancelBooking ────────────────────────────────────────────────────────

    @Test
    void cancelBooking_confirmedBooking_isCancelledWithAuditRow() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity b = upcomingBooking(participant.getId(), BookingStatus.CONFIRMED);
        stubDetailLookups(b);
        when(bookings.findByIdAndParticipantUserId(b.getId(), participant.getId()))
                .thenReturn(Optional.of(b));

        BookingDetailResponse resp =
                service()
                        .cancelBooking(
                                participant,
                                b.getId(),
                                new CancelBookingRequest("  can't make it  "));

        assertEquals(BookingStatus.CANCELLED_BY_PARTICIPANT, b.getStatus());
        assertEquals(BookingActor.PARTICIPANT, b.getCancellationActor());
        assertEquals("can't make it", b.getCancellationReason());
        assertNotNull(b.getCancelledAt());
        verify(bookings).save(b);

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals(BookingStatus.CONFIRMED, audit.getValue().getPreviousStatus());
        assertEquals(BookingStatus.CANCELLED_BY_PARTICIPANT, audit.getValue().getNewStatus());
        assertEquals("PARTICIPANT_CANCELLED", audit.getValue().getReasonCode());

        assertEquals("CANCELLED", resp.status());
    }

    @Test
    void cancelBooking_pendingGuideAcceptance_isCancellable_withoutBody() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity b =
                upcomingBooking(participant.getId(), BookingStatus.PENDING_GUIDE_ACCEPTANCE);
        stubDetailLookups(b);
        when(bookings.findByIdAndParticipantUserId(b.getId(), participant.getId()))
                .thenReturn(Optional.of(b));

        service().cancelBooking(participant, b.getId(), null);

        assertEquals(BookingStatus.CANCELLED_BY_PARTICIPANT, b.getStatus());
        assertNull(b.getCancellationReason());
        verify(bookings).save(b);
    }

    @Test
    void cancelBooking_unknownOrForeignBooking_isNotFound() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        UUID bookingId = UUID.randomUUID();
        when(bookings.findByIdAndParticipantUserId(bookingId, participant.getId()))
                .thenReturn(Optional.empty());

        assertThrows(
                NotFoundException.class,
                () -> service().cancelBooking(participant, bookingId, null));
    }

    @Test
    void cancelBooking_alreadyCancelled_isIdempotent() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity b =
                upcomingBooking(participant.getId(), BookingStatus.CANCELLED_BY_PARTICIPANT);
        stubDetailLookups(b);
        when(bookings.findByIdAndParticipantUserId(b.getId(), participant.getId()))
                .thenReturn(Optional.of(b));

        BookingDetailResponse resp = service().cancelBooking(participant, b.getId(), null);

        assertEquals("CANCELLED", resp.status());
        verify(bookings, never()).save(any());
        verifyNoInteractions(statusHistory);
    }

    @Test
    void cancelBooking_terminalStatus_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity b = upcomingBooking(participant.getId(), BookingStatus.COMPLETED);
        when(bookings.findByIdAndParticipantUserId(b.getId(), participant.getId()))
                .thenReturn(Optional.of(b));

        assertThrows(
                ValidationException.class,
                () -> service().cancelBooking(participant, b.getId(), null));
        verify(bookings, never()).save(any());
    }

    @Test
    void cancelBooking_afterStart_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity b = upcomingBooking(participant.getId(), BookingStatus.CONFIRMED);
        b.setScheduledStartAt(Instant.now().minus(10, ChronoUnit.MINUTES));
        when(bookings.findByIdAndParticipantUserId(b.getId(), participant.getId()))
                .thenReturn(Optional.of(b));

        assertThrows(
                ValidationException.class,
                () -> service().cancelBooking(participant, b.getId(), null));
        verify(bookings, never()).save(any());
    }

    // ── addCartItem ──────────────────────────────────────────────────────────

    @Test
    void addCartItem_savesDraft_withoutDeadline_andAuditRow() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(users.findById(ctx.guideUserId()))
                .thenReturn(Optional.of(user(ctx.guideUserId(), "G")));
        when(bookings.countByParticipantUserIdAndStatus(participant.getId(), BookingStatus.DRAFT))
                .thenReturn(0L);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of());

        CartItemResponse resp = service().addCartItem(participant, validRequest(ctx, null));

        // The participant's cart lock is taken before the idempotency lookup, so concurrent
        // retries serialize on it (CTL-83 review follow-up).
        var order = inOrder(cartLock, bookings);
        order.verify(cartLock).acquire(participant.getId());
        order.verify(bookings)
                .findFirstByParticipantUserIdAndTourOfferingIdAndScheduledStartAtAndStatusOrderByCreatedAtAsc(
                        any(), any(), any(), any());
        order.verify(bookings).countByParticipantUserIdAndStatus(any(), any());
        order.verify(bookings).saveAndFlush(any());

        ArgumentCaptor<BookingEntity> saved = ArgumentCaptor.forClass(BookingEntity.class);
        verify(bookings).saveAndFlush(saved.capture());
        assertEquals(BookingStatus.DRAFT, saved.getValue().getStatus());
        assertNull(saved.getValue().getGuideResponseDeadlineAt());
        assertEquals("DRAFT", resp.status());
        assertNull(resp.guideResponseDeadline());

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertNull(audit.getValue().getPreviousStatus());
        assertEquals(BookingStatus.DRAFT, audit.getValue().getNewStatus());
        assertEquals("CART_ITEM_ADDED", audit.getValue().getReasonCode());
    }

    @Test
    void addCartItem_fullCart_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        String start = Instant.now().plus(3, ChronoUnit.DAYS).toString();
        // Not a duplicate (dedup lookup returns empty by default), so the cap check runs.
        when(bookings.countByParticipantUserIdAndStatus(participant.getId(), BookingStatus.DRAFT))
                .thenReturn(10L);

        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .addCartItem(
                                        participant,
                                        new CreateBookingRequest(
                                                UUID.randomUUID().toString(), start, null)));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void addCartItem_allowsTimeAlreadyHeldByAnotherBooking_doesNotReserve() {
        // CTL-83: add-to-cart never reserves the guide's slot, so a time held by someone else's
        // booking can still be carted (multiple participants may hold the same time as DRAFT).
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(users.findById(ctx.guideUserId()))
                .thenReturn(Optional.of(user(ctx.guideUserId(), "G")));
        when(bookings.countByParticipantUserIdAndStatus(participant.getId(), BookingStatus.DRAFT))
                .thenReturn(0L);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of());

        CartItemResponse resp = service().addCartItem(participant, validRequest(ctx, null));

        // Saved as DRAFT; the held-booking exclusion check is never consulted at add.
        verify(bookings).saveAndFlush(any());
        verify(bookings, never())
                .existsByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
                        any(), any(), any(), any());
        assertEquals("DRAFT", resp.status());
    }

    @Test
    void addCartItem_sameTourAndTimeAgain_isIdempotent_returnsExisting() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(users.findById(ctx.guideUserId()))
                .thenReturn(Optional.of(user(ctx.guideUserId(), "G")));
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        BookingEntity existing =
                booking(
                        UUID.randomUUID(),
                        ctx.guideProfileId(),
                        ctx.offeringId(),
                        ctx.universityId(),
                        BookingStatus.DRAFT,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        existing.setParticipantUserId(participant.getId());
        when(bookings
                        .findFirstByParticipantUserIdAndTourOfferingIdAndScheduledStartAtAndStatusOrderByCreatedAtAsc(
                                participant.getId(), ctx.offeringId(), start, BookingStatus.DRAFT))
                .thenReturn(Optional.of(existing));

        CartItemResponse resp =
                service()
                        .addCartItem(
                                participant,
                                new CreateBookingRequest(
                                        ctx.offeringId().toString(), start.toString(), null));

        // No new row, no cap check, no audit — the existing item is returned.
        assertEquals(existing.getId().toString(), resp.id());
        verify(bookings, never()).saveAndFlush(any());
        verify(bookings, never()).countByParticipantUserIdAndStatus(any(), any());
        verifyNoInteractions(statusHistory);
    }

    @Test
    void addCartItem_conflictWithAnotherCartItem_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(bookings.countByParticipantUserIdAndStatus(participant.getId(), BookingStatus.DRAFT))
                .thenReturn(1L);
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(draftItem(participant.getId(), start, 60)));

        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .addCartItem(
                                        participant,
                                        new CreateBookingRequest(
                                                ctx.offeringId().toString(),
                                                start.toString(),
                                                null)));
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void addCartItem_outsideAvailability_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Bookable ctx = stubBookableOffering();
        when(bookings.countByParticipantUserIdAndStatus(participant.getId(), BookingStatus.DRAFT))
                .thenReturn(0L);
        // Overrides the default (lenient) "covered" stub: proves the containment gate lives in
        // the shared buildDraftBooking, not just the create endpoint — a not-contained interval is
        // rejected at cart-add too.
        when(availabilityOccurrences.existsContaining(eq(ctx.guideProfileId()), any(), any()))
                .thenReturn(false);

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () -> service().addCartItem(participant, validRequest(ctx, null)));
        assertEquals(BookingService.OUTSIDE_AVAILABILITY_MESSAGE, ex.getMessage());
        verify(bookings, never()).saveAndFlush(any());
    }

    // ── getCart / removeCartItem ─────────────────────────────────────────────

    @Test
    void getCart_availableItem_reportsAvailableWithCurrentPrice() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);

        List<CartItemResponse> cart = service().getCart(uid);
        assertEquals(1, cart.size());
        assertEquals("DRAFT", cart.get(0).status());
        assertEquals("AVAILABLE", cart.get(0).cartStatus());
        assertEquals(5000L, cart.get(0).priceCents());
        assertEquals(5000L, cart.get(0).currentPriceCents());
    }

    @Test
    void getCart_keepsGuideResponseDeadline_nullWhenUnset_isoWhenSet() {
        // CartItemResponse must keep BookingDetailResponse's guideResponseDeadline key (bff's
        // booking schema requires it, nullable) — null for a plain draft, ISO-8601 when set.
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);

        assertNull(service().getCart(uid).get(0).guideResponseDeadline());

        Instant deadline = Instant.parse("2026-07-30T15:00:00Z");
        item.setGuideResponseDeadlineAt(deadline);
        assertEquals(deadline.toString(), service().getCart(uid).get(0).guideResponseDeadline());
    }

    @Test
    void getCart_priceRaisedSinceAdd_reportsPriceChangedWithBothPrices() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);
        // Offering now costs more than the snapshot captured at add (basePriceCents = 5000).
        TourOfferingEntity dearer = offering(item.getTourOfferingId(), "Campus Walk");
        dearer.setStatus(TourStatus.ACTIVE);
        dearer.setPriceCents(9000L);
        when(offerings.findAllById(any())).thenReturn(List.of(dearer));

        CartItemResponse resp = service().getCart(uid).get(0);
        assertEquals("PRICE_CHANGED", resp.cartStatus());
        assertEquals(5000L, resp.priceCents());
        assertEquals(9000L, resp.currentPriceCents());
    }

    @Test
    void getCart_pastStart_reportsExpired() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, Instant.now().minus(1, ChronoUnit.HOURS));
        stubAvailableCartLookups(item);

        assertEquals("EXPIRED", service().getCart(uid).get(0).cartStatus());
    }

    @Test
    void getCart_offeringNoLongerActive_reportsTourUnavailable() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);
        TourOfferingEntity paused = offering(item.getTourOfferingId(), "Campus Walk");
        paused.setStatus(TourStatus.PAUSED);
        paused.setPriceCents(5000L);
        when(offerings.findAllById(any())).thenReturn(List.of(paused));

        assertEquals("TOUR_UNAVAILABLE", service().getCart(uid).get(0).cartStatus());
    }

    @Test
    void getCart_offeringDeleted_fallsBackToDefaults_andReportsTourUnavailable() {
        // A cart item whose offering no longer exists still renders: placeholder title, the
        // add-time price as the "current" price, and TOUR_UNAVAILABLE.
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);
        when(offerings.findById(item.getTourOfferingId())).thenReturn(Optional.empty());

        CartItemResponse cart = service().getCart(uid).get(0);

        assertEquals("Tour", cart.offeringTitle());
        assertEquals(item.getBasePriceCents(), cart.currentPriceCents());
        assertEquals("TOUR_UNAVAILABLE", cart.cartStatus());
    }

    @Test
    void getCart_universityMissingOrInactive_reportsTourUnavailable() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);

        when(universities.findById(item.getUniversityId())).thenReturn(Optional.empty());
        CartItemResponse missing = service().getCart(uid).get(0);
        assertEquals("", missing.universityName());
        assertEquals("TOUR_UNAVAILABLE", missing.cartStatus());

        UniversityEntity paused = university(item.getUniversityId(), "Test University");
        paused.setStatus(UniversityStatus.PAUSED);
        when(universities.findById(item.getUniversityId())).thenReturn(Optional.of(paused));
        assertEquals("TOUR_UNAVAILABLE", service().getCart(uid).get(0).cartStatus());
    }

    @Test
    void getCart_guideProfileMissing_blankNameAndGuideUnavailable() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);
        when(guides.findById(item.getGuideId())).thenReturn(Optional.empty());

        CartItemResponse cart = service().getCart(uid).get(0);

        assertEquals("", cart.guideName());
        assertEquals("GUIDE_UNAVAILABLE", cart.cartStatus());
    }

    @Test
    void getCart_guideNoLongerApproved_reportsGuideUnavailable() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);
        GuideProfileEntity suspended = guideProfile(item.getGuideId(), UUID.randomUUID());
        suspended.setStatus(GuideStatus.REJECTED);
        when(guides.findAllById(any())).thenReturn(List.of(suspended));

        assertEquals("GUIDE_UNAVAILABLE", service().getCart(uid).get(0).cartStatus());
    }

    @Test
    void getCart_timeNoLongerWithinAvailability_reportsTimeUnavailable() {
        UUID uid = UUID.randomUUID();
        BookingEntity item = cartItemFor(uid, futureStart());
        stubAvailableCartLookups(item);
        when(availabilityOccurrences.existsContaining(eq(item.getGuideId()), any(), any()))
                .thenReturn(false);

        assertEquals("TIME_UNAVAILABLE", service().getCart(uid).get(0).cartStatus());
    }

    @Test
    void getCart_batchesNameLookups_noPerItemFindById() {
        // Two cart items sharing one guide/offering/university: the batched prefetch fetches each
        // related entity ONCE for the whole cart, with NO per-item findById fan-out.
        UUID uid = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        Instant start = futureStart();
        BookingEntity i1 =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.DRAFT,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        BookingEntity i2 =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        BookingStatus.DRAFT,
                        start.plus(2, ChronoUnit.HOURS),
                        start.plus(3, ChronoUnit.HOURS));
        i1.setParticipantUserId(uid);
        i2.setParticipantUserId(uid);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(uid, BookingStatus.DRAFT))
                .thenReturn(List.of(i1, i2));
        TourOfferingEntity o = offering(offeringId, "Campus Walk");
        o.setStatus(TourStatus.ACTIVE);
        o.setPriceCents(5000L);
        when(offerings.findAllById(any())).thenReturn(List.of(o));
        GuideProfileEntity g = guideProfile(guideProfileId, guideUserId);
        g.setStatus(GuideStatus.VERIFIED);
        when(guides.findAllById(any())).thenReturn(List.of(g));
        when(users.findAllById(any())).thenReturn(List.of(user(guideUserId, "Jane Guide")));
        UniversityEntity u = university(universityId, "Test University");
        u.setStatus(UniversityStatus.ACTIVE);
        when(universities.findAllById(any())).thenReturn(List.of(u));
        when(availabilityOccurrences.existsContaining(eq(guideProfileId), any(), any()))
                .thenReturn(true);

        List<CartItemResponse> cart = service().getCart(uid);

        assertEquals(2, cart.size());
        assertEquals("Jane Guide", cart.get(0).guideName());
        assertEquals("AVAILABLE", cart.get(1).cartStatus());
        verify(offerings).findAllById(any());
        verify(guides).findAllById(any());
        verify(users).findAllById(any());
        verify(universities).findAllById(any());
        verify(offerings, never()).findById(any());
        verify(guides, never()).findById(any());
        verify(users, never()).findById(any());
        verify(universities, never()).findById(any());
    }

    @Test
    void removeCartItem_deletesDraft_andReturnsRemainingCart() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity item = upcomingBooking(participant.getId(), BookingStatus.DRAFT);
        when(bookings.findByIdAndParticipantUserIdAndStatus(
                        item.getId(), participant.getId(), BookingStatus.DRAFT))
                .thenReturn(Optional.of(item));
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of());

        assertTrue(service().removeCartItem(participant, item.getId()).isEmpty());
        verify(bookings).delete(item);
    }

    @Test
    void removeCartItem_unknownOrNonDraft_isNotFound() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        UUID itemId = UUID.randomUUID();
        when(bookings.findByIdAndParticipantUserIdAndStatus(
                        itemId, participant.getId(), BookingStatus.DRAFT))
                .thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service().removeCartItem(participant, itemId));
        verify(bookings, never()).delete(any());
    }

    // ── clearCart / expireStaleCartItems (CTL-91) ──────────────────────────────

    @Test
    void clearCart_deletesAllDraftItems_returnsEmpty() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        List<BookingEntity> items =
                List.of(
                        draftItem(participant.getId(), futureStart(), 60),
                        draftItem(participant.getId(), futureStart(), 60));
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(items);

        assertTrue(service().clearCart(participant).isEmpty());
        verify(bookings).deleteAll(items);
    }

    @Test
    void clearCart_emptyCart_isNoOp() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of());

        assertTrue(service().clearCart(participant).isEmpty());
        verify(bookings, never()).deleteAll(any());
    }

    @Test
    void expireStaleCartItems_marksStaleDraftsExpired_withSystemAuditRow() {
        BookingEntity stale =
                draftItem(UUID.randomUUID(), Instant.now().minus(1, ChronoUnit.HOURS), 60);
        when(bookings.findStaleDrafts(
                        eq(BookingStatus.DRAFT), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(stale));

        int expired = service().expireStaleCartItems();

        assertEquals(1, expired);
        assertEquals(BookingStatus.EXPIRED, stale.getStatus());
        assertNotNull(stale.getCancelledAt());
        verify(bookings).save(stale);

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals(BookingStatus.DRAFT, audit.getValue().getPreviousStatus());
        assertEquals(BookingStatus.EXPIRED, audit.getValue().getNewStatus());
        assertEquals(BookingActor.SYSTEM, audit.getValue().getActorType());
        assertNull(audit.getValue().getActorUserId());
        assertEquals("CART_EXPIRED", audit.getValue().getReasonCode());
    }

    @Test
    void expireStaleCartItems_noneStale_returnsZero_writesNothing() {
        when(bookings.findStaleDrafts(
                        eq(BookingStatus.DRAFT), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of());

        assertEquals(0, service().expireStaleCartItems());
        verify(bookings, never()).save(any());
        verifyNoInteractions(statusHistory);
    }

    // ── checkout ─────────────────────────────────────────────────────────────

    @Test
    void checkout_flipsAllDraftsToPending_withDeadlinesAndAuditRows() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Instant start1 = Instant.now().plus(3, ChronoUnit.DAYS);
        Instant start2 = Instant.now().plus(5, ChronoUnit.DAYS);
        BookingEntity i1 = draftItem(participant.getId(), start1, 60);
        BookingEntity i2 = draftItem(participant.getId(), start2, 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(i1, i2));
        stubCheckoutLookups(i1, TourStatus.ACTIVE);
        stubCheckoutLookups(i2, TourStatus.ACTIVE);
        stubNoOverlaps();
        when(bookings.saveAllAndFlush(any())).thenReturn(List.of(i1, i2));

        List<BookingDetailResponse> resp = service().checkout(participant);

        assertEquals(2, resp.size());
        assertEquals(BookingStatus.PENDING_GUIDE_ACCEPTANCE, i1.getStatus());
        assertEquals(BookingStatus.PENDING_GUIDE_ACCEPTANCE, i2.getStatus());
        assertNotNull(i1.getGuideResponseDeadlineAt());
        assertNotNull(i2.getGuideResponseDeadlineAt());
        assertEquals("WAITING_FOR_GUIDE", resp.get(0).status());

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory, times(2)).save(audit.capture());
        assertEquals(BookingStatus.DRAFT, audit.getAllValues().get(0).getPreviousStatus());
        assertEquals("CART_CHECKOUT", audit.getAllValues().get(0).getReasonCode());
    }

    @Test
    void checkout_emptyCart_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of());

        assertThrows(ValidationException.class, () -> service().checkout(participant));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_staleItemInsideNoticeWindow_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity stale =
                draftItem(participant.getId(), Instant.now().plus(2, ChronoUnit.HOURS), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(stale));
        stubCheckoutLookups(stale, TourStatus.ACTIVE);

        assertThrows(ValidationException.class, () -> service().checkout(participant));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_offeringNoLongerActive_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity item =
                draftItem(participant.getId(), Instant.now().plus(3, ChronoUnit.DAYS), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.PAUSED);

        ValidationException ex =
                assertThrows(ValidationException.class, () -> service().checkout(participant));
        assertTrue(ex.getMessage().contains(item.getBookingNumber()));
        assertEquals(BookingStatus.DRAFT, item.getStatus());
    }

    @Test
    void checkout_itemsOverlappingEachOther_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS);
        BookingEntity i1 = draftItem(participant.getId(), start, 60);
        BookingEntity i2 = draftItem(participant.getId(), start.plus(30, ChronoUnit.MINUTES), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(i1, i2));
        stubCheckoutLookups(i1, TourStatus.ACTIVE);
        stubCheckoutLookups(i2, TourStatus.ACTIVE);
        stubNoOverlaps();

        assertThrows(ValidationException.class, () -> service().checkout(participant));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_lostSlotRace_rollsBackWholeCart_andWritesNoAudit() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity item =
                draftItem(participant.getId(), Instant.now().plus(3, ChronoUnit.DAYS), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE);
        stubNoOverlaps();
        when(bookings.saveAllAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("excl_guide_no_overlap"));

        assertThrows(ValidationException.class, () -> service().checkout(participant));
        verifyNoInteractions(statusHistory);
    }

    @Test
    void checkout_nonExclusionIntegrityViolation_propagates_notMislabelledAsSlotTaken() {
        // CTL-36: parity with createBooking — a non-exclusion violation at checkout must propagate,
        // not be re-labelled "time slots were just taken".
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity item =
                draftItem(participant.getId(), Instant.now().plus(3, ChronoUnit.DAYS), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE);
        stubNoOverlaps();
        when(bookings.saveAllAndFlush(any()))
                .thenThrow(
                        new DataIntegrityViolationException(
                                "duplicate key value violates unique constraint"
                                        + " \"bookings_booking_number_key\""));

        assertThrows(DataIntegrityViolationException.class, () -> service().checkout(participant));
        verifyNoInteractions(statusHistory);
    }

    @Test
    void checkout_reSnapshotsPriceAndDuration_fromCurrentOffering() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        // Carted at 60 min / 5000¢; the offering has since changed to 30 min / 9000¢.
        BookingEntity item = draftItem(participant.getId(), start, 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE, 30, 9000L);
        stubNoOverlaps();
        when(bookings.saveAllAndFlush(any())).thenReturn(List.of(item));

        List<BookingDetailResponse> resp = service().checkout(participant);

        assertEquals(9000L, item.getBasePriceCents());
        assertEquals(9000L, item.getTotalCents());
        assertEquals(9000L, item.getGuideAmountCents());
        assertEquals(start.plus(30, ChronoUnit.MINUTES), item.getScheduledEndAt());
        assertEquals(start.plus(45, ChronoUnit.MINUTES), item.getReservedEndAt());
        assertEquals(30, resp.get(0).durationMin());
        assertEquals(9000L, resp.get(0).priceCents());
    }

    // ── checkout: guide-configured notice/advance/buffers
    // ─────────────────────────────────────────────────────────────────

    @Test
    void checkout_customMinNoticeMin_rejectsItemInsideGuidesStricterWindow() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        // 25h out -- fine against the OLD hardcoded 24h MIN_NOTICE, but this guide's settings now
        // require 48h notice, so checkout must reject it.
        BookingEntity item =
                draftItem(participant.getId(), Instant.now().plus(25, ChronoUnit.HOURS), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE);
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setMinNoticeMin((int) Duration.ofHours(48).toMinutes());
        when(settings.findByGuideId(item.getGuideId())).thenReturn(Optional.of(guideSettings));

        ValidationException ex =
                assertThrows(ValidationException.class, () -> service().checkout(participant));
        assertTrue(ex.getMessage().contains(item.getBookingNumber()));
        assertTrue(ex.getMessage().contains("48 hours"));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_minNoticeMinNotHourAligned_rendersMinutesNotTruncatedHours() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        // 60 min out -- inside this guide's 90-min window. Duration.toHours() TRUNCATES 90 minutes
        // to "1 hours" (wrong value, wrong grammar); the message must read "90 minutes" instead.
        BookingEntity item =
                draftItem(participant.getId(), Instant.now().plus(60, ChronoUnit.MINUTES), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE);
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setMinNoticeMin(90);
        when(settings.findByGuideId(item.getGuideId())).thenReturn(Optional.of(guideSettings));

        ValidationException ex =
                assertThrows(ValidationException.class, () -> service().checkout(participant));
        assertTrue(ex.getMessage().contains(item.getBookingNumber()));
        assertTrue(ex.getMessage().contains("90 minutes"));
        assertFalse(ex.getMessage().contains("1 hours"));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_customMaxAdvanceDays_acceptsItemBeyondDefaultThirtyDayLimit() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Instant start = Instant.now().plus(90, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        BookingEntity item = draftItem(participant.getId(), start, 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE);
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setMaxAdvanceDays(180);
        when(settings.findByGuideId(item.getGuideId())).thenReturn(Optional.of(guideSettings));
        stubNoOverlaps();
        when(bookings.saveAllAndFlush(any())).thenReturn(List.of(item));

        List<BookingDetailResponse> resp = service().checkout(participant);

        assertEquals(1, resp.size());
        assertEquals(BookingStatus.PENDING_GUIDE_ACCEPTANCE, item.getStatus());
    }

    @Test
    void checkout_customBuffers_reReservesUsingGuidesOwnSettings() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        BookingEntity item = draftItem(participant.getId(), start, 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE);
        GuideBookingSettingsEntity guideSettings = new GuideBookingSettingsEntity();
        guideSettings.setBufferBeforeMin(30);
        guideSettings.setBufferAfterMin(45);
        when(settings.findByGuideId(item.getGuideId())).thenReturn(Optional.of(guideSettings));
        stubNoOverlaps();
        when(bookings.saveAllAndFlush(any())).thenReturn(List.of(item));

        service().checkout(participant);

        assertEquals(start.minus(30, ChronoUnit.MINUTES), item.getReservedStartAt());
        assertEquals(
                start.plus(60, ChronoUnit.MINUTES).plus(45, ChronoUnit.MINUTES),
                item.getReservedEndAt());
    }

    @Test
    void checkout_availabilityRemovedSinceCartAdd_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity item =
                draftItem(participant.getId(), Instant.now().plus(3, ChronoUnit.DAYS), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        stubCheckoutLookups(item, TourStatus.ACTIVE);
        // The item was contained when it was added to the cart, but the guide has since edited
        // their availability so it no longer covers the scheduled time -- revalidateCartItem must
        // re-run the containment check at checkout, not just trust add-to-cart time.
        when(availabilityOccurrences.existsContaining(eq(item.getGuideId()), any(), any()))
                .thenReturn(false);

        ValidationException ex =
                assertThrows(ValidationException.class, () -> service().checkout(participant));
        assertTrue(ex.getMessage().contains(item.getBookingNumber()));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_guideNoLongerApproved_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        BookingEntity item =
                draftItem(participant.getId(), Instant.now().plus(3, ChronoUnit.DAYS), 60);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        TourOfferingEntity o = offering(item.getTourOfferingId(), "Tour");
        o.setStatus(TourStatus.ACTIVE);
        o.setGuideId(item.getGuideId());
        o.setUniversityId(item.getUniversityId());
        when(offerings.findById(item.getTourOfferingId())).thenReturn(Optional.of(o));
        GuideProfileEntity g = guideProfile(item.getGuideId(), UUID.randomUUID());
        g.setStatus(GuideStatus.REJECTED);
        when(guides.findById(item.getGuideId())).thenReturn(Optional.of(g));

        ValidationException ex =
                assertThrows(ValidationException.class, () -> service().checkout(participant));
        assertTrue(ex.getMessage().contains(item.getBookingNumber()));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_sameGuideBufferOverlap_isRejected() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        // Back-to-back with the SAME guide: scheduled windows touch but don't overlap, yet the
        // 15-min post-tour buffer makes the reserved intervals collide (guideClash only).
        BookingEntity i1 = draftItem(participant.getId(), start, 60);
        BookingEntity i2 = draftItem(participant.getId(), start.plus(60, ChronoUnit.MINUTES), 60);
        i2.setGuideId(i1.getGuideId());
        i2.setTourOfferingId(i1.getTourOfferingId());
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(i1, i2));
        stubCheckoutLookups(i1, TourStatus.ACTIVE);
        stubNoOverlaps();

        assertThrows(ValidationException.class, () -> service().checkout(participant));
        verify(bookings, never()).saveAllAndFlush(any());
    }

    @Test
    void checkout_sameGuideFarApart_noReservedOverlap_succeeds() {
        UserEntity participant = user(UUID.randomUUID(), "Pat");
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        // Same guide + offering but a week apart: the reserved windows do NOT overlap, so the
        // guideClash isBefore/isAfter conditions evaluate false in both loop directions and
        // checkout proceeds.
        BookingEntity i1 = draftItem(participant.getId(), start, 60);
        BookingEntity i2 = draftItem(participant.getId(), start.plus(7, ChronoUnit.DAYS), 60);
        i2.setGuideId(i1.getGuideId());
        i2.setTourOfferingId(i1.getTourOfferingId());
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participant.getId(), BookingStatus.DRAFT))
                .thenReturn(List.of(i1, i2));
        stubCheckoutLookups(i1, TourStatus.ACTIVE);
        stubNoOverlaps();
        when(bookings.saveAllAndFlush(any())).thenReturn(List.of(i1, i2));

        List<BookingDetailResponse> resp = service().checkout(participant);

        assertEquals(2, resp.size());
        verify(bookings).saveAllAndFlush(any());
    }

    // ── write-test fixtures ──────────────────────────────────────────────────

    /** Ids of a fully bookable offering wired into the lookup mocks. */
    private record Bookable(
            UUID offeringId, UUID guideProfileId, UUID guideUserId, UUID universityId) {}

    private Bookable stubBookableOffering() {
        return stubBookableOffering(UUID.randomUUID());
    }

    /**
     * Stubs an ACTIVE 60-min $50 offering by a VERIFIED guide (owned by {@code guideUserId}) at an
     * ACTIVE university.
     */
    private Bookable stubBookableOffering(UUID guideUserId) {
        UUID offeringId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();

        TourOfferingEntity o = offering(offeringId, "Campus Walk");
        o.setStatus(TourStatus.ACTIVE);
        o.setGuideId(guideProfileId);
        o.setUniversityId(universityId);
        o.setDurationMin(60);
        o.setPriceCents(5000L);
        when(offerings.findById(offeringId)).thenReturn(Optional.of(o));

        GuideProfileEntity g = guideProfile(guideProfileId, guideUserId);
        g.setStatus(GuideStatus.VERIFIED);
        when(guides.findById(guideProfileId)).thenReturn(Optional.of(g));

        UniversityEntity u = university(universityId, "Test University");
        u.setStatus(UniversityStatus.ACTIVE);
        when(universities.findById(universityId)).thenReturn(Optional.of(u));

        // Default: the scheduled interval IS covered by availability — lenient
        // because several tests fail earlier (own-tour, blank/malformed start, notice/advance
        // window) and never reach this check.
        lenient()
                .when(availabilityOccurrences.existsContaining(eq(guideProfileId), any(), any()))
                .thenReturn(true);
        // Default: no settings row for this guide -- falls back to the schema defaults (24h
        // notice, 30d advance, 0/15-min buffers), matching the pre-fix hardcoded behavior. Tests
        // that want CUSTOM settings override this with an explicit (non-lenient) stub.
        lenient().when(settings.findByGuideId(guideProfileId)).thenReturn(Optional.empty());

        return new Bookable(offeringId, guideProfileId, guideUserId, universityId);
    }

    private void stubNoOverlaps() {
        when(bookings
                        .existsByGuideIdAndStatusInAndReservedStartAtLessThanAndReservedEndAtGreaterThan(
                                any(), any(), any(), any()))
                .thenReturn(false);
        when(bookings
                        .existsByParticipantUserIdAndStatusInAndScheduledStartAtLessThanAndScheduledEndAtGreaterThan(
                                any(), any(), any(), any()))
                .thenReturn(false);
    }

    private static CreateBookingRequest validRequest(Bookable ctx, String notes) {
        return new CreateBookingRequest(
                ctx.offeringId().toString(),
                Instant.now().plus(3, ChronoUnit.DAYS).toString(),
                notes);
    }

    /** A booking 3 days out owned by the participant, in the given status. */
    private static BookingEntity upcomingBooking(UUID participantUserId, BookingStatus status) {
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        status,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(participantUserId);
        return b;
    }

    /** An unsaved DRAFT cart item owned by the participant (random offering/guide/university). */
    private static BookingEntity draftItem(UUID participantUserId, Instant start, int minutes) {
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.DRAFT,
                        start,
                        start.plus(minutes, ChronoUnit.MINUTES));
        b.setParticipantUserId(participantUserId);
        b.setBookingNumber("BK-" + b.getId().toString().substring(0, 8).toUpperCase());
        b.setReservedStartAt(start);
        b.setReservedEndAt(start.plus(minutes + 15, ChronoUnit.MINUTES));
        return b;
    }

    /**
     * Stubs the offering lookup (in the given status, wired to the item's guide/university ids)
     * plus, for ACTIVE offerings, a VERIFIED guide and an ACTIVE university. Returns the guide's
     * user id so happy-path tests can stub the display-name lookup.
     */
    private UUID stubCheckoutLookups(BookingEntity b, TourStatus offeringStatus) {
        return stubCheckoutLookups(b, offeringStatus, 60, 5000L);
    }

    /** Same, with an explicit current duration/price (checkout re-snapshots these). */
    private UUID stubCheckoutLookups(
            BookingEntity b, TourStatus offeringStatus, int durationMin, long priceCents) {
        TourOfferingEntity o = offering(b.getTourOfferingId(), "Campus Walk");
        o.setStatus(offeringStatus);
        o.setGuideId(b.getGuideId());
        o.setUniversityId(b.getUniversityId());
        o.setDurationMin(durationMin);
        o.setPriceCents(priceCents);
        when(offerings.findById(b.getTourOfferingId())).thenReturn(Optional.of(o));
        UUID guideUserId = UUID.randomUUID();
        if (offeringStatus == TourStatus.ACTIVE) {
            GuideProfileEntity g = guideProfile(b.getGuideId(), guideUserId);
            g.setStatus(GuideStatus.VERIFIED);
            when(guides.findById(b.getGuideId())).thenReturn(Optional.of(g));
            UniversityEntity u = university(b.getUniversityId(), "Test University");
            u.setStatus(UniversityStatus.ACTIVE);
            when(universities.findById(b.getUniversityId())).thenReturn(Optional.of(u));
            // Default: still within availability at checkout re-validation time —
            // lenient because some tests reject the item earlier (stale/notice-window, offering no
            // longer ACTIVE) and never reach this re-check.
            lenient()
                    .when(
                            availabilityOccurrences.existsContaining(
                                    eq(b.getGuideId()), any(), any()))
                    .thenReturn(true);
            // Default: no settings row for this guide -- schema defaults, same as
            // stubBookableOffering(); tests wanting custom settings override this explicitly.
            lenient().when(settings.findByGuideId(b.getGuideId())).thenReturn(Optional.empty());
        }
        return guideUserId;
    }

    /** Stubs the three name-resolution lookups used by toDetailResponse for this booking. */
    private void stubDetailLookups(BookingEntity b) {
        UUID guideUserId = UUID.randomUUID();
        when(offerings.findById(b.getTourOfferingId()))
                .thenReturn(Optional.of(offering(b.getTourOfferingId(), "Campus Walk")));
        when(guides.findById(b.getGuideId()))
                .thenReturn(Optional.of(guideProfile(b.getGuideId(), guideUserId)));
        when(users.findById(guideUserId)).thenReturn(Optional.of(user(guideUserId, "Jane Guide")));
        when(universities.findById(b.getUniversityId()))
                .thenReturn(Optional.of(university(b.getUniversityId(), "Test University")));
    }

    private static Instant futureStart() {
        return Instant.now().plus(3, ChronoUnit.DAYS);
    }

    /**
     * A DRAFT cart item at {@code start} (60 min, 5000-cent snapshot), wired into getCart's query.
     */
    private BookingEntity cartItemFor(UUID participantUserId, Instant start) {
        BookingEntity item =
                booking(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.DRAFT,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        item.setParticipantUserId(participantUserId);
        when(bookings.findByParticipantUserIdAndStatusOrderByCreatedAtAsc(
                        participantUserId, BookingStatus.DRAFT))
                .thenReturn(List.of(item));
        return item;
    }

    /**
     * Leniently stubs {@code toCartItem}'s five lookups so {@code item} reads AVAILABLE (ACTIVE
     * offering at the snapshot price, VERIFIED guide, ACTIVE university, within availability).
     * Tests override one lookup to force a specific {@link
     * com.CampusToursLive.domain.booking.CartItemStatus}; lenient because the EXPIRED path
     * short-circuits before most lookups.
     */
    private void stubAvailableCartLookups(BookingEntity item) {
        TourOfferingEntity o = offering(item.getTourOfferingId(), "Campus Walk");
        o.setStatus(TourStatus.ACTIVE);
        o.setPriceCents(5000L);
        lenient().when(offerings.findAllById(any())).thenReturn(List.of(o));
        UUID guideUserId = UUID.randomUUID();
        GuideProfileEntity g = guideProfile(item.getGuideId(), guideUserId);
        g.setStatus(GuideStatus.VERIFIED);
        lenient().when(guides.findAllById(any())).thenReturn(List.of(g));
        lenient()
                .when(users.findAllById(any()))
                .thenReturn(List.of(user(guideUserId, "Jane Guide")));
        UniversityEntity u = university(item.getUniversityId(), "Test University");
        u.setStatus(UniversityStatus.ACTIVE);
        lenient().when(universities.findAllById(any())).thenReturn(List.of(u));
        lenient()
                .when(availabilityOccurrences.existsContaining(eq(item.getGuideId()), any(), any()))
                .thenReturn(true);
    }

    // ── private helpers ──────────────────────────────────────────────────────

    /**
     * Creates a booking, stubs all three lookup repos with default values, and stubs the
     * findFirstBy... query to return it. Returns the entity so individual tests can tweak it (e.g.
     * set guideResponseDeadlineAt) before calling the service.
     */
    private BookingEntity buildBookingWithFullLookupStubs(
            UUID participantUserId, BookingStatus status, Instant start, Instant end) {
        UUID guideProfileId = UUID.randomUUID();
        UUID guideUserId = UUID.randomUUID();
        UUID offeringId = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();

        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        offeringId,
                        universityId,
                        status,
                        start,
                        end);
        b.setParticipantUserId(participantUserId);

        when(bookings
                        .findFirstByParticipantUserIdAndStatusAndScheduledStartAtAfterOrderByScheduledStartAtAsc(
                                eq(participantUserId), eq(status), any(Instant.class)))
                .thenReturn(Optional.of(b));
        when(offerings.findById(offeringId))
                .thenReturn(Optional.of(offering(offeringId, "Campus Walk")));
        when(guides.findById(guideProfileId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(users.findById(guideUserId)).thenReturn(Optional.of(user(guideUserId, "Jane Guide")));
        when(universities.findById(universityId))
                .thenReturn(Optional.of(university(universityId, "Test University")));

        return b;
    }

    // ── Guide inbox (accept / decline / list) ────────────────────────────────

    @Test
    void acceptBooking_confirmsPending_andRecordsGuideActor() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setGuideResponseDeadlineAt(Instant.now().plus(1, ChronoUnit.HOURS));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        when(bookings.save(b)).thenReturn(b);
        stubGuideDetailLookups(b);

        var resp = service().acceptBooking(guideUser, b.getId());
        assertEquals("CONFIRMED", resp.status());
        assertEquals(BookingStatus.CONFIRMED, b.getStatus());
        assertNotNull(b.getConfirmedAt());
        assertNull(b.getGuideResponseDeadlineAt());
        assertNull(resp.guideResponseDeadline());

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals(BookingActor.GUIDE, audit.getValue().getActorType());
        assertEquals("GUIDE_ACCEPTED", audit.getValue().getReasonCode());
    }

    @Test
    void acceptBooking_isIdempotent_whenAlreadyConfirmed() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        stubGuideDetailLookups(b);

        var resp = service().acceptBooking(guideUser, b.getId());
        assertEquals("CONFIRMED", resp.status());
        verify(bookings, never()).save(any());
        verify(statusHistory, never()).save(any());
    }

    @Test
    void acceptBooking_rejects_whenDeadlinePassed() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setGuideResponseDeadlineAt(Instant.now().minus(1, ChronoUnit.MINUTES));

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () -> service().acceptBooking(guideUser, b.getId()));
        assertTrue(ex.getMessage().toLowerCase().contains("expired"));
    }

    @Test
    void acceptBooking_rejects_whenWrongStatus() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CANCELLED_BY_PARTICIPANT,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));

        assertThrows(
                ValidationException.class, () -> service().acceptBooking(guideUser, b.getId()));
    }

    @Test
    void acceptBooking_notFound_whenNotOwned() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        UUID bookingId = UUID.randomUUID();

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(bookingId, guideProfileId)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service().acceptBooking(guideUser, bookingId));
    }

    @Test
    void declineBooking_declinesPending_withOptionalReason() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        when(bookings.save(b)).thenReturn(b);
        stubGuideDetailLookups(b);

        b.setGuideResponseDeadlineAt(Instant.now().plus(1, ChronoUnit.HOURS));
        var resp =
                service()
                        .declineBooking(
                                guideUser,
                                b.getId(),
                                new CancelBookingRequest("Schedule conflict"));
        assertEquals(BookingStatus.DECLINED_BY_GUIDE, b.getStatus());
        assertEquals(BookingActor.GUIDE, b.getCancellationActor());
        assertNotNull(b.getCancelledAt());
        assertNull(b.getGuideResponseDeadlineAt());
        assertNull(resp.guideResponseDeadline());
        assertEquals("Schedule conflict", b.getCancellationReason());
        assertEquals("CANCELLED", resp.status()); // displayStatus for DECLINED_BY_GUIDE

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals(BookingActor.GUIDE, audit.getValue().getActorType());
        assertEquals("GUIDE_DECLINED", audit.getValue().getReasonCode());
    }

    @Test
    void declineBooking_rejectsExpiredResponseWindow_withoutMutatingBooking() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(3, ChronoUnit.DAYS));
        Instant expired = Instant.now().minusSeconds(1);
        b.setGuideResponseDeadlineAt(expired);
        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));

        assertThrows(
                ValidationException.class,
                () -> service().declineBooking(guideUser, b.getId(), null));
        assertEquals(BookingStatus.PENDING_GUIDE_ACCEPTANCE, b.getStatus());
        assertEquals(expired, b.getGuideResponseDeadlineAt());
        verify(bookings, never()).save(any());
        verifyNoInteractions(statusHistory);
    }

    @Test
    void listForGuide_pending_queriesPendingStatus() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findActionablePendingForGuide(eq(guideProfileId), any(Instant.class)))
                .thenReturn(List.of());

        assertTrue(
                service()
                        .listForGuide(guideUser, BookingService.GuideBookingFilter.PENDING)
                        .isEmpty());
    }

    @Test
    void guideBookingFilter_isIndependentOfDefaultLocale() {
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
            assertEquals(
                    BookingService.GuideBookingFilter.PENDING,
                    BookingService.GuideBookingFilter.fromParam("PENDING"));
            assertEquals(
                    BookingService.GuideBookingFilter.UPCOMING,
                    BookingService.GuideBookingFilter.fromParam("UPCOMING"));
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }

    @Test
    void guideBookingFilter_fromParam_coversAllBranches() {
        assertEquals(
                BookingService.GuideBookingFilter.ALL,
                BookingService.GuideBookingFilter.fromParam(null));
        assertEquals(
                BookingService.GuideBookingFilter.ALL,
                BookingService.GuideBookingFilter.fromParam("  "));
        assertEquals(
                BookingService.GuideBookingFilter.PENDING,
                BookingService.GuideBookingFilter.fromParam("PENDING"));
        assertEquals(
                BookingService.GuideBookingFilter.UPCOMING,
                BookingService.GuideBookingFilter.fromParam(" upcoming "));
        assertEquals(
                BookingService.GuideBookingFilter.PAST,
                BookingService.GuideBookingFilter.fromParam("past"));
        assertEquals(
                BookingService.GuideBookingFilter.ALL,
                BookingService.GuideBookingFilter.fromParam("all"));
        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () -> BookingService.GuideBookingFilter.fromParam("expired"));
        assertTrue(ex.getMessage().contains("filter must be one of"));
    }

    @Test
    void listForGuide_upcoming_andAll_mergeChronologically() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant later = Instant.now().plus(3, ChronoUnit.DAYS);
        Instant sooner = Instant.now().plus(1, ChronoUnit.DAYS);

        BookingEntity pending =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        later,
                        later.plus(60, ChronoUnit.MINUTES));
        pending.setParticipantUserId(UUID.randomUUID());
        pending.setGuideResponseDeadlineAt(Instant.now().plus(1, ChronoUnit.HOURS));
        pending.setParticipantNotes("Meet at gate");

        BookingEntity confirmed =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.IN_PROGRESS,
                        sooner,
                        sooner.plus(60, ChronoUnit.MINUTES));
        confirmed.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings
                        .findByGuideIdAndStatusInAndScheduledEndAtGreaterThanEqualOrderByScheduledStartAtAsc(
                                eq(guideProfileId),
                                eq(List.of(BookingStatus.CONFIRMED, BookingStatus.IN_PROGRESS)),
                                any(Instant.class)))
                .thenReturn(List.of(confirmed));
        when(bookings.findActionablePendingForGuide(eq(guideProfileId), any(Instant.class)))
                .thenReturn(List.of(pending));
        stubGuideDetailLookups(pending);
        stubGuideDetailLookups(confirmed);

        var upcoming =
                service().listForGuide(guideUser, BookingService.GuideBookingFilter.UPCOMING);
        assertEquals(1, upcoming.size());
        assertEquals(confirmed.getId().toString(), upcoming.get(0).id());

        var all = service().listForGuide(guideUser, BookingService.GuideBookingFilter.ALL);
        assertEquals(2, all.size());
        assertEquals(confirmed.getId().toString(), all.get(0).id()); // sooner first
        assertEquals(pending.getId().toString(), all.get(1).id());
        assertEquals("Meet at gate", all.get(1).participantNotes());
        assertEquals("Sam Rivera", all.get(1).participantName());
    }

    @Test
    void listForGuide_requiresGuideProfile() {
        UUID guideUserId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        when(guides.findByUserId(guideUserId)).thenReturn(Optional.empty());

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () ->
                                service()
                                        .listForGuide(
                                                guideUser, BookingService.GuideBookingFilter.ALL));
        assertTrue(ex.getMessage().toLowerCase().contains("guide profile"));
    }

    @Test
    void acceptBooking_allowsNullDeadline() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setGuideResponseDeadlineAt(null);
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        when(bookings.save(b)).thenReturn(b);
        stubGuideDetailLookups(b);

        assertEquals("CONFIRMED", service().acceptBooking(guideUser, b.getId()).status());
    }

    @Test
    void declineBooking_isIdempotent_whenAlreadyDeclined() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.DECLINED_BY_GUIDE,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        stubGuideDetailLookups(b);

        service().declineBooking(guideUser, b.getId(), null);
        verify(bookings, never()).save(any());
    }

    @Test
    void declineBooking_rejects_whenWrongStatus_andNullBodySkipsReason() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity wrong =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        BookingEntity pending =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        Instant.now().plus(2, ChronoUnit.DAYS),
                        Instant.now().plus(2, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
        pending.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(wrong.getId(), guideProfileId))
                .thenReturn(Optional.of(wrong));
        when(bookings.findByIdAndGuideId(pending.getId(), guideProfileId))
                .thenReturn(Optional.of(pending));
        when(bookings.save(pending)).thenReturn(pending);
        stubGuideDetailLookups(pending);

        assertThrows(
                ValidationException.class,
                () -> service().declineBooking(guideUser, wrong.getId(), null));

        service().declineBooking(guideUser, pending.getId(), null);
        assertNull(pending.getCancellationReason());
        assertEquals(BookingStatus.DECLINED_BY_GUIDE, pending.getStatus());
    }

    @Test
    void listForGuide_past_mergesTerminalAndOverdueNewestFirst() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant olderStart = Instant.now().minus(5, ChronoUnit.DAYS);
        Instant newerStart = Instant.now().minus(1, ChronoUnit.DAYS);

        BookingEntity completed =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.COMPLETED,
                        olderStart,
                        olderStart.plus(60, ChronoUnit.MINUTES));
        completed.setParticipantUserId(UUID.randomUUID());

        BookingEntity overdue =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        newerStart,
                        newerStart.plus(60, ChronoUnit.MINUTES));
        overdue.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByGuideIdAndStatusInOrderByScheduledStartAtDesc(
                        eq(guideProfileId),
                        eq(
                                List.of(
                                        BookingStatus.COMPLETED,
                                        BookingStatus.PARTICIPANT_NO_SHOW,
                                        BookingStatus.GUIDE_NO_SHOW))))
                .thenReturn(List.of(completed));
        when(bookings.findByGuideIdAndStatusInAndScheduledEndAtLessThanOrderByScheduledStartAtDesc(
                        eq(guideProfileId),
                        eq(List.of(BookingStatus.CONFIRMED, BookingStatus.IN_PROGRESS)),
                        any()))
                .thenReturn(List.of(overdue));
        stubGuideDetailLookups(completed);
        stubGuideDetailLookups(overdue);

        var past = service().listForGuide(guideUser, BookingService.GuideBookingFilter.PAST);
        assertEquals(2, past.size());
        assertEquals(overdue.getId().toString(), past.get(0).id());
        assertEquals(completed.getId().toString(), past.get(1).id());
    }

    @Test
    void completeBooking_marksCompleted_andRecordsAudit() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().minus(2, ChronoUnit.HOURS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        when(bookings.save(b)).thenReturn(b);
        stubGuideDetailLookups(b);

        var resp = service().completeBooking(guideUser, b.getId());
        assertEquals("COMPLETED", resp.status());
        assertEquals(BookingStatus.COMPLETED, b.getStatus());
        assertNotNull(b.getCompletedAt());

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals("GUIDE_MARKED_COMPLETED", audit.getValue().getReasonCode());
    }

    @Test
    void completeBooking_isIdempotent_whenAlreadyCompleted() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().minus(2, ChronoUnit.HOURS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.COMPLETED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        stubGuideDetailLookups(b);

        service().completeBooking(guideUser, b.getId());
        verify(bookings, never()).save(any());
        verify(statusHistory, never()).save(any());
    }

    @Test
    void completeBooking_rejects_whenTourNotStarted() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().plus(2, ChronoUnit.HOURS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () -> service().completeBooking(guideUser, b.getId()));
        assertTrue(ex.getMessage().toLowerCase().contains("not started"));
    }

    @Test
    void markParticipantNoShow_setsStatus_andOptionalReason() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().minus(90, ChronoUnit.MINUTES);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        when(bookings.save(b)).thenReturn(b);
        stubGuideDetailLookups(b);

        var resp =
                service()
                        .markParticipantNoShow(
                                guideUser, b.getId(), new CancelBookingRequest("Never arrived"));
        assertEquals("PARTICIPANT_NO_SHOW", resp.status());
        assertEquals(BookingStatus.PARTICIPANT_NO_SHOW, b.getStatus());
        assertEquals(BookingActor.GUIDE, b.getCancellationActor());
        assertEquals("Never arrived", b.getCancellationReason());
        assertNotNull(b.getCancelledAt());

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals("GUIDE_MARKED_PARTICIPANT_NO_SHOW", audit.getValue().getReasonCode());
    }

    @Test
    void cancelConfirmedBooking_cancelsBeforeStart() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        when(bookings.save(b)).thenReturn(b);
        stubGuideDetailLookups(b);

        var resp =
                service()
                        .cancelConfirmedBooking(
                                guideUser,
                                b.getId(),
                                new CancelBookingRequest("Schedule conflict"));
        assertEquals("CANCELLED", resp.status());
        assertEquals(BookingStatus.CANCELLED_BY_GUIDE, b.getStatus());
        assertEquals(BookingActor.GUIDE, b.getCancellationActor());
        assertEquals("Schedule conflict", b.getCancellationReason());
        assertNotNull(b.getCancelledAt());

        ArgumentCaptor<BookingStatusHistoryEntity> audit =
                ArgumentCaptor.forClass(BookingStatusHistoryEntity.class);
        verify(statusHistory).save(audit.capture());
        assertEquals("GUIDE_CANCELLED", audit.getValue().getReasonCode());
    }

    @Test
    void cancelConfirmedBooking_isIdempotent_whenAlreadyCancelledByGuide() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CANCELLED_BY_GUIDE,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));
        b.setParticipantUserId(UUID.randomUUID());

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        stubGuideDetailLookups(b);

        service().cancelConfirmedBooking(guideUser, b.getId(), null);
        verify(bookings, never()).save(any());
        verify(statusHistory, never()).save(any());
    }

    @Test
    void cancelConfirmedBooking_rejects_whenAlreadyStarted() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().minus(1, ChronoUnit.HOURS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));

        ValidationException ex =
                assertThrows(
                        ValidationException.class,
                        () -> service().cancelConfirmedBooking(guideUser, b.getId(), null));
        assertTrue(ex.getMessage().toLowerCase().contains("started"));
    }

    @Test
    void cancelConfirmedBooking_rejects_whenWrongStatus() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.PENDING_GUIDE_ACCEPTANCE,
                        start,
                        start.plus(60, ChronoUnit.MINUTES));

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));

        assertThrows(
                ValidationException.class,
                () -> service().cancelConfirmedBooking(guideUser, b.getId(), null));
    }

    @Test
    void getPendingActionsForGuide_countsPendingAcceptance() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");

        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.countActionablePendingForGuide(eq(guideProfileId), any(Instant.class)))
                .thenReturn(3L);

        assertEquals(3L, service().getPendingActionsForGuide(guideUser).pendingAcceptance());
    }

    /** Name lookups for toGuideDetailResponse (participant + offering + university). */
    private void stubGuideDetailLookups(BookingEntity b) {
        when(offerings.findById(b.getTourOfferingId()))
                .thenReturn(Optional.of(offering(b.getTourOfferingId(), "Campus Walk")));
        when(users.findById(b.getParticipantUserId()))
                .thenReturn(Optional.of(user(b.getParticipantUserId(), "Sam Rivera")));
        when(universities.findById(b.getUniversityId()))
                .thenReturn(Optional.of(university(b.getUniversityId(), "Test University")));
    }

    @Test
    void getForGuide_returnsDetailWithStatusHistory() {
        UUID guideUserId = UUID.randomUUID();
        UUID guideProfileId = UUID.randomUUID();
        UserEntity guideUser = user(guideUserId, "Maya");
        BookingEntity b =
                booking(
                        UUID.randomUUID(),
                        guideProfileId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BookingStatus.CONFIRMED,
                        Instant.parse("2026-08-01T15:00:00Z"),
                        Instant.parse("2026-08-01T16:00:00Z"));
        when(guides.findByUserId(guideUserId))
                .thenReturn(Optional.of(guideProfile(guideProfileId, guideUserId)));
        when(bookings.findByIdAndGuideId(b.getId(), guideProfileId)).thenReturn(Optional.of(b));
        stubGuideDetailLookups(b);

        BookingStatusHistoryEntity created = new BookingStatusHistoryEntity();
        created.setNewStatus(BookingStatus.PENDING_GUIDE_ACCEPTANCE);
        created.setActorType(BookingActor.PARTICIPANT);
        created.setReasonCode("PARTICIPANT_CREATED");
        created.setCreatedAt(Instant.parse("2026-07-29T10:00:00Z"));

        BookingStatusHistoryEntity accepted = new BookingStatusHistoryEntity();
        accepted.setPreviousStatus(BookingStatus.PENDING_GUIDE_ACCEPTANCE);
        accepted.setNewStatus(BookingStatus.CONFIRMED);
        accepted.setActorType(BookingActor.GUIDE);
        accepted.setReasonCode("GUIDE_ACCEPTED");
        accepted.setCreatedAt(Instant.parse("2026-07-29T11:00:00Z"));

        when(statusHistory.findByBookingIdOrderByCreatedAtAsc(b.getId()))
                .thenReturn(List.of(created, accepted));

        var resp = service().getForGuide(guideUser, b.getId());

        assertEquals("CTL-TEST-001", resp.bookingNumber());
        assertEquals("CONFIRMED", resp.status());
        assertNotNull(resp.statusHistory());
        assertEquals(2, resp.statusHistory().size());
        assertEquals("GUIDE_ACCEPTED", resp.statusHistory().get(1).reasonCode());
    }
}

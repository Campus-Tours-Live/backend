package com.CampusToursLive.domain.tour;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.CampusToursLive.domain.guide.GuideProfileEntity;
import com.CampusToursLive.domain.guide.GuideProfileRepository;
import com.CampusToursLive.domain.guide.GuideStatus;
import com.CampusToursLive.domain.guide.GuideUniversityEntity;
import com.CampusToursLive.domain.guide.GuideUniversityRepository;
import com.CampusToursLive.domain.university.UniversityEntity;
import com.CampusToursLive.domain.university.UniversityRepository;
import com.CampusToursLive.domain.university.UniversityStatus;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRepository;
import com.CampusToursLive.error.NotFoundException;
import com.CampusToursLive.error.ValidationException;
import com.CampusToursLive.web.dto.TourDetailResponse;
import com.CampusToursLive.web.dto.TourSummaryResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Public marketplace discovery — only ACTIVE offerings from VERIFIED guides are visible. */
@ExtendWith(MockitoExtension.class)
class TourDiscoveryServiceTest {

    @Mock TourOfferingRepository offerings;
    @Mock GuideProfileRepository guides;
    @Mock GuideUniversityRepository guideUniversities;
    @Mock UniversityRepository universities;
    @Mock UserRepository users;

    private TourDiscoveryService service() {
        return new TourDiscoveryService(
                offerings, guides, guideUniversities, universities, users, new ObjectMapper());
    }

    private static TourOfferingEntity offering(UUID id, UUID guideId, UUID universityId) {
        TourOfferingEntity o = new TourOfferingEntity();
        o.setId(id);
        o.setGuideId(guideId);
        o.setUniversityId(universityId);
        o.setTitle("Campus walk");
        o.setSlug("campus-walk");
        o.setDescription("A great tour");
        o.setTopic(TourTopic.GENERAL_CAMPUS);
        o.setDurationMin(60);
        o.setPriceCents(4200L);
        o.setCurrency("USD");
        o.setLanguages("[\"en-US\"]");
        o.setFeatures("[\"Q_AND_A\"]");
        o.setCreatedAt(Instant.now());
        o.setAvgRating(new BigDecimal("4.50"));
        o.setReviewCount(12);
        return o;
    }

    @Test
    void listByGuide_queriesThatGuide_andMapsRowsLikeTheCatalog() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        when(offerings.findDiscoverableByGuide(eq(gid), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(offering(oid, gid, univId))));

        GuideProfileEntity guide = new GuideProfileEntity();
        guide.setId(gid);
        guide.setUserId(uid);
        when(guides.findAllById(List.of(gid))).thenReturn(List.of(guide));
        GuideUniversityEntity guideUniversity = new GuideUniversityEntity();
        guideUniversity.setId(UUID.randomUUID());
        guideUniversity.setGuideProfileId(gid);
        guideUniversity.setUniversityId(univId);
        when(guideUniversities.findByGuideProfileIdIn(List.of(gid)))
                .thenReturn(List.of(guideUniversity));
        UserEntity user = new UserEntity();
        user.setId(uid);
        user.setDisplayName("Maya Chen");
        when(users.findAllById(List.of(uid))).thenReturn(List.of(user));
        UniversityEntity university = new UniversityEntity();
        university.setId(univId);
        university.setName("North Coast University");
        university.setSlug("north-coast");
        university.setCity("Arcata");
        university.setRegion("CA");
        university.setStatus(UniversityStatus.ACTIVE);
        when(universities.findAllById(List.of(univId))).thenReturn(List.of(university));

        Page<TourSummaryResponse> res = service().listByGuide(gid, 0, 20);

        assertEquals(1, res.getTotalElements());
        assertEquals(oid.toString(), res.getContent().get(0).id());
    }

    /**
     * A guide's tour list is paginated too, so it must end on the unique {@code id} tiebreaker.
     * Otherwise tied offerings (same rating / review count / createdAt) can repeat or vanish across
     * pages.
     */
    @Test
    void listByGuide_sortEndsWithUniqueIdTiebreaker() {
        UUID gid = UUID.randomUUID();
        when(offerings.findDiscoverableByGuide(eq(gid), any(Pageable.class)))
                .thenReturn(Page.empty());

        service().listByGuide(gid, 0, 20);

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(offerings).findDiscoverableByGuide(eq(gid), page.capture());
        List<Sort.Order> orders = page.getValue().getSort().toList();
        Sort.Order last = orders.get(orders.size() - 1);
        assertEquals("id", last.getProperty());
        assertEquals(Sort.Direction.ASC, last.getDirection());
    }

    @Test
    void listByGuide_clampsPageAndLimit() {
        UUID gid = UUID.randomUUID();
        when(offerings.findDiscoverableByGuide(eq(gid), any(Pageable.class)))
                .thenReturn(Page.empty());

        service().listByGuide(gid, -3, 1000);

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(offerings).findDiscoverableByGuide(eq(gid), page.capture());
        assertEquals(0, page.getValue().getPageNumber()); // negative page floored to 0
        assertEquals(50, page.getValue().getPageSize()); // capped at MAX_LIMIT
    }

    @Test
    void list_mapsDiscoverableOfferings() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();

        TourOfferingEntity row = offering(oid, gid, univId);
        when(offerings.findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));

        GuideProfileEntity guide = new GuideProfileEntity();
        guide.setId(gid);
        guide.setUserId(uid);
        guide.setBio("Student guide");
        when(guides.findAllById(List.of(gid))).thenReturn(List.of(guide));

        // major/degree/entryYear now live on the guide's guide_universities row for THIS
        // offering's school, not on the flat guide_profiles row.
        GuideUniversityEntity guideUniversity = new GuideUniversityEntity();
        guideUniversity.setId(UUID.randomUUID());
        guideUniversity.setGuideProfileId(gid);
        guideUniversity.setUniversityId(univId);
        guideUniversity.setMajor("Computer Science");
        guideUniversity.setDegree("BS");
        guideUniversity.setEntryYear(2023);
        when(guideUniversities.findByGuideProfileIdIn(List.of(gid)))
                .thenReturn(List.of(guideUniversity));

        UserEntity user = new UserEntity();
        user.setId(uid);
        user.setDisplayName("Maya Chen");
        when(users.findAllById(List.of(uid))).thenReturn(List.of(user));

        UniversityEntity university = new UniversityEntity();
        university.setId(univId);
        university.setName("North Coast University");
        university.setSlug("north-coast");
        university.setCity("Arcata");
        university.setRegion("CA");
        university.setStatus(UniversityStatus.ACTIVE);
        university.setImageUrl("https://r2.example/Stanford%20University.png");
        when(universities.findAllById(List.of(univId))).thenReturn(List.of(university));

        Page<TourSummaryResponse> res =
                service().list(null, null, "", TourDiscoverySort.RECOMMENDED, 0, 20);

        assertEquals(1, res.getTotalElements());
        assertEquals(1, res.getContent().size());
        assertEquals(oid.toString(), res.getContent().get(0).id());
        assertEquals("North Coast University", res.getContent().get(0).universityName());
        assertEquals(
                "https://r2.example/Stanford%20University.png",
                res.getContent().get(0).universityImageUrl());
        assertEquals("Maya Chen", res.getContent().get(0).guideDisplayName());
        assertEquals("Computer Science", res.getContent().get(0).guideMajor());
        assertEquals("BS", res.getContent().get(0).guideDegree());
        assertEquals(2023, res.getContent().get(0).guideEntryYear());
        assertEquals(List.of("en-US"), res.getContent().get(0).languages());
        assertEquals(List.of("Q_AND_A"), res.getContent().get(0).features());
        assertEquals(true, res.getContent().get(0).isNew());
        assertEquals(4200L, res.getContent().get(0).priceCents());
        assertEquals(4.5, res.getContent().get(0).avgRating());
        assertEquals(12, res.getContent().get(0).reviewCount());
    }

    @Test
    void list_picksTheGuideUniversityRow_matchingTheOfferingsOwnSchool() {
        // A guide can hold guide_universities rows for several schools; the card must show the
        // major/degree for THIS offering's university, not just any row on the guide.
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        UUID otherUnivId = UUID.randomUUID();

        TourOfferingEntity row = offering(oid, gid, univId);
        when(offerings.findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));

        GuideProfileEntity guide = new GuideProfileEntity();
        guide.setId(gid);
        guide.setUserId(uid);
        when(guides.findAllById(List.of(gid))).thenReturn(List.of(guide));

        GuideUniversityEntity otherSchoolRow = new GuideUniversityEntity();
        otherSchoolRow.setId(UUID.randomUUID());
        otherSchoolRow.setGuideProfileId(gid);
        otherSchoolRow.setUniversityId(otherUnivId);
        otherSchoolRow.setMajor("Wrong School Major");
        otherSchoolRow.setDegree("Wrong School Degree");

        GuideUniversityEntity thisOfferingsSchoolRow = new GuideUniversityEntity();
        thisOfferingsSchoolRow.setId(UUID.randomUUID());
        thisOfferingsSchoolRow.setGuideProfileId(gid);
        thisOfferingsSchoolRow.setUniversityId(univId);
        thisOfferingsSchoolRow.setMajor("Correct Major");
        thisOfferingsSchoolRow.setDegree("Correct Degree");

        when(guideUniversities.findByGuideProfileIdIn(List.of(gid)))
                .thenReturn(List.of(otherSchoolRow, thisOfferingsSchoolRow));

        UserEntity user = new UserEntity();
        user.setId(uid);
        user.setDisplayName("Maya Chen");
        when(users.findAllById(List.of(uid))).thenReturn(List.of(user));

        UniversityEntity university = new UniversityEntity();
        university.setId(univId);
        university.setName("North Coast University");
        when(universities.findAllById(List.of(univId))).thenReturn(List.of(university));

        Page<TourSummaryResponse> res =
                service().list(null, null, "", TourDiscoverySort.RECOMMENDED, 0, 20);

        assertEquals("Correct Major", res.getContent().get(0).guideMajor());
        assertEquals("Correct Degree", res.getContent().get(0).guideDegree());
    }

    @Test
    void list_guideMajorAndDegreeAreNull_whenNoGuideUniversityRowMatchesTheOffering() {
        // No guide_universities row at all for this offering's university → the card degrades
        // gracefully (null major/degree) instead of throwing.
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();

        TourOfferingEntity row = offering(oid, gid, univId);
        when(offerings.findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));

        GuideProfileEntity guide = new GuideProfileEntity();
        guide.setId(gid);
        guide.setUserId(uid);
        when(guides.findAllById(List.of(gid))).thenReturn(List.of(guide));
        // No stub for guideUniversities.findByGuideProfileIdIn(...) → Mockito's default empty list.

        UserEntity user = new UserEntity();
        user.setId(uid);
        user.setDisplayName("Maya Chen");
        when(users.findAllById(List.of(uid))).thenReturn(List.of(user));

        UniversityEntity university = new UniversityEntity();
        university.setId(univId);
        university.setName("North Coast University");
        when(universities.findAllById(List.of(univId))).thenReturn(List.of(university));

        Page<TourSummaryResponse> res =
                service().list(null, null, "", TourDiscoverySort.RECOMMENDED, 0, 20);

        assertNull(res.getContent().get(0).guideMajor());
        assertNull(res.getContent().get(0).guideDegree());
    }

    @Test
    void list_passesPriceBoundsToRepository() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list(null, null, "", 500, 2000, null, null, TourDiscoverySort.RECOMMENDED, 0, 20);

        verify(offerings)
                .findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        eq(500),
                        eq(2000),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void list_allowsEqualMinAndMaxPrice() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service()
                .list(null, null, "", 3000, 3000, null, null, TourDiscoverySort.RECOMMENDED, 0, 20);

        verify(offerings)
                .findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        eq(3000),
                        eq(3000),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void list_rejectsNegativePriceBounds() {
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .list(
                                        null,
                                        null,
                                        "",
                                        -1,
                                        null,
                                        null,
                                        null,
                                        TourDiscoverySort.RECOMMENDED,
                                        0,
                                        20));
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .list(
                                        null,
                                        null,
                                        "",
                                        null,
                                        -1,
                                        null,
                                        null,
                                        TourDiscoverySort.RECOMMENDED,
                                        0,
                                        20));
        verifyNoInteractions(offerings);
    }

    @Test
    void list_rejectsMinPriceAboveMax() {
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .list(
                                        null,
                                        null,
                                        "",
                                        900,
                                        100,
                                        null,
                                        null,
                                        TourDiscoverySort.RECOMMENDED,
                                        0,
                                        20));
        verifyNoInteractions(offerings);
    }

    @Test
    void list_clampsLimitToFifty() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list(null, null, "", TourDiscoverySort.RECOMMENDED, 0, 100);

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(offerings)
                .findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        page.capture());
        assertEquals(50, page.getValue().getPageSize());
    }

    @Test
    void list_clampsLimitToOne_whenBelowMinimum() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list(null, null, "", TourDiscoverySort.RECOMMENDED, 0, 0);

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(offerings)
                .findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        page.capture());
        assertEquals(1, page.getValue().getPageSize());
    }

    @Test
    void list_throws422_whenUniversityIdInvalid() {
        assertThrows(
                ValidationException.class,
                () -> service().list("bad-id", null, "", TourDiscoverySort.RECOMMENDED, 0, 20));
    }

    @Test
    void list_throws422_whenTopicInvalid() {
        assertThrows(
                ValidationException.class,
                () ->
                        service()
                                .list(
                                        null,
                                        List.of("NOT_A_TOPIC"),
                                        "",
                                        TourDiscoverySort.RECOMMENDED,
                                        0,
                                        20));
    }

    @Test
    void list_singleTopic_filtersByThatTopic() {
        when(offerings.findDiscoverable(
                        eq(null),
                        eq(true),
                        eq(List.of(TourTopic.DORM_HOUSING)),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list(null, List.of("DORM_HOUSING"), "", TourDiscoverySort.RECOMMENDED, 0, 20);

        verify(offerings)
                .findDiscoverable(
                        eq(null),
                        eq(true),
                        eq(List.of(TourTopic.DORM_HOUSING)),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void escapeLike_escapesWildcards() {
        assertEquals("!%!_!!", TourDiscoveryService.escapeLike("%_!"));
        assertEquals("plain text", TourDiscoveryService.escapeLike("plain text"));
    }

    @Test
    void list_sortsByPriceAscending() {
        assertFirstSortOrder(TourDiscoverySort.PRICE_ASC, "priceCents", Sort.Direction.ASC);
    }

    @Test
    void list_sortsByPriceDescending() {
        assertFirstSortOrder(TourDiscoverySort.PRICE_DESC, "priceCents", Sort.Direction.DESC);
    }

    @Test
    void list_sortsByRating() {
        assertFirstSortOrder(TourDiscoverySort.RATING, "avgRating", Sort.Direction.DESC);
    }

    /**
     * Every sort must end on a unique key, or tied rows (same price/title, same createdAt) have no
     * stable order under LIMIT/OFFSET and a tour can repeat across pages or never appear.
     */
    @ParameterizedTest
    @EnumSource(TourDiscoverySort.class)
    void list_everySortEndsWithUniqueIdTiebreaker(TourDiscoverySort sort) {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list(null, null, "", sort, 0, 20);

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(offerings)
                .findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        page.capture());
        List<Sort.Order> orders = page.getValue().getSort().toList();
        Sort.Order last = orders.get(orders.size() - 1);
        assertEquals("id", last.getProperty());
        assertEquals(Sort.Direction.ASC, last.getDirection());
    }

    private void assertFirstSortOrder(
            TourDiscoverySort sort, String property, Sort.Direction direction) {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list(null, null, "", sort, 0, 20);

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(offerings)
                .findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        page.capture());
        Sort.Order first = page.getValue().getSort().iterator().next();
        assertEquals(property, first.getProperty());
        assertEquals(direction, first.getDirection());
    }

    @Test
    void parseSort_defaultsToRecommended_whenBlank() {
        assertEquals(TourDiscoverySort.RECOMMENDED, TourDiscoveryService.parseSort("  "));
    }

    @Test
    void parseSort_throws422_whenUnknown() {
        assertThrows(ValidationException.class, () -> TourDiscoveryService.parseSort("NEWEST"));
    }

    @Test
    void getById_returnsDetail_whenDiscoverable() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        TourOfferingEntity row = offering(oid, gid, univId);

        when(offerings.findDiscoverableById(oid)).thenReturn(Optional.of(row));

        GuideProfileEntity guide = new GuideProfileEntity();
        guide.setId(gid);
        guide.setUserId(uid);
        guide.setStatus(GuideStatus.VERIFIED);
        guide.setBio("Bio text");
        when(guides.findAllById(List.of(gid))).thenReturn(List.of(guide));

        UserEntity user = new UserEntity();
        user.setId(uid);
        user.setDisplayName("Maya Chen");
        when(users.findAllById(List.of(uid))).thenReturn(List.of(user));

        UniversityEntity university = new UniversityEntity();
        university.setId(univId);
        university.setName("North Coast University");
        university.setSlug("north-coast");
        university.setCity("Arcata");
        university.setRegion("CA");
        university.setImageUrl("https://r2.example/Stanford%20University.png");
        when(universities.findAllById(List.of(univId))).thenReturn(List.of(university));

        TourDetailResponse res = service().getById(oid);
        assertEquals("Campus walk", res.title());
        assertEquals("A great tour", res.description());
        assertEquals(List.of("en-US"), res.languages());
        assertEquals(List.of("Q_AND_A"), res.features());
        assertEquals("north-coast", res.universitySlug());
        assertEquals("Bio text", res.guideBio());
        assertEquals("https://r2.example/Stanford%20University.png", res.universityImageUrl());
    }

    @Test
    void getById_throws404_whenNotDiscoverable() {
        UUID oid = UUID.randomUUID();
        when(offerings.findDiscoverableById(oid)).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class, () -> service().getById(oid));
    }

    @Test
    void getById_throws404_whenGuideMissingFromLookup() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        when(offerings.findDiscoverableById(oid))
                .thenReturn(Optional.of(offering(oid, gid, univId)));
        when(guides.findAllById(List.of(gid))).thenReturn(List.of());
        when(universities.findAllById(List.of(univId))).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> service().getById(oid));
    }

    // ---- parse edge cases ----

    @Test
    void list_parsesValidUniversityId_andTreatsNullQueryAsEmpty() {
        UUID univId = UUID.randomUUID();
        when(offerings.findDiscoverable(
                        eq(univId),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list(univId.toString(), null, null, TourDiscoverySort.RECOMMENDED, 0, 20);

        verify(offerings)
                .findDiscoverable(
                        eq(univId),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void list_treatsBlankUniversityIdAndTopicAsAbsent() {
        when(offerings.findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service().list("   ", List.of("   "), "", TourDiscoverySort.RECOMMENDED, 0, 20);

        verify(offerings)
                .findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void parseSort_defaultsToRecommended_whenNull() {
        assertEquals(TourDiscoverySort.RECOMMENDED, TourDiscoveryService.parseSort(null));
    }

    @Test
    void parseSort_parsesValidValueCaseInsensitively() {
        assertEquals(TourDiscoverySort.PRICE_ASC, TourDiscoveryService.parseSort("price_asc"));
    }

    // ---- parseTopics ----

    @Test
    void parseTopics_mergesRepeatedAndCommaTokensDedupedInOrder() {
        // Repeated params, each possibly comma-joined, merge into one deduped set.
        assertThat(
                        TourDiscoveryService.parseTopics(
                                List.of("GENERAL_CAMPUS,DORM_HOUSING", "DORM_HOUSING")))
                .containsExactly(TourTopic.GENERAL_CAMPUS, TourTopic.DORM_HOUSING);
    }

    @Test
    void parseTopics_trimsAndDropsEmptyTokensWithoutError() {
        assertThat(TourDiscoveryService.parseTopics(List.of(" GENERAL_CAMPUS , ", "", "  ")))
                .containsExactly(TourTopic.GENERAL_CAMPUS);
    }

    @Test
    void parseTopics_nullOrAllEmptyMeansNoFilter() {
        assertThat(TourDiscoveryService.parseTopics(null)).isEmpty();
        assertThat(TourDiscoveryService.parseTopics(List.of("", " "))).isEmpty();
    }

    @Test
    void parseTopics_fullSetMeansNoFilter() {
        List<String> all = Arrays.stream(TourTopic.values()).map(Enum::name).toList();
        assertThat(TourDiscoveryService.parseTopics(all)).isEmpty();
    }

    @Test
    void parseTopics_isCaseSensitiveExactMatch() {
        // Lowercase is NOT accepted (exact enum-name match).
        assertThatThrownBy(() -> TourDiscoveryService.parseTopics(List.of("general_campus")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void parseTopics_unknownNonEmptyTokenThrows() {
        assertThatThrownBy(() -> TourDiscoveryService.parseTopics(List.of("NOT_A_TOPIC")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void parseTopics_nullElementInListIsSkipped() {
        // Repeated params can arrive with a null element; it must be skipped, not NPE.
        assertThat(TourDiscoveryService.parseTopics(Arrays.asList(null, "GENERAL_CAMPUS")))
                .containsExactly(TourTopic.GENERAL_CAMPUS);
    }

    @Test
    void parseTopics_fullSetWithDuplicatesStillMeansNoFilter() {
        List<String> all =
                new ArrayList<>(Arrays.stream(TourTopic.values()).map(Enum::name).toList());
        all.add("GENERAL_CAMPUS"); // duplicate — deduped set still equals the full enum
        assertThat(TourDiscoveryService.parseTopics(all)).isEmpty();
    }

    @Test
    void parseTopics_unknownAfterValidStillThrows() {
        assertThatThrownBy(
                        () -> TourDiscoveryService.parseTopics(List.of("GENERAL_CAMPUS", "NOPE")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void parseTopics_fullSetMissingOneStillFilters() {
        List<String> sevenOfEight =
                Arrays.stream(TourTopic.values()).map(Enum::name).skip(1).toList();
        assertThat(TourDiscoveryService.parseTopics(sevenOfEight))
                .hasSize(TourTopic.values().length - 1);
    }

    // ---- list(...) multi-topic wiring ----

    @Test
    void list_noTopicParam_doesNotFilterByTopic() {
        when(offerings.findDiscoverable(
                        isNull(),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());
        service().list(null, null, "", TourDiscoverySort.RECOMMENDED, 0, 20);
        verify(offerings)
                .findDiscoverable(
                        isNull(),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void list_topicSubset_filtersByThoseTopics() {
        when(offerings.findDiscoverable(
                        isNull(),
                        eq(true),
                        eq(List.of(TourTopic.GENERAL_CAMPUS, TourTopic.DORM_HOUSING)),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());
        service()
                .list(
                        null,
                        List.of("GENERAL_CAMPUS", "DORM_HOUSING"),
                        "",
                        TourDiscoverySort.RECOMMENDED,
                        0,
                        20);
        verify(offerings)
                .findDiscoverable(
                        isNull(),
                        eq(true),
                        eq(List.of(TourTopic.GENERAL_CAMPUS, TourTopic.DORM_HOUSING)),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    // ---- toSummary / toDetail fallbacks (null topic, missing guide user) ----

    @Test
    void list_nullTopic_andMissingGuideUser_useFallbacks() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        TourOfferingEntity row = offering(oid, gid, univId);
        row.setTopic(null);
        when(offerings.findDiscoverable(
                        eq(null),
                        eq(false),
                        anyList(),
                        eq(""),
                        isNull(),
                        isNull(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));
        stubGuideUserUniversity(gid, uid, univId, false);

        Page<TourSummaryResponse> res =
                service().list(null, null, "", TourDiscoverySort.RECOMMENDED, 0, 20);

        assertEquals(1, res.getTotalElements());
        assertNull(res.getContent().get(0).topic());
        assertEquals("Guide", res.getContent().get(0).guideDisplayName());
    }

    @Test
    void getById_nullTopic_missingUser_nullLanguages_useFallbacks() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        TourOfferingEntity row = offering(oid, gid, univId);
        row.setTopic(null);
        row.setLanguages(null);
        when(offerings.findDiscoverableById(oid)).thenReturn(Optional.of(row));
        stubGuideUserUniversity(gid, uid, univId, false);

        TourDetailResponse res = service().getById(oid);

        assertNull(res.topic());
        assertEquals("Guide", res.guideDisplayName());
        assertEquals(List.of(), res.languages());
    }

    @Test
    void getById_throws404_whenUniversityMissingFromLookup() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        when(offerings.findDiscoverableById(oid))
                .thenReturn(Optional.of(offering(oid, gid, univId)));
        GuideProfileEntity guide = new GuideProfileEntity();
        guide.setId(gid);
        guide.setUserId(uid);
        when(guides.findAllById(List.of(gid))).thenReturn(List.of(guide));
        when(universities.findAllById(List.of(univId))).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> service().getById(oid));
    }

    @Test
    void getById_nullAvgRating_yieldsZero() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        TourOfferingEntity row = offering(oid, gid, univId);
        row.setAvgRating(null);
        when(offerings.findDiscoverableById(oid)).thenReturn(Optional.of(row));
        stubGuideUserUniversity(gid, uid, univId, true);

        assertEquals(0.0, service().getById(oid).avgRating());
    }

    @Test
    void toSummaries_emptyInput_returnsEmptyWithoutLookups() {
        assertEquals(List.of(), service().toSummaries(List.of()));
        verifyNoInteractions(guides, universities, users, guideUniversities);
    }

    @Test
    void toSummaries_preservesInputOrder() {
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        TourOfferingEntity first = offering(UUID.randomUUID(), gid, univId);
        first.setTitle("First");
        TourOfferingEntity second = offering(UUID.randomUUID(), gid, univId);
        second.setTitle("Second");
        stubGuideUserUniversity(gid, uid, univId, true);

        List<TourSummaryResponse> res = service().toSummaries(List.of(second, first));

        assertThat(res).extracting(TourSummaryResponse::title).containsExactly("Second", "First");
        assertEquals("Maya Chen", res.get(0).guideDisplayName());
    }

    // ---- readLanguages branches ----

    @Test
    void getById_blankLanguages_yieldEmptyList() {
        assertEquals(List.of(), detailWithLanguages("   ").languages());
    }

    @Test
    void getById_malformedLanguages_yieldEmptyList() {
        assertEquals(List.of(), detailWithLanguages("not-json").languages());
    }

    @Test
    void getById_jsonNullLanguages_yieldEmptyList() {
        assertEquals(List.of(), detailWithLanguages("null").languages());
    }

    @Test
    void getById_filtersNullAndBlankLanguageEntries() {
        TourDetailResponse res = detailWithLanguages("[\"en-US\", null, \"  \", \"fr-FR\"]");
        assertEquals(List.of("en-US", "fr-FR"), res.languages());
    }

    @Test
    void getById_normalizesLegacyLanguagesWithoutDroppingMalformedLabels() {
        TourDetailResponse res =
                detailWithLanguages("[\" en-us \",\"EN-US\",\"zh-hant-tw\",\"en_US\"]");
        assertEquals(List.of("en-US", "zh-Hant-TW", "en_US"), res.languages());
    }

    @Test
    void list_normalizesLegacyLanguages() {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID universityId = UUID.randomUUID();
        TourOfferingEntity row = offering(oid, gid, universityId);
        row.setLanguages("[\"en-us\",\"EN-US\"]");
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));
        stubGuideUserUniversity(gid, uid, universityId, true);

        assertEquals(
                List.of("en-US"),
                service()
                        .list(null, null, null, TourDiscoverySort.RECOMMENDED, 0, 20)
                        .getContent()
                        .get(0)
                        .languages());
        assertEquals("[\"en-us\",\"EN-US\"]", row.getLanguages());
    }

    // ---- helpers ----

    private void stubGuideUserUniversity(UUID gid, UUID uid, UUID univId, boolean userPresent) {
        GuideProfileEntity guide = new GuideProfileEntity();
        guide.setId(gid);
        guide.setUserId(uid);
        guide.setBio("Bio");
        when(guides.findAllById(List.of(gid))).thenReturn(List.of(guide));
        if (userPresent) {
            UserEntity user = new UserEntity();
            user.setId(uid);
            user.setDisplayName("Maya Chen");
            when(users.findAllById(List.of(uid))).thenReturn(List.of(user));
        } else {
            when(users.findAllById(List.of(uid))).thenReturn(List.of());
        }
        UniversityEntity u = new UniversityEntity();
        u.setId(univId);
        u.setName("North Coast University");
        u.setSlug("north-coast");
        u.setCity("Arcata");
        u.setRegion("CA");
        when(universities.findAllById(List.of(univId))).thenReturn(List.of(u));
    }

    private TourDetailResponse detailWithLanguages(String languagesJson) {
        UUID oid = UUID.randomUUID();
        UUID gid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        UUID univId = UUID.randomUUID();
        TourOfferingEntity row = offering(oid, gid, univId);
        row.setLanguages(languagesJson);
        when(offerings.findDiscoverableById(oid)).thenReturn(Optional.of(row));
        stubGuideUserUniversity(gid, uid, univId, true);
        return service().getById(oid);
    }

    @Test
    void list_passesDistinctDurationsToRepository() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service()
                .list(
                        null,
                        null,
                        "",
                        null,
                        null,
                        Arrays.asList(30, null, 45, 30),
                        null,
                        TourDiscoverySort.RECOMMENDED,
                        0,
                        20);

        verify(offerings)
                .findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        eq(true),
                        eq(List.of(30, 45)),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void list_treatsEmptyDurationsAsNoFilter() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service()
                .list(
                        null,
                        null,
                        "",
                        null,
                        null,
                        List.of(),
                        null,
                        TourDiscoverySort.RECOMMENDED,
                        0,
                        20);

        verify(offerings)
                .findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        eq(false),
                        eq(List.of(0)),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class));
    }

    @Test
    void list_canonicalisesAndDedupesLanguages() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service()
                .list(
                        null,
                        null,
                        "",
                        null,
                        null,
                        null,
                        Arrays.asList("es", null, "zh-hans", "ES", " ", "es"),
                        TourDiscoverySort.RECOMMENDED,
                        0,
                        20);

        verify(offerings)
                .findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        eq(true),
                        eq("es,zh-Hans"),
                        any(Pageable.class));
    }

    @Test
    void list_treatsMissingOrEmptyLanguagesAsNoFilter() {
        when(offerings.findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyString(),
                        any(Pageable.class)))
                .thenReturn(Page.empty());

        service()
                .list(null, null, "", null, null, null, null, TourDiscoverySort.RECOMMENDED, 0, 20);

        service()
                .list(
                        null,
                        null,
                        "",
                        null,
                        null,
                        null,
                        List.of(),
                        TourDiscoverySort.RECOMMENDED,
                        0,
                        20);

        verify(offerings, times(2))
                .findDiscoverable(
                        any(),
                        anyBoolean(),
                        anyList(),
                        any(),
                        any(),
                        any(),
                        anyBoolean(),
                        any(),
                        eq(false),
                        eq(""),
                        any(Pageable.class));
    }

    @Test
    void list_rejectsMalformedLanguage() {
        assertThatThrownBy(
                        () ->
                                service()
                                        .list(
                                                null,
                                                null,
                                                "",
                                                null,
                                                null,
                                                null,
                                                List.of("es", "not a tag!"),
                                                TourDiscoverySort.RECOMMENDED,
                                                0,
                                                20))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Unsupported language: not a tag!");
        verifyNoInteractions(offerings);
    }

    @Test
    void list_rejectsUnsupportedDuration() {
        assertThatThrownBy(
                        () ->
                                service()
                                        .list(
                                                null,
                                                null,
                                                "",
                                                null,
                                                null,
                                                List.of(30, 75),
                                                null,
                                                TourDiscoverySort.RECOMMENDED,
                                                0,
                                                20))
                .isInstanceOf(ValidationException.class)
                .hasMessage("durationMin must be one of 30, 45, 60, 90");
        verifyNoInteractions(offerings);
    }
}

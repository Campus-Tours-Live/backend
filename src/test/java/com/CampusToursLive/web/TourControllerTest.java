package com.CampusToursLive.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.CampusToursLive.domain.booking.SlotGenerationService;
import com.CampusToursLive.domain.tour.TourDiscoveryService;
import com.CampusToursLive.domain.tour.TourDiscoverySort;
import com.CampusToursLive.error.NotFoundException;
import com.CampusToursLive.error.ValidationException;
import com.CampusToursLive.web.dto.OfferingAvailabilityPreviewResponse;
import com.CampusToursLive.web.dto.SlotResponse;
import com.CampusToursLive.web.dto.TourDetailResponse;
import com.CampusToursLive.web.dto.TourSummaryResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = TourController.class,
        excludeAutoConfiguration = {
            SecurityAutoConfiguration.class,
            OAuth2ResourceServerAutoConfiguration.class
        })
class TourControllerTest {

    @Autowired private MockMvc mvc;

    @MockitoBean private TourDiscoveryService discovery;
    @MockitoBean private SlotGenerationService slots;

    @Test
    void list_returnsEnvelope() throws Exception {
        TourSummaryResponse row =
                new TourSummaryResponse(
                        "t1",
                        "Campus walk",
                        "campus-walk",
                        "GENERAL_CAMPUS",
                        "u1",
                        "North Coast University",
                        "https://r2.example/Stanford%20University.png",
                        "g1",
                        "Maya Chen",
                        "Computer Science",
                        "BS",
                        2023,
                        60,
                        4200L,
                        "USD",
                        4.5,
                        12,
                        List.of("en-US"),
                        List.of("Q_AND_A"),
                        true);
        when(discovery.list(
                        null,
                        null,
                        "",
                        null,
                        null,
                        null,
                        null,
                        TourDiscoverySort.RECOMMENDED,
                        0,
                        20))
                .thenReturn(new PageImpl<>(List.of(row)));

        mvc.perform(get("/tours"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value("t1"))
                .andExpect(
                        jsonPath("$.data.items[0].universityImageUrl")
                                .value("https://r2.example/Stanford%20University.png"))
                .andExpect(jsonPath("$.data.items[0].guideDisplayName").value("Maya Chen"))
                .andExpect(jsonPath("$.data.items[0].guideMajor").value("Computer Science"))
                .andExpect(jsonPath("$.data.items[0].guideDegree").value("BS"))
                .andExpect(jsonPath("$.data.items[0].guideEntryYear").value(2023))
                .andExpect(jsonPath("$.data.items[0].languages[0]").value("en-US"))
                .andExpect(jsonPath("$.data.items[0].features[0]").value("Q_AND_A"))
                .andExpect(jsonPath("$.data.items[0].isNew").value(true))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.meta.requestId").exists());
    }

    @Test
    void list_passesQueryParams() throws Exception {
        UUID univId = UUID.randomUUID();
        when(discovery.list(
                        univId.toString(),
                        List.of("DORM_HOUSING"),
                        "dorm",
                        500,
                        2000,
                        null,
                        null,
                        TourDiscoverySort.PRICE_ASC,
                        2,
                        10))
                .thenReturn(Page.empty());

        mvc.perform(
                        get("/tours")
                                .param("universityId", univId.toString())
                                .param("topic", "DORM_HOUSING")
                                .param("q", "dorm")
                                .param("minPriceCents", "500")
                                .param("maxPriceCents", "2000")
                                .param("sort", "PRICE_ASC")
                                .param("page", "2")
                                .param("limit", "10"))
                .andExpect(status().isOk());
    }

    @Test
    void list_omittedPriceBounds_passNull() throws Exception {
        when(discovery.list(
                        any(), any(), any(), isNull(), isNull(), any(), any(), any(), anyInt(),
                        anyInt()))
                .thenReturn(Page.empty());

        mvc.perform(get("/tours")).andExpect(status().isOk());

        verify(discovery)
                .list(
                        any(), any(), any(), isNull(), isNull(), any(), any(), any(), anyInt(),
                        anyInt());
    }

    @Test
    void list_422_whenPriceRangeInvalid() throws Exception {
        when(discovery.list(
                        any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenThrow(new ValidationException("minPriceCents must not exceed maxPriceCents"));

        mvc.perform(get("/tours").param("minPriceCents", "900").param("maxPriceCents", "100"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void list_422_whenPriceNotAnInteger() throws Exception {
        mvc.perform(get("/tours").param("minPriceCents", "cheap"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void list_bindsRepeatedDurations() throws Exception {
        when(discovery.list(
                        any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(Page.empty());

        mvc.perform(get("/tours").param("durationMin", "30", "45")).andExpect(status().isOk());

        verify(discovery)
                .list(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        eq(List.of(30, 45)),
                        any(),
                        any(),
                        anyInt(),
                        anyInt());
    }

    @Test
    void list_passesRepeatedLanguagesToService() throws Exception {
        when(discovery.list(
                        any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(Page.empty());

        mvc.perform(get("/tours").param("language", "es", "zh")).andExpect(status().isOk());

        verify(discovery)
                .list(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        eq(List.of("es", "zh")),
                        any(),
                        anyInt(),
                        anyInt());
    }

    @Test
    void list_422_whenLanguageMalformed() throws Exception {
        when(discovery.list(
                        any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenThrow(new ValidationException("Unsupported language: not a tag!"));

        mvc.perform(get("/tours").param("language", "not a tag!"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void list_422_whenDurationNotAnInteger() throws Exception {
        mvc.perform(get("/tours").param("durationMin", "long"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void list_422_whenSortInvalid() throws Exception {
        mvc.perform(get("/tours").param("sort", "NEWEST"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    // NOTE: this @WebMvcTest slice excludes SecurityAutoConfiguration /
    // OAuth2ResourceServerAutoConfiguration (see class annotation above), so no security filter
    // chain — and therefore no JWT post-processor — is active anywhere in this test class. All
    // requests below are already unauthenticated by construction. GET /tours is `permitAll` in
    // SecurityConfig (verified separately); `list_isPublic_repeatedTopicWithoutJwt_returns200`
    // documents that public contract even though, in this slice, every other test is equally
    // unauthenticated.
    @Test
    void list_repeatedTopicParams_passedAsList() throws Exception {
        when(discovery.list(
                        any(),
                        eq(List.of("GENERAL_CAMPUS", "DORM_HOUSING")),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        anyInt(),
                        anyInt()))
                .thenReturn(Page.empty());

        mvc.perform(get("/tours").param("topic", "GENERAL_CAMPUS").param("topic", "DORM_HOUSING"))
                .andExpect(status().isOk());

        verify(discovery)
                .list(
                        any(),
                        eq(List.of("GENERAL_CAMPUS", "DORM_HOUSING")),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        anyInt(),
                        anyInt());
    }

    @Test
    void list_commaTopic_passedThrough() throws Exception {
        // Spring's default @RequestParam List<String> binder already splits a single
        // comma-delimited query value into separate elements before the controller body runs, so
        // the service sees the same merged list as the repeated-param form (verified empirically:
        // topic=A,B binds to ["A", "B"], not a single "A,B" element).
        when(discovery.list(
                        any(),
                        eq(List.of("GENERAL_CAMPUS", "DORM_HOUSING")),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        anyInt(),
                        anyInt()))
                .thenReturn(Page.empty());

        mvc.perform(get("/tours").param("topic", "GENERAL_CAMPUS,DORM_HOUSING"))
                .andExpect(status().isOk());
    }

    @Test
    void list_unknownTopic_returns422() throws Exception {
        when(discovery.list(
                        any(), anyList(), any(), any(), any(), any(), any(), any(), anyInt(),
                        anyInt()))
                .thenThrow(new ValidationException("Invalid topic: NOPE"));

        mvc.perform(get("/tours").param("topic", "NOPE"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void list_noTopicParam_stillWorks() throws Exception {
        when(discovery.list(
                        any(), isNull(), any(), any(), any(), any(), any(), any(), anyInt(),
                        anyInt()))
                .thenReturn(Page.empty());

        mvc.perform(get("/tours")).andExpect(status().isOk());
    }

    @Test
    void list_isPublic_repeatedTopicWithoutJwt_returns200() throws Exception {
        // GET /tours is permitAll in SecurityConfig — the multi-topic contract must hold
        // anonymously. This slice has no security filter chain at all, so this test is
        // equivalent in form to list_repeatedTopicParams_passedAsList above; it is kept as a
        // named, explicit assertion of the public contract.
        when(discovery.list(
                        any(),
                        eq(List.of("GENERAL_CAMPUS", "DORM_HOUSING")),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        anyInt(),
                        anyInt()))
                .thenReturn(Page.empty());

        mvc.perform(get("/tours").param("topic", "GENERAL_CAMPUS").param("topic", "DORM_HOUSING"))
                .andExpect(status().isOk());
    }

    @Test
    void get_returnsEnvelope() throws Exception {
        UUID id = UUID.randomUUID();
        TourDetailResponse detail =
                new TourDetailResponse(
                        id.toString(),
                        "Campus walk",
                        "campus-walk",
                        "GENERAL_CAMPUS",
                        "Description",
                        List.of("en-US"),
                        List.of("Q_AND_A"),
                        "u1",
                        "North Coast University",
                        "https://r2.example/Stanford%20University.png",
                        "north-coast",
                        "Arcata",
                        "CA",
                        "g1",
                        "Maya Chen",
                        "Bio",
                        60,
                        4200L,
                        "USD",
                        4.5,
                        12);
        when(discovery.getById(id)).thenReturn(detail);

        mvc.perform(get("/tours/{tourId}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.universitySlug").value("north-coast"))
                .andExpect(
                        jsonPath("$.data.universityImageUrl")
                                .value("https://r2.example/Stanford%20University.png"));
    }

    @Test
    void get_404_whenNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(discovery.getById(id)).thenThrow(new NotFoundException("Tour not found"));

        mvc.perform(get("/tours/{tourId}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void get_422_whenTourIdMalformed() throws Exception {
        mvc.perform(get("/tours/{tourId}", "not-a-uuid"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void availabilityPreview_returnsEnvelope() throws Exception {
        UUID id = UUID.randomUUID();
        when(slots.getAvailabilityPreview(id, "2026-10-01", "2026-10-08", 2))
                .thenReturn(
                        new OfferingAvailabilityPreviewResponse(
                                true,
                                7,
                                Instant.parse("2026-10-01T17:00:00Z"),
                                Instant.parse("2026-10-01T18:00:00Z"),
                                List.of(
                                        new SlotResponse(
                                                Instant.parse("2026-10-01T17:00:00Z"),
                                                Instant.parse("2026-10-01T18:00:00Z")),
                                        new SlotResponse(
                                                Instant.parse("2026-10-02T17:00:00Z"),
                                                Instant.parse("2026-10-02T18:00:00Z")))));

        mvc.perform(
                        get("/tours/{tourId}/availability-preview", id)
                                .param("from", "2026-10-01")
                                .param("to", "2026-10-08")
                                .param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasAvailability").value(true))
                .andExpect(jsonPath("$.data.totalSlots").value(7))
                .andExpect(jsonPath("$.data.nextStartAt").value("2026-10-01T17:00:00Z"))
                .andExpect(jsonPath("$.data.sampleSlots[1].startAt").value("2026-10-02T17:00:00Z"));

        verify(slots).getAvailabilityPreview(id, "2026-10-01", "2026-10-08", 2);
    }

    @Test
    void availabilityPreview_404_whenTourNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(slots.getAvailabilityPreview(id, null, null, 3))
                .thenThrow(new NotFoundException("Tour not found"));

        mvc.perform(get("/tours/{tourId}/availability-preview", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}

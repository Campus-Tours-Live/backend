package com.CampusToursLive.domain.tour;

import com.CampusToursLive.domain.guide.GuideProfileEntity;
import com.CampusToursLive.domain.guide.GuideProfileRepository;
import com.CampusToursLive.domain.guide.GuideUniversityEntity;
import com.CampusToursLive.domain.guide.GuideUniversityRepository;
import com.CampusToursLive.domain.university.UniversityEntity;
import com.CampusToursLive.domain.university.UniversityRepository;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRepository;
import com.CampusToursLive.error.NotFoundException;
import com.CampusToursLive.error.ValidationException;
import com.CampusToursLive.web.dto.TourDetailResponse;
import com.CampusToursLive.web.dto.TourSummaryResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public marketplace catalog — read-only discovery of ACTIVE offerings from VERIFIED guides. Draft,
 * paused, archived, and unverified-guide offerings are never returned.
 */
@Service
public class TourDiscoveryService {

    private static final int MAX_LIMIT = 50;

    /**
     * Offerings created within this many days are flagged {@code isNew} on the marketplace card.
     */
    private static final int NEW_WINDOW_DAYS = 30;

    private static final Logger log = LoggerFactory.getLogger(TourDiscoveryService.class);

    private final TourOfferingRepository offerings;
    private final GuideProfileRepository guides;
    private final GuideUniversityRepository guideUniversities;
    private final UniversityRepository universities;
    private final UserRepository users;
    private final ObjectMapper mapper;

    public TourDiscoveryService(
            TourOfferingRepository offerings,
            GuideProfileRepository guides,
            GuideUniversityRepository guideUniversities,
            UniversityRepository universities,
            UserRepository users,
            ObjectMapper mapper) {
        this.offerings = offerings;
        this.guides = guides;
        this.guideUniversities = guideUniversities;
        this.universities = universities;
        this.users = users;
        this.mapper = mapper;
    }

    /** The catalog with no price bounds and no duration filter. */
    @Transactional(readOnly = true)
    public Page<TourSummaryResponse> list(
            String universityIdRaw,
            List<String> topicRaw,
            String q,
            TourDiscoverySort sort,
            int page,
            int limit) {
        return list(universityIdRaw, topicRaw, q, null, null, null, null, sort, page, limit);
    }

    /**
     * The catalog, optionally filtered by price and duration. {@code minPriceCents} / {@code
     * maxPriceCents} are inclusive; {@code null} leaves that side open. A negative bound, or a min
     * above the max, → 422. A tour matches {@code durationRaw} if its duration is any of the
     * values; {@code null} or empty means no duration filter, and an unsupported value → 422. A
     * tour matches {@code languageRaw} if it offers any of the tags (full-tag match after BCP-47
     * canonicalisation, so {@code en-US} does not match {@code en-GB}); {@code null} or empty means
     * no language filter, and a malformed tag → 422.
     */
    @Transactional(readOnly = true)
    public Page<TourSummaryResponse> list(
            String universityIdRaw,
            List<String> topicRaw,
            String q,
            Integer minPriceCents,
            Integer maxPriceCents,
            List<Integer> durationRaw,
            List<String> languageRaw,
            TourDiscoverySort sort,
            int page,
            int limit) {
        UUID universityId = parseOptionalUniversityId(universityIdRaw);
        List<TourTopic> topics = parseTopics(topicRaw);
        requireValidPriceRange(minPriceCents, maxPriceCents);
        List<Integer> durations = parseDurations(durationRaw);
        boolean filterByDuration = !durations.isEmpty();
        List<String> languages = SupportedLanguages.requireSupported(languageRaw);
        boolean filterByLanguage = !languages.isEmpty();
        boolean filterByTopic = !topics.isEmpty();
        // Placeholder keeps the JPQL `in :topics` non-empty when not filtering (guard makes it
        // unused).
        List<TourTopic> topicArg = filterByTopic ? topics : List.of(TourTopic.values()[0]);
        String query = escapeLike(q == null ? "" : q.trim());
        int capped = Math.min(Math.max(limit, 1), MAX_LIMIT);
        int safePage = Math.max(page, 0);

        Page<TourOfferingEntity> rows =
                offerings.findDiscoverable(
                        universityId,
                        filterByTopic,
                        topicArg,
                        query,
                        minPriceCents,
                        maxPriceCents,
                        filterByDuration,
                        filterByDuration ? durations : List.of(0),
                        filterByLanguage,
                        String.join(",", languages),
                        PageRequest.of(safePage, capped, toSort(sort)));

        Lookup lookup = loadLookup(rows.getContent());
        return rows.map(o -> toSummary(o, lookup));
    }

    /** Maps already-discoverable offerings to catalog cards, preserving order. */
    @Transactional(readOnly = true)
    public List<TourSummaryResponse> toSummaries(List<TourOfferingEntity> rows) {
        Lookup lookup = loadLookup(rows);
        return rows.stream().map(o -> toSummary(o, lookup)).toList();
    }

    private static void requireValidPriceRange(Integer minPriceCents, Integer maxPriceCents) {
        if (minPriceCents != null && minPriceCents < 0) {
            throw new ValidationException("minPriceCents must be >= 0");
        }
        if (maxPriceCents != null && maxPriceCents < 0) {
            throw new ValidationException("maxPriceCents must be >= 0");
        }
        if (minPriceCents != null && maxPriceCents != null && minPriceCents > maxPriceCents) {
            throw new ValidationException("minPriceCents must not exceed maxPriceCents");
        }
    }

    /** Distinct requested durations; an empty result means "no duration filter". */
    private static List<Integer> parseDurations(List<Integer> raw) {
        if (raw == null) return List.of();
        List<Integer> out = raw.stream().filter(Objects::nonNull).distinct().toList();
        if (!TourOfferingService.DURATIONS.containsAll(out)) {
            throw new ValidationException("durationMin must be one of 30, 45, 60, 90");
        }
        return out;
    }

    /**
     * One guide's discoverable tours, newest/recommended first — backs the public GET
     * /guides/{id}/tours. Same marketplace-visibility rules and summary shape as {@link #list}; an
     * unknown or non-verified guide yields an empty page.
     */
    @Transactional(readOnly = true)
    public Page<TourSummaryResponse> listByGuide(UUID guideId, int page, int limit) {
        int capped = Math.min(Math.max(limit, 1), MAX_LIMIT);
        int safePage = Math.max(page, 0);
        Page<TourOfferingEntity> rows =
                offerings.findDiscoverableByGuide(
                        guideId,
                        PageRequest.of(safePage, capped, toSort(TourDiscoverySort.RECOMMENDED)));
        Lookup lookup = loadLookup(rows.getContent());
        return rows.map(o -> toSummary(o, lookup));
    }

    @Transactional(readOnly = true)
    public TourDetailResponse getById(UUID tourId) {
        TourOfferingEntity offering =
                offerings
                        .findDiscoverableById(tourId)
                        .orElseThrow(() -> new NotFoundException("Tour not found"));
        Lookup lookup = loadLookup(List.of(offering));
        return toDetail(offering, lookup);
    }

    public static TourDiscoverySort parseSort(String raw) {
        if (raw == null || raw.isBlank()) return TourDiscoverySort.RECOMMENDED;
        try {
            return TourDiscoverySort.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("Invalid sort: " + raw);
        }
    }

    private UUID parseOptionalUniversityId(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("Invalid universityId: " + raw);
        }
    }

    /**
     * Parse repeated/comma topic params into a distinct, ordered list of {@link TourTopic}. Splits
     * on comma, trims, drops empty tokens, dedupes. Returns an EMPTY list meaning "no topic filter"
     * when the set is empty or equals the full enum. A non-empty token that is not a TourTopic →
     * 422.
     */
    public static List<TourTopic> parseTopics(List<String> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        java.util.LinkedHashSet<TourTopic> out = new java.util.LinkedHashSet<>();
        for (String param : raw) {
            if (param == null) continue;
            for (String token : param.split(",")) {
                String t = token.trim();
                if (t.isEmpty()) continue;
                try {
                    out.add(TourTopic.valueOf(t)); // exact, case-sensitive
                } catch (IllegalArgumentException ex) {
                    throw new ValidationException("Invalid topic: " + t);
                }
            }
        }
        if (out.isEmpty() || out.size() == TourTopic.values().length) return List.of();
        return List.copyOf(out);
    }

    /**
     * Escape LIKE wildcards so a client-supplied {@code q} is matched literally (e.g. {@code %} and
     * {@code _} are not treated as wildcards). Pairs with {@code escape '!'} in the JPQL.
     */
    static String escapeLike(String s) {
        return s.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static Sort toSort(TourDiscoverySort sort) {
        Sort primary =
                switch (sort) {
                    case PRICE_ASC ->
                            Sort.by(Sort.Order.asc("priceCents"), Sort.Order.asc("title"));
                    case PRICE_DESC ->
                            Sort.by(Sort.Order.desc("priceCents"), Sort.Order.asc("title"));
                    case RATING ->
                            Sort.by(
                                    Sort.Order.desc("avgRating"),
                                    Sort.Order.desc("reviewCount"),
                                    Sort.Order.asc("title"));
                    case RECOMMENDED ->
                            Sort.by(
                                    Sort.Order.desc("avgRating"),
                                    Sort.Order.desc("reviewCount"),
                                    Sort.Order.desc("createdAt"));
                };
        // A unique final key. None of the keys above is unique (titles repeat across guides, and
        // createdAt ties for rows inserted in one transaction), and Postgres gives tied rows no
        // stable order under LIMIT/OFFSET — so without this a tour can repeat across pages or
        // never appear. Applied here, once, so a new sort can't forget it.
        return primary.and(Sort.by(Sort.Order.asc("id")));
    }

    private Lookup loadLookup(List<TourOfferingEntity> rows) {
        if (rows.isEmpty()) return Lookup.empty();

        List<UUID> guideIds = rows.stream().map(TourOfferingEntity::getGuideId).distinct().toList();
        List<UUID> universityIds =
                rows.stream().map(TourOfferingEntity::getUniversityId).distinct().toList();

        Map<UUID, GuideProfileEntity> guideById = new HashMap<>();
        for (GuideProfileEntity g : guides.findAllById(guideIds)) {
            guideById.put(g.getId(), g);
        }

        Map<UUID, UserEntity> userById = new HashMap<>();
        List<UUID> userIds =
                guideById.values().stream().map(GuideProfileEntity::getUserId).distinct().toList();
        for (UserEntity u : users.findAllById(userIds)) {
            userById.put(u.getId(), u);
        }

        Map<UUID, UniversityEntity> universityById = new HashMap<>();
        for (UniversityEntity u : universities.findAllById(universityIds)) {
            universityById.put(u.getId(), u);
        }

        Map<UUID, List<GuideUniversityEntity>> guideUniversitiesByGuideId = new HashMap<>();
        for (GuideUniversityEntity gu : guideUniversities.findByGuideProfileIdIn(guideIds)) {
            guideUniversitiesByGuideId
                    .computeIfAbsent(gu.getGuideProfileId(), k -> new ArrayList<>())
                    .add(gu);
        }

        return new Lookup(guideById, userById, universityById, guideUniversitiesByGuideId);
    }

    private TourSummaryResponse toSummary(TourOfferingEntity o, Lookup lookup) {
        GuideProfileEntity guide = requireGuide(o, lookup);
        UniversityEntity university = requireUniversity(o, lookup);
        UserEntity user = lookup.userById().get(guide.getUserId());
        String guideName = user != null ? user.getDisplayName() : "Guide";
        GuideUniversityEntity guideUniversity =
                findGuideUniversity(guide, o.getUniversityId(), lookup);

        return new TourSummaryResponse(
                o.getId().toString(),
                o.getTitle(),
                o.getSlug(),
                o.getTopic() != null ? o.getTopic().name() : null,
                university.getId().toString(),
                university.getName(),
                university.getImageUrl(),
                guide.getId().toString(),
                guideName,
                guideUniversity != null ? guideUniversity.getMajor() : null,
                guideUniversity != null ? guideUniversity.getDegree() : null,
                guideUniversity != null ? guideUniversity.getEntryYear() : null,
                o.getDurationMin(),
                o.getPriceCents(),
                o.getCurrency(),
                toRating(o.getAvgRating()),
                o.getReviewCount(),
                SupportedLanguages.normalizeStored(readStringArray(o.getLanguages())),
                readStringArray(o.getFeatures()),
                isNew(o));
    }

    /**
     * The guide's {@code guide_universities} row for the offering's own university (major/degree
     * are now tracked per-university, not on the flat {@code guide_profiles} row). Batch-loaded in
     * {@link #loadLookup} to avoid N+1 queries; {@code null} if the guide has no row for that
     * school (shouldn't happen for a discoverable offering, but the card degrades gracefully).
     */
    private static GuideUniversityEntity findGuideUniversity(
            GuideProfileEntity guide, UUID offeringUniversityId, Lookup lookup) {
        return lookup.guideUniversitiesByGuideId().getOrDefault(guide.getId(), List.of()).stream()
                .filter(g -> offeringUniversityId.equals(g.getUniversityId()))
                .findFirst()
                .orElse(null);
    }

    private static boolean isNew(TourOfferingEntity o) {
        Instant created = o.getCreatedAt();
        return created != null
                && created.isAfter(Instant.now().minus(NEW_WINDOW_DAYS, ChronoUnit.DAYS));
    }

    private TourDetailResponse toDetail(TourOfferingEntity o, Lookup lookup) {
        GuideProfileEntity guide = requireGuide(o, lookup);
        UniversityEntity university = requireUniversity(o, lookup);
        UserEntity user = lookup.userById().get(guide.getUserId());
        String guideName = user != null ? user.getDisplayName() : "Guide";

        return new TourDetailResponse(
                o.getId().toString(),
                o.getTitle(),
                o.getSlug(),
                o.getTopic() != null ? o.getTopic().name() : null,
                o.getDescription(),
                SupportedLanguages.normalizeStored(readStringArray(o.getLanguages())),
                readStringArray(o.getFeatures()),
                university.getId().toString(),
                university.getName(),
                university.getImageUrl(),
                university.getSlug(),
                university.getCity(),
                university.getRegion(),
                guide.getId().toString(),
                guideName,
                guide.getBio(),
                o.getDurationMin(),
                o.getPriceCents(),
                o.getCurrency(),
                toRating(o.getAvgRating()),
                o.getReviewCount());
    }

    private GuideProfileEntity requireGuide(TourOfferingEntity o, Lookup lookup) {
        GuideProfileEntity guide = lookup.guideById().get(o.getGuideId());
        if (guide == null) {
            throw new NotFoundException("Tour not found");
        }
        return guide;
    }

    private UniversityEntity requireUniversity(TourOfferingEntity o, Lookup lookup) {
        UniversityEntity university = lookup.universityById().get(o.getUniversityId());
        if (university == null) {
            throw new NotFoundException("Tour not found");
        }
        return university;
    }

    private static double toRating(BigDecimal avgRating) {
        return avgRating == null ? 0.0 : avgRating.doubleValue();
    }

    /** Parse a JSONB string array (languages / features), dropping null/blank entries. */
    private List<String> readStringArray(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<String> values = mapper.readValue(json, new TypeReference<>() {});
            return values == null
                    ? List.of()
                    : values.stream().filter(s -> s != null && !s.isBlank()).toList();
        } catch (Exception ex) {
            log.debug("Ignoring malformed JSON string array: {}", json, ex);
            return List.of();
        }
    }

    private record Lookup(
            Map<UUID, GuideProfileEntity> guideById,
            Map<UUID, UserEntity> userById,
            Map<UUID, UniversityEntity> universityById,
            Map<UUID, List<GuideUniversityEntity>> guideUniversitiesByGuideId) {

        static Lookup empty() {
            return new Lookup(Map.of(), Map.of(), Map.of(), Map.of());
        }
    }
}

package com.CampusToursLive.web.doc;

/**
 * OpenAPI response-body examples, kept as compile-time string constants so they can be referenced
 * from {@code @ExampleObject(value = ...)} annotations on the controllers. Declared as an interface
 * (implicitly {@code public static final}) with only constant fields so it carries no methods or
 * static initializer — it contributes nothing to JaCoCo coverage.
 *
 * <p>Every example is the full {@code { "data": ..., "meta": ... }} success envelope, or an RFC
 * 7807 {@code problem+json} error body, matching what the endpoint actually returns (Contract B).
 */
public interface ApiExamples {

    String META =
            "\"meta\":{\"requestId\":\"3f1c9a2e-7d40-4b2a-9c11-5b8e0a2f6d10\","
                    + "\"timestamp\":\"2026-07-07T12:00:00Z\"}";

    // --- Error bodies (RFC 7807 problem+json) ---

    String PROBLEM_400 =
            "{\"type\":\"about:blank\",\"title\":\"Validation failed\",\"status\":400,"
                    + "\"detail\":\"Unknown role: BOGUS\"}";

    String PROBLEM_401 =
            "{\"type\":\"about:blank\",\"title\":\"No valid principal\",\"status\":401,"
                    + "\"detail\":\"Authentication is required.\"}";

    String PROBLEM_403 =
            "{\"type\":\"about:blank\",\"title\":\"Missing required role\",\"status\":403,"
                    + "\"detail\":\"The caller does not hold the role this endpoint requires.\"}";

    String PROBLEM_403_ACCOUNT_NOT_ACTIVE =
            "{\"type\":\"about:blank\",\"title\":\"ACCOUNT_NOT_ACTIVE\",\"status\":403}";

    String PROBLEM_404 =
            "{\"type\":\"about:blank\",\"title\":\"Not found\",\"status\":404,"
                    + "\"detail\":\"The requested resource does not exist.\"}";

    String PROBLEM_409 =
            "{\"type\":\"about:blank\",\"title\":\"This resource was modified by another request —"
                    + " please retry\",\"status\":409}";

    String PROBLEM_409_CONSTRAINT =
            "{\"type\":\"about:blank\",\"title\":\"This request conflicts with existing data —"
                    + " please refresh and retry\",\"status\":409,"
                    + "\"code\":\"CONFLICT_CONSTRAINT\"}";

    String PROBLEM_409_ROLE_ALREADY_GRANTED =
            "{\"type\":\"about:blank\",\"title\":\"Role already granted: GUIDE\",\"status\":409,"
                    + "\"code\":\"ROLE_ALREADY_GRANTED\",\"role\":\"GUIDE\","
                    + "\"reconciliationRequired\":true}";

    String PROBLEM_409_ROLE_NOT_ELIGIBLE =
            "{\"type\":\"about:blank\",\"title\":\"Not eligible for role: GUIDE\",\"status\":409,"
                    + "\"code\":\"ROLE_NOT_ELIGIBLE\",\"role\":\"GUIDE\"}";

    String PROBLEM_409_ROLE_NOT_ELIGIBLE_PARTICIPANT =
            "{\"type\":\"about:blank\",\"title\":\"Not eligible for role: PARTICIPANT\","
                    + "\"status\":409,\"code\":\"ROLE_NOT_ELIGIBLE\",\"role\":\"PARTICIPANT\"}";

    String PROBLEM_409_GUIDE_NOT_PENDING =
            "{\"type\":\"about:blank\","
                    + "\"title\":\"Guide application is not pending: VERIFIED\",\"status\":409,"
                    + "\"code\":\"GUIDE_APPLICATION_NOT_PENDING\",\"currentStatus\":\"VERIFIED\"}";

    String PROBLEM_422 =
            "{\"type\":\"about:blank\",\"title\":\"Validation failed\",\"status\":422,"
                    + "\"detail\":\"One or more fields are invalid.\"}";

    // --- Success envelopes ---

    String BOOKING_DETAIL =
            "{\"data\":{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"status\":\"WAITING_FOR_GUIDE\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\",\"guideName\":\"Maya Chen\","
                    + "\"guideResponseDeadline\":\"2026-07-30T15:00:00Z\","
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\"},"
                    + META
                    + "}";

    String REVIEW_DETAIL =
            "{\"data\":{\"id\":\"r1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"bookingId\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"overallRating\":5,\"knowledgeRating\":5,\"communicationRating\":4,"
                    + "\"friendlinessRating\":5,\"helpfulnessRating\":5,"
                    + "\"comment\":\"Fantastic tour, learned a ton about the campus.\","
                    + "\"privateFeedback\":\"The meeting-point instructions were a little unclear.\","
                    + "\"status\":\"PUBLISHED\",\"guideResponse\":null,"
                    + "\"createdAt\":\"2026-08-15T18:30:00Z\","
                    + "\"publishedAt\":\"2026-08-15T18:30:00Z\"},"
                    + META
                    + "}";

    String REVIEW_LIST =
            "{\"data\":{\"items\":[{\"id\":\"r1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"guideId\":\"g1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"reviewerName\":\"Pat P.\",\"overallRating\":5,\"knowledgeRating\":5,"
                    + "\"communicationRating\":4,\"friendlinessRating\":5,\"helpfulnessRating\":5,"
                    + "\"comment\":\"Fantastic tour, learned a ton about the campus.\","
                    + "\"guideResponse\":null,\"createdAt\":\"2026-08-15T18:30:00Z\","
                    + "\"publishedAt\":\"2026-08-15T18:30:00Z\"}],"
                    + "\"page\":0,\"size\":20,\"totalElements\":1,\"totalPages\":1},"
                    + META
                    + "}";

    String BOOKING_LIST =
            "{\"data\":[{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"status\":\"CONFIRMED\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\",\"guideName\":\"Maya Chen\","
                    + "\"guideResponseDeadline\":null,"
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\"}],"
                    + META
                    + "}";

    String NEXT_TOUR_EMPTY = "{\"data\":null," + META + "}";

    String BOOKING_CANCELLED =
            "{\"data\":{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"status\":\"CANCELLED\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\",\"guideName\":\"Maya Chen\","
                    + "\"guideResponseDeadline\":null,"
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\"},"
                    + META
                    + "}";

    String GUIDE_PENDING_ACTIONS = "{\"data\":{\"pendingAcceptance\":2}," + META + "}";

    String GUIDE_BOOKING_DETAIL =
            "{\"data\":{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"bookingNumber\":\"CTL-2026-00042\","
                    + "\"status\":\"WAITING_FOR_GUIDE\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\","
                    + "\"participantName\":\"Sam Rivera\","
                    + "\"participantNotes\":\"Please meet at the main gate.\","
                    + "\"guideResponseDeadline\":\"2026-07-30T15:00:00Z\","
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\"},"
                    + META
                    + "}";

    String GUIDE_BOOKING_ACTION_PREFIX =
            "{\"data\":{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"bookingNumber\":\"CTL-2026-00042\",\"status\":";
    String GUIDE_BOOKING_ACTION_FIELDS =
            ",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"a1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\","
                    + "\"participantName\":\"Sam Rivera\",\"participantNotes\":null,"
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\",\"guideResponseDeadline\":";
    String GUIDE_BOOKING_ACCEPTED =
            GUIDE_BOOKING_ACTION_PREFIX
                    + "\"CONFIRMED\""
                    + GUIDE_BOOKING_ACTION_FIELDS
                    + "null},"
                    + META
                    + "}";
    String GUIDE_BOOKING_DECLINED =
            GUIDE_BOOKING_ACTION_PREFIX
                    + "\"CANCELLED\""
                    + GUIDE_BOOKING_ACTION_FIELDS
                    + "\"2026-07-30T15:00:00Z\"},"
                    + META
                    + "}";
    String GUIDE_BOOKING_COMPLETED =
            GUIDE_BOOKING_ACTION_PREFIX
                    + "\"COMPLETED\""
                    + GUIDE_BOOKING_ACTION_FIELDS
                    + "null},"
                    + META
                    + "}";
    String GUIDE_BOOKING_NO_SHOW =
            GUIDE_BOOKING_ACTION_PREFIX
                    + "\"PARTICIPANT_NO_SHOW\""
                    + GUIDE_BOOKING_ACTION_FIELDS
                    + "null},"
                    + META
                    + "}";
    String GUIDE_BOOKING_CANCELLED =
            GUIDE_BOOKING_ACTION_PREFIX
                    + "\"CANCELLED\""
                    + GUIDE_BOOKING_ACTION_FIELDS
                    + "null},"
                    + META
                    + "}";

    String GUIDE_BOOKING_FULL_DETAIL =
            "{\"data\":{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"bookingNumber\":\"CTL-2026-00042\","
                    + "\"status\":\"CONFIRMED\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\","
                    + "\"participantName\":\"Sam Rivera\","
                    + "\"participantNotes\":\"Please meet at the main gate.\","
                    + "\"guideResponseDeadline\":null,"
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\","
                    + "\"statusHistory\":[{\"status\":\"WAITING_FOR_GUIDE\",\"previousStatus\":null,"
                    + "\"actor\":\"PARTICIPANT\",\"reasonCode\":\"PARTICIPANT_CREATED\","
                    + "\"occurredAt\":\"2026-07-29T10:00:00Z\"},"
                    + "{\"status\":\"CONFIRMED\",\"previousStatus\":\"WAITING_FOR_GUIDE\","
                    + "\"actor\":\"GUIDE\",\"reasonCode\":\"GUIDE_ACCEPTED\","
                    + "\"occurredAt\":\"2026-07-29T11:00:00Z\"}]},"
                    + META
                    + "}";

    String GUIDE_BOOKING_LIST =
            "{\"data\":[{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"bookingNumber\":\"CTL-2026-00042\","
                    + "\"status\":\"WAITING_FOR_GUIDE\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\","
                    + "\"participantName\":\"Sam Rivera\",\"participantNotes\":null,"
                    + "\"guideResponseDeadline\":\"2026-07-30T15:00:00Z\","
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\"}],"
                    + META
                    + "}";

    String CART_LIST =
            "{\"data\":[{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"status\":\"DRAFT\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\",\"guideName\":\"Maya Chen\","
                    + "\"guideResponseDeadline\":null,"
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currentPriceCents\":4200,\"currency\":\"USD\","
                    + "\"cartStatus\":\"AVAILABLE\"}],"
                    + META
                    + "}";

    String CART_EMPTY = "{\"data\":[]," + META + "}";

    String CART_ITEM_DRAFT =
            "{\"data\":{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"status\":\"DRAFT\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\",\"guideName\":\"Maya Chen\","
                    + "\"guideResponseDeadline\":null,"
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currentPriceCents\":4200,\"currency\":\"USD\","
                    + "\"cartStatus\":\"AVAILABLE\"},"
                    + META
                    + "}";

    String CART_CHECKOUT_RESULT =
            "{\"data\":[{\"id\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"status\":\"WAITING_FOR_GUIDE\",\"scheduledAt\":\"2026-08-01T15:00:00Z\","
                    + "\"offeringId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"offeringTitle\":\"North Campus highlights\",\"guideName\":\"Maya Chen\","
                    + "\"guideResponseDeadline\":\"2026-07-30T15:00:00Z\","
                    + "\"universityName\":\"North Coast University\",\"durationMin\":60,"
                    + "\"priceCents\":4200,\"currency\":\"USD\"}],"
                    + META
                    + "}";

    String PENDING_ACTIONS =
            "{\"data\":{\"paymentsToFinish\":1,\"waitingForGuide\":2,\"reviewsToWrite\":0},"
                    + META
                    + "}";

    String PUBLIC_GUIDE_PROFILE =
            "{\"data\":{\"guideId\":\"g1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"displayName\":\"Maya Chen\","
                    + "\"bio\":\"Third-year marine biology major who loves the waterfront campus.\","
                    + "\"spokenLanguages\":[\"en-US\",\"zh\"],"
                    + "\"tourTopics\":[\"GENERAL_CAMPUS\",\"STEM\"]},"
                    + META
                    + "}";

    String GUIDE_PROFILE =
            "{\"data\":{\"guideStatus\":\"VERIFIED\","
                    + "\"universities\":[{\"universityId\":"
                    + "\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"universityName\":\"North Coast University\","
                    + "\"universityShortName\":\"NCU\",\"major\":\"Marine Biology\","
                    // A 4-digit year inside the window entryYear 2023 + Bachelor's Degree admits;
                    // the old free-text "Junior" is a response the server can no longer produce.
                    + "\"degree\":\"Bachelor's Degree\",\"classYear\":\"2027\","
                    + "\"entryYear\":2023,"
                    + "\"verificationStatus\":\"VERIFIED\"}],"
                    + "\"bio\":\"Third-year student and campus tour lead.\","
                    + "\"spokenLanguages\":[\"en-US\",\"zh-CN\"],\"tourTopics\":[\"DORM_HOUSING\"]},"
                    + META
                    + "}";

    String PARTICIPANT_PROFILE =
            "{\"data\":{\"participantStatus\":\"VERIFIED\","
                    + "\"type\":\"PROSPECTIVE_STUDENT\","
                    + "\"gradeLevel\":\"HIGH_SCHOOL_SENIOR\",\"intendedMajor\":\"Computer Science\","
                    + "\"guardianRequired\":false,\"topicsOfInterest\":[\"DORM_HOUSING\"],"
                    + "\"universitiesOfInterest\":[\"166683\"],"
                    + "\"accessibilityPreferences\":null,\"preferredLanguage\":\"en-US\","
                    + "\"timezone\":\"America/New_York\"},"
                    + META
                    + "}";

    String CURRENT_USER =
            "{\"data\":{\"user\":{\"id\":\"22222222-0000-4000-8000-000000000001\","
                    + "\"firstName\":\"Sam\",\"lastName\":\"Rivera\",\"displayName\":\"Sam Rivera\","
                    + "\"email\":\"sam.rivera@example.com\",\"accountStatus\":\"ACTIVE\","
                    + "\"ageBand\":\"ADULT\",\"createdAt\":\"2026-01-15T09:30:00Z\"},"
                    + "\"roles\":[\"PARTICIPANT\"]},"
                    + META
                    + "}";

    String ONBOARDING_GUIDE =
            "{\"data\":{"
                    + "\"user\":{\"id\":\"22222222-0000-4000-8000-000000000001\","
                    + "\"firstName\":\"Maya\",\"lastName\":\"Chen\",\"displayName\":\"Maya Chen\","
                    + "\"email\":\"maya.chen@example.com\",\"accountStatus\":\"ACTIVE\","
                    + "\"ageBand\":\"ADULT\",\"createdAt\":\"2026-07-24T09:30:00Z\"},"
                    + "\"roles\":[\"GUIDE\"],\"acquiredRole\":\"GUIDE\","
                    + "\"profile\":{\"guideStatus\":\"PENDING\","
                    + "\"universities\":[{\"universityId\":"
                    + "\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"universityName\":\"North Coast University\","
                    + "\"universityShortName\":\"NCU\",\"major\":\"Marine Biology\","
                    + "\"degree\":\"Bachelor's Degree\",\"classYear\":\"2027\","
                    + "\"entryYear\":2023,\"verificationStatus\":\"PENDING\"}],"
                    + "\"bio\":\"Third-year student and campus tour lead.\","
                    + "\"spokenLanguages\":[\"en-US\"],\"tourTopics\":[\"DORM_HOUSING\"]}},"
                    + META
                    + "}";

    String ONBOARDING_PARTICIPANT =
            "{\"data\":{"
                    + "\"user\":{\"id\":\"22222222-0000-4000-8000-000000000001\","
                    + "\"firstName\":\"Sam\",\"lastName\":\"Rivera\",\"displayName\":\"Sam Rivera\","
                    + "\"email\":\"sam.rivera@example.com\",\"accountStatus\":\"ACTIVE\","
                    + "\"ageBand\":\"ADULT\",\"createdAt\":\"2026-07-24T09:30:00Z\"},"
                    + "\"roles\":[\"PARTICIPANT\"],\"acquiredRole\":\"PARTICIPANT\","
                    + "\"profile\":{\"participantStatus\":\"PENDING\","
                    + "\"type\":\"PROSPECTIVE\",\"gradeLevel\":\"High school senior\","
                    + "\"intendedMajor\":\"Computer Science\",\"guardianRequired\":false,"
                    + "\"topicsOfInterest\":[\"DORM_HOUSING\"],"
                    + "\"universitiesOfInterest\":[\"166683\"],"
                    + "\"accessibilityPreferences\":null,\"preferredLanguage\":\"en-US\","
                    + "\"timezone\":\"America/New_York\"}},"
                    + META
                    + "}";

    String ROLE_ELIGIBILITY_ELIGIBLE =
            "{\"data\":{\"eligible\":true,\"reason\":null}," + META + "}";

    String ROLE_ELIGIBILITY_INELIGIBLE =
            "{\"data\":{\"eligible\":false,\"reason\":\"PARENT_CANNOT_BECOME_GUIDE\"},"
                    + META
                    + "}";

    String TOUR_TOPICS =
            "{\"data\":[{\"value\":\"GENERAL_CAMPUS\",\"label\":\"General campus\"},"
                    + "{\"value\":\"DORM_HOUSING\",\"label\":\"Dorms & housing\"}],"
                    + META
                    + "}";

    String TOUR_FEATURES =
            "{\"data\":{\"GENERAL_CAMPUS\":[{\"value\":\"Q_AND_A\",\"label\":\"Q&A\"},"
                    + "{\"value\":\"HIDDEN_SPOTS\",\"label\":\"Hidden spots\"}]},"
                    + META
                    + "}";

    String LANGUAGES =
            "{\"data\":[{\"value\":\"en-US\",\"label\":\"English\"},"
                    + "{\"value\":\"es\",\"label\":\"Spanish\"}],"
                    + META
                    + "}";

    String UNIVERSITIES_LIVE =
            "{\"data\":[{\"value\":\"166027\","
                    + "\"label\":\"Harvard University \u2014 Cambridge, MA\"}],"
                    + META
                    + "}";

    String STATE_UNIVERSITY_COUNTS =
            "{\"data\":{\"byState\":{\"AL\":31,\"AK\":3,\"CA\":148,\"NY\":167,"
                    + "\"TX\":101,\"WY\":1},\"total\":1903},"
                    + META
                    + "}";

    String STATE_UNIVERSITIES =
            "{\"data\":{\"state\":\"CA\",\"universities\":["
                    + "{\"id\":\"110635\",\"name\":\"University of California-Berkeley\","
                    + "\"city\":\"Berkeley\"},"
                    + "{\"id\":\"243744\",\"name\":\"Stanford University\","
                    + "\"city\":\"Stanford\"}],\"total\":148},"
                    + META
                    + "}";

    String UNIVERSITY_DETAIL =
            "{\"data\":{\"id\":\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"slug\":\"north-coast\",\"name\":\"North Coast University\","
                    + "\"shortName\":\"NCU\",\"city\":\"Arcata\",\"region\":\"CA\","
                    + "\"timezone\":\"America/Los_Angeles\","
                    + "\"imageUrl\":\"https://pub-3225b84a9a0b4728b11f261ee52251ba.r2"
                    + ".dev/North%20Coast%20University.png\","
                    + "\"status\":\"ACTIVE\",\"tourCount\":4,\"fromPriceCents\":3800,"
                    + "\"currency\":\"USD\"},"
                    + META
                    + "}";

    String UNIVERSITY_DETAIL_NO_TOURS =
            "{\"data\":{\"id\":\"u1a2c3d4-0000-4000-8000-000000000004\","
                    + "\"slug\":\"redwood-state\",\"name\":\"Redwood State University\","
                    + "\"shortName\":null,\"city\":\"Eureka\",\"region\":\"CA\","
                    + "\"timezone\":\"America/Los_Angeles\",\"imageUrl\":null,"
                    + "\"status\":\"ACTIVE\",\"tourCount\":0,\"fromPriceCents\":null,"
                    + "\"currency\":null},"
                    + META
                    + "}";

    String MAJORS_LIVE =
            "{\"data\":[{\"value\":\"Computer Science\",\"label\":\"Computer Science\"}],"
                    + META
                    + "}";

    String DEGREES_LIVE =
            "{\"data\":[{\"value\":\"Associate's Degree\",\"label\":\"Associate's Degree\"},"
                    + "{\"value\":\"Bachelor's Degree\",\"label\":\"Bachelor's Degree\"},"
                    + "{\"value\":\"Master's Degree\",\"label\":\"Master's Degree\"}],"
                    + META
                    + "}";

    String TOUR_OFFERING =
            "{\"data\":{\"id\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"title\":\"North Campus highlights\",\"slug\":\"north-campus-highlights\","
                    + "\"status\":\"ACTIVE\",\"topic\":\"GENERAL_CAMPUS\","
                    + "\"universityId\":\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"durationMin\":60,\"priceCents\":4200,\"currency\":\"USD\","
                    + "\"description\":\"A guided walk through the north campus.\"},"
                    + META
                    + "}";

    String TOUR_OFFERING_LIST =
            "{\"data\":[{\"id\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"title\":\"North Campus highlights\",\"slug\":\"north-campus-highlights\","
                    + "\"status\":\"DRAFT\",\"topic\":\"GENERAL_CAMPUS\","
                    + "\"universityId\":\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"durationMin\":60,\"priceCents\":4200,\"currency\":\"USD\","
                    + "\"description\":\"A guided walk through the north campus.\"}],"
                    + META
                    + "}";

    String TOUR_SUMMARY_LIST =
            "{\"data\":[{\"id\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"title\":\"North Campus highlights\",\"slug\":\"north-campus-highlights\","
                    + "\"topic\":\"GENERAL_CAMPUS\","
                    + "\"universityId\":\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"universityName\":\"North Coast University\","
                    + "\"universityImageUrl\":\"https://pub-3225b84a9a0b4728b11f261ee52251ba.r2"
                    + ".dev/Stanford%20University.png\","
                    + "\"guideId\":\"11111111-0000-4000-8000-000000000001\","
                    + "\"guideDisplayName\":\"Maya Chen\",\"durationMin\":60,\"priceCents\":4200,"
                    + "\"currency\":\"USD\",\"avgRating\":4.5,\"reviewCount\":12}],"
                    + META
                    + "}";

    String TOUR_DETAIL =
            "{\"data\":{\"id\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"title\":\"North Campus highlights\",\"slug\":\"north-campus-highlights\","
                    + "\"topic\":\"GENERAL_CAMPUS\","
                    + "\"description\":\"A guided walk through the north campus.\","
                    + "\"languages\":[\"en-US\"],"
                    + "\"features\":[\"Q_AND_A\"],"
                    + "\"universityId\":\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"universityName\":\"North Coast University\","
                    + "\"universityImageUrl\":\"https://pub-3225b84a9a0b4728b11f261ee52251ba.r2"
                    + ".dev/Stanford%20University.png\","
                    + "\"universitySlug\":\"north-coast\",\"universityCity\":\"Arcata\","
                    + "\"universityRegion\":\"CA\","
                    + "\"guideId\":\"11111111-0000-4000-8000-000000000001\","
                    + "\"guideDisplayName\":\"Maya Chen\","
                    + "\"guideBio\":\"Third-year student and campus tour lead.\","
                    + "\"durationMin\":60,\"priceCents\":4200,\"currency\":\"USD\","
                    + "\"avgRating\":4.5,\"reviewCount\":12},"
                    + META
                    + "}";

    String TOUR_AVAILABILITY_PREVIEW =
            "{\"data\":{\"hasAvailability\":true,\"totalSlots\":6,"
                    + "\"nextStartAt\":\"2026-07-14T16:00:00Z\","
                    + "\"nextEndAt\":\"2026-07-14T16:30:00Z\","
                    + "\"sampleSlots\":[{\"startAt\":\"2026-07-14T16:00:00Z\","
                    + "\"endAt\":\"2026-07-14T16:30:00Z\"},{\"startAt\":"
                    + "\"2026-07-14T16:30:00Z\",\"endAt\":\"2026-07-14T17:00:00Z\"}]},"
                    + META
                    + "}";

    // --- Saved tours (CTL-125) ---

    String SAVED_TOUR_PAGE =
            "{\"data\":{\"items\":[{\"id\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"title\":\"North Campus highlights\",\"slug\":\"north-campus-highlights\","
                    + "\"topic\":\"GENERAL_CAMPUS\","
                    + "\"universityId\":\"u1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"universityName\":\"North Coast University\","
                    + "\"universityImageUrl\":\"https://pub-3225b84a9a0b4728b11f261ee52251ba.r2"
                    + ".dev/Stanford%20University.png\","
                    + "\"guideId\":\"11111111-0000-4000-8000-000000000001\","
                    + "\"guideDisplayName\":\"Maya Chen\",\"guideMajor\":\"Computer Science\","
                    + "\"guideDegree\":\"BS\",\"guideEntryYear\":2023,"
                    + "\"durationMin\":60,\"priceCents\":4200,\"currency\":\"USD\","
                    + "\"avgRating\":4.5,\"reviewCount\":12,\"languages\":[\"en-US\"],"
                    + "\"features\":[\"Q_AND_A\"],\"isNew\":false}],"
                    + "\"page\":0,\"size\":20,\"totalElements\":1,\"totalPages\":1},"
                    + META
                    + "}";

    String SAVED_TOUR_IDS =
            "{\"data\":[\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"o1a2c3d4-0000-4000-8000-000000000005\"],"
                    + META
                    + "}";

    String SAVED_TOUR_SAVED =
            "{\"data\":{\"tourOfferingId\":\"o1a2c3d4-0000-4000-8000-000000000002\","
                    + "\"newlySaved\":true},"
                    + META
                    + "}";

    // --- Availability (CTL-54) ---

    String AVAILABILITY_RULE_JSON =
            "{\"id\":\"c1a2c3d4-0000-4000-8000-000000000010\",\"dayOfWeek\":1,"
                    + "\"startLocal\":\"09:00\",\"windowMin\":60,"
                    + "\"timezone\":\"America/Los_Angeles\",\"effectiveFrom\":\"2026-07-11\","
                    + "\"effectiveTo\":null,\"active\":true}";

    String AVAILABILITY_RULE_LIST = "{\"data\":[" + AVAILABILITY_RULE_JSON + "]," + META + "}";

    String AVAILABILITY_RULE_WRITE =
            "{\"data\":" + AVAILABILITY_RULE_JSON + ",\"affectedBookings\":[]," + META + "}";

    String AVAILABILITY_RULE_WRITE_WITH_WARNING =
            "{\"data\":"
                    + AVAILABILITY_RULE_JSON
                    + ",\"affectedBookings\":[{\"bookingId\":"
                    + "\"b1a2c3d4-0000-4000-8000-000000000001\",\"bookingNumber\":"
                    + "\"BK-7F3K2M9QX1\",\"scheduledStartAt\":\"2026-07-13T19:00:00Z\","
                    + "\"scheduledEndAt\":\"2026-07-13T20:00:00Z\",\"status\":\"CONFIRMED\"}],"
                    + META
                    + "}";

    String AVAILABILITY_RULE_LIST_WRITE = "{\"data\":[],\"affectedBookings\":[]," + META + "}";

    String AVAILABILITY_EXCEPTION_JSON =
            "{\"id\":\"c1a2c3d4-0000-4000-8000-000000000011\",\"exceptionDate\":\"2026-07-12\","
                    + "\"kind\":\"ADDITIONAL\",\"startLocal\":\"10:00\",\"windowMin\":60,"
                    + "\"reason\":\"extra hours\"}";

    String AVAILABILITY_EXCEPTION_LIST =
            "{\"data\":[" + AVAILABILITY_EXCEPTION_JSON + "]," + META + "}";

    String AVAILABILITY_EXCEPTION_WRITE =
            "{\"data\":" + AVAILABILITY_EXCEPTION_JSON + ",\"affectedBookings\":[]," + META + "}";

    String AVAILABILITY_EXCEPTION_LIST_WRITE = "{\"data\":[],\"affectedBookings\":[]," + META + "}";

    String GUIDE_BOOKING_SETTINGS_JSON =
            "{\"guideId\":\"11111111-0000-4000-8000-000000000001\","
                    + "\"acceptanceMode\":\"MANUAL\",\"responseDeadlineMin\":90,"
                    + "\"minNoticeMin\":1440,\"maxAdvanceDays\":30,\"bufferBeforeMin\":0,"
                    + "\"bufferAfterMin\":15,\"durationsOffered\":[30,45,60,90],"
                    + "\"timezone\":\"America/Los_Angeles\",\"updatedAt\":\"2026-07-11T00:00:00Z\"}";

    String GUIDE_BOOKING_SETTINGS = "{\"data\":" + GUIDE_BOOKING_SETTINGS_JSON + "," + META + "}";

    String GUIDE_BOOKING_SETTINGS_WRITE =
            "{\"data\":" + GUIDE_BOOKING_SETTINGS_JSON + ",\"affectedBookings\":[]," + META + "}";

    String RESOLVED_AVAILABILITY =
            "{\"data\":{\"rules\":["
                    + AVAILABILITY_RULE_JSON
                    + "],\"occurrences\":[{\"startAt\":\"2026-07-13T16:00:00Z\","
                    + "\"endAt\":\"2026-07-13T17:00:00Z\"}],\"dstGapDays\":[\"2026-03-08\"],"
                    + "\"bookable\":true,\"hasWeeklyHours\":true},"
                    + META
                    + "}";

    String OVERRIDE_PREVIEW_JSON =
            "{\"days\":[{\"date\":\"2026-07-12\",\"resultingWindows\":"
                    + "[{\"startAt\":\"2026-07-12T16:00:00Z\",\"endAt\":\"2026-07-12T16:30:00Z\"}],"
                    + "\"trimmed\":[{\"kind\":\"ADDITIONAL\",\"startLocal\":\"09:00\","
                    + "\"windowMin\":60}]}],\"valid\":true,\"message\":null}";

    String OVERRIDE_PREVIEW = "{\"data\":" + OVERRIDE_PREVIEW_JSON + "," + META + "}";

    String SLOT_LIST =
            "{\"data\":[{\"startAt\":\"2026-07-14T10:00:00Z\","
                    + "\"endAt\":\"2026-07-14T11:00:00Z\"}],"
                    + META
                    + "}";

    String ADMIN_GUIDE_APPLICATION_LIST =
            "{\"data\":{\"items\":[{"
                    + "\"userId\":\"a1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"displayName\":\"Maya Chen\",\"email\":\"maya@example.com\","
                    + "\"status\":\"PENDING\",\"submittedAt\":\"2026-11-20T18:30:00Z\","
                    + "\"universities\":[{"
                    + "\"universityId\":\"c1a2c3d4-0000-4000-8000-000000000003\","
                    + "\"name\":\"University of Michigan\","
                    + "\"schoolEmail\":\"maya@umich.edu\","
                    + "\"degree\":\"Bachelor's Degree\",\"major\":\"History\","
                    + "\"verificationStatus\":\"PENDING\"}]}],"
                    + "\"page\":0,\"size\":20,\"totalElements\":1,\"totalPages\":1},"
                    + META
                    + "}";

    String GUIDE_DECISION =
            "{\"data\":{\"userId\":\"a1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"status\":\"VERIFIED\"},"
                    + META
                    + "}";

    // --- Enrolment-year rules (CTL-97) ---

    String ENROLLMENT_YEARS =
            "{\"data\":{\"entryYear\":{\"min\":2016,\"max\":2027},"
                    + "\"maxYearsToGraduate\":["
                    + "{\"matches\":[\"doctor\",\"first professional\"],\"years\":9},"
                    + "{\"matches\":[\"master\",\"post-baccalaureate\"],\"years\":3},"
                    + "{\"matches\":[\"bachelor\"],\"years\":6},"
                    + "{\"matches\":[\"associate\",\"certificate\",\"diploma\"],\"years\":3}],"
                    + "\"defaultMaxYearsToGraduate\":8},"
                    + META
                    + "}";

    // --- Reschedule (CTL-50) ---
    String RESCHEDULE_PROPOSAL =
            "{\"data\":{\"id\":\"r1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"bookingId\":\"b1a2c3d4-0000-4000-8000-000000000001\","
                    + "\"requestedBy\":\"PARTICIPANT\",\"status\":\"PENDING_COUNTERPARTY\","
                    + "\"proposedStartAt\":\"2026-08-05T17:00:00Z\","
                    + "\"proposedEndAt\":\"2026-08-05T18:00:00Z\",\"feeCents\":0,"
                    + "\"priceDiffCents\":0,\"expiresAt\":\"2026-08-03T17:00:00Z\","
                    + "\"reason\":\"Class moved.\"},"
                    + META
                    + "}";
}

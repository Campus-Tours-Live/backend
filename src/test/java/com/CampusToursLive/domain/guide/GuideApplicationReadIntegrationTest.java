package com.CampusToursLive.domain.guide;

import static org.assertj.core.api.Assertions.assertThat;

import com.CampusToursLive.domain.university.UniversityEntity;
import com.CampusToursLive.domain.university.UniversityRepository;
import com.CampusToursLive.domain.university.UniversityStatus;
import com.CampusToursLive.domain.user.AccountStatus;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRepository;
import com.CampusToursLive.web.dto.AdminGuideApplicationResponse;
import com.CampusToursLive.web.dto.AdminGuideApplicationUniversity;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** CTL-142: the admin application list against real PostgreSQL. */
@SpringBootTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class GuideApplicationReadIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-11-01T12:00:00Z");

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15");

    @MockitoBean private JwtDecoder jwtDecoder;

    @Autowired private GuideApplicationReadService applications;
    @Autowired private GuideDecisionService decisions;
    @Autowired private GuideProfileRepository guides;
    @Autowired private GuideUniversityRepository guideUniversities;
    @Autowired private UniversityRepository universities;
    @Autowired private UserRepository users;
    @Autowired private JdbcTemplate jdbc;

    /** Rows persist between tests; leave none PENDING or REJECTED. */
    @BeforeEach
    void clearUndecided() {
        jdbc.update(
                "UPDATE guide_profiles SET guide_status = 'VERIFIED' WHERE guide_status <>"
                        + " 'VERIFIED'");
    }

    @Test
    void pendingListsOnlyApplicationsThatCanBeDecided() {
        UserEntity admin = seedUser();
        UserEntity first = seedGuide(GuideStatus.PENDING, GuideVerificationStatus.PENDING, BASE);
        UserEntity second =
                seedGuide(
                        GuideStatus.PENDING, GuideVerificationStatus.PENDING, BASE.plusSeconds(1));
        // PENDING by default, but the decision endpoint would reject these with a 409.
        seedGuide(GuideStatus.PENDING, GuideVerificationStatus.NOT_SUBMITTED, BASE);
        seedGuide(GuideStatus.PENDING, null, BASE);

        List<AdminGuideApplicationResponse> pending = list(GuideStatus.PENDING);
        assertThat(pending)
                .extracting(AdminGuideApplicationResponse::userId)
                .containsExactly(first.getId().toString(), second.getId().toString());

        // Every listed application can really be decided, and then moves lists.
        decisions.decide(admin.getId(), first.getId(), GuideDecision.APPROVE, null);
        decisions.decide(admin.getId(), second.getId(), GuideDecision.REJECT, "Unreadable ID");

        assertThat(list(GuideStatus.PENDING)).isEmpty();
        assertThat(list(GuideStatus.REJECTED))
                .singleElement()
                .satisfies(
                        a -> {
                            assertThat(a.userId()).isEqualTo(second.getId().toString());
                            assertThat(a.status()).isEqualTo("REJECTED");
                            assertThat(a.universities())
                                    .extracting(AdminGuideApplicationUniversity::verificationStatus)
                                    .containsExactly("REJECTED");
                        });
        assertThat(allPages(GuideStatus.VERIFIED, 50))
                .contains(first.getId().toString())
                .doesNotContain(second.getId().toString());
    }

    @Test
    void returnsTheSubmittedDetails_andLeavesOutUnsubmittedUniversities() {
        UserEntity guide = seedGuide(GuideStatus.PENDING, GuideVerificationStatus.PENDING, BASE);
        UUID profileId = guides.findByUserId(guide.getId()).orElseThrow().getId();
        GuideUniversityEntity submitted = guideUniversities.findByGuideProfileId(profileId).get(0);
        String universityName =
                universities.findById(submitted.getUniversityId()).orElseThrow().getName();
        addUniversity(profileId, GuideVerificationStatus.NOT_SUBMITTED);

        assertThat(list(GuideStatus.PENDING))
                .containsExactly(
                        new AdminGuideApplicationResponse(
                                guide.getId().toString(),
                                guide.getDisplayName(),
                                guide.getEmail(),
                                "PENDING",
                                BASE,
                                List.of(
                                        new AdminGuideApplicationUniversity(
                                                submitted.getUniversityId().toString(),
                                                universityName,
                                                "guide@school.edu",
                                                "Bachelor's Degree",
                                                "History",
                                                "PENDING"))));
    }

    @Test
    void deletedAccountsAreLeftOut_whicheverSignalMarksThem() {
        UserEntity byDate = seedGuide(GuideStatus.PENDING, GuideVerificationStatus.PENDING, BASE);
        UserEntity byStatus = seedGuide(GuideStatus.PENDING, GuideVerificationStatus.PENDING, BASE);
        jdbc.update("UPDATE users SET deleted_at = now() WHERE id = ?", byDate.getId());
        jdbc.update("UPDATE users SET account_status = 'DELETED' WHERE id = ?", byStatus.getId());

        assertThat(applications.list(GuideStatus.PENDING, 0, 20).getTotalElements()).isZero();
    }

    @Test
    void sameTimestamp_pagesWithoutRepeatsOrGaps_orderedById() {
        List<UserEntity> seeded = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            seeded.add(seedGuide(GuideStatus.PENDING, GuideVerificationStatus.PENDING, BASE));
        }
        // Compare as text: PostgreSQL orders UUIDs by bytes, but UUID.compareTo is signed.
        List<String> expected =
                seeded.stream()
                        .map(u -> guides.findByUserId(u.getId()).orElseThrow())
                        .sorted(
                                Comparator.comparing(
                                        (GuideProfileEntity g) -> g.getId().toString()))
                        .map(g -> g.getUserId().toString())
                        .toList();

        assertThat(allPages(GuideStatus.PENDING, 2)).containsExactlyElementsOf(expected);
        Page<AdminGuideApplicationResponse> first = applications.list(GuideStatus.PENDING, 0, 2);
        assertThat(first.getTotalElements()).isEqualTo(5);
        assertThat(first.getTotalPages()).isEqualTo(3);
    }

    @Test
    void pageAndLimitAreClamped() {
        seedGuide(GuideStatus.PENDING, GuideVerificationStatus.PENDING, BASE);

        Page<AdminGuideApplicationResponse> low = applications.list(GuideStatus.PENDING, -3, 0);
        assertThat(low.getNumber()).isZero();
        assertThat(low.getSize()).isEqualTo(1);
        assertThat(low.getContent()).hasSize(1);
        assertThat(applications.list(GuideStatus.PENDING, 0, 500).getSize()).isEqualTo(50);
        assertThat(applications.list(GuideStatus.PENDING, 9, 20).getContent()).isEmpty();
    }

    private List<AdminGuideApplicationResponse> list(GuideStatus status) {
        return applications.list(status, 0, 50).getContent();
    }

    private List<String> allPages(GuideStatus status, int limit) {
        List<String> ids = new ArrayList<>();
        int page = 0;
        Page<AdminGuideApplicationResponse> result;
        do {
            result = applications.list(status, page++, limit);
            result.forEach(a -> ids.add(a.userId()));
        } while (result.hasNext());
        return ids;
    }

    private UserEntity seedGuide(
            GuideStatus status, GuideVerificationStatus universityStatus, Instant submittedAt) {
        UserEntity user = seedUser();
        GuideProfileEntity profile = new GuideProfileEntity();
        profile.setId(UUID.randomUUID());
        profile.setUserId(user.getId());
        profile.setStatus(status);
        guides.saveAndFlush(profile);
        // created_at is set by the database, so tests pin it directly.
        jdbc.update(
                "UPDATE guide_profiles SET created_at = ? WHERE id = ?",
                Timestamp.from(submittedAt),
                profile.getId());
        if (universityStatus != null) addUniversity(profile.getId(), universityStatus);
        return user;
    }

    private void addUniversity(UUID profileId, GuideVerificationStatus status) {
        UniversityEntity university = new UniversityEntity();
        university.setId(UUID.randomUUID());
        university.setSlug("applications-" + UUID.randomUUID());
        university.setName("Applications Test University " + UUID.randomUUID());
        university.setCity("Testville");
        university.setTimezone("America/Los_Angeles");
        university.setStatus(UniversityStatus.ACTIVE);
        universities.saveAndFlush(university);

        GuideUniversityEntity link = new GuideUniversityEntity();
        link.setId(UUID.randomUUID());
        link.setGuideProfileId(profileId);
        link.setUniversityId(university.getId());
        link.setMajor("History");
        link.setDegree("Bachelor's Degree");
        link.setEntryYear(2023);
        link.setSchoolEmail("guide@school.edu");
        link.setVerificationStatus(status);
        guideUniversities.saveAndFlush(link);
    }

    private UserEntity seedUser() {
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setOidcSubject("applications-" + UUID.randomUUID());
        user.setEmail("applications-" + UUID.randomUUID() + "@example.com");
        user.setDisplayName("Applications Test User");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setPreferredLanguage("en-US");
        user.setTimezone("America/Los_Angeles");
        return users.saveAndFlush(user);
    }
}

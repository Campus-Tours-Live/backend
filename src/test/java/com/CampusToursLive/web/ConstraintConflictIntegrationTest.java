package com.CampusToursLive.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.CampusToursLive.domain.guide.GuideProfileEntity;
import com.CampusToursLive.domain.guide.GuideProfileRepository;
import com.CampusToursLive.domain.guide.GuideStatus;
import com.CampusToursLive.domain.guide.GuideUniversityEntity;
import com.CampusToursLive.domain.guide.GuideUniversityRepository;
import com.CampusToursLive.domain.guide.GuideVerificationStatus;
import com.CampusToursLive.domain.university.UniversityEntity;
import com.CampusToursLive.domain.university.UniversityRepository;
import com.CampusToursLive.domain.university.UniversityStatus;
import com.CampusToursLive.domain.user.AccountStatus;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRepository;
import com.CampusToursLive.domain.user.UserRole;
import com.CampusToursLive.security.CurrentUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * CTL-143 against real PostgreSQL and the full HTTP stack (security, idempotency filter,
 * controller, service, error handler): two "Duplicate offering" requests pick the same slug.
 *
 * <p>The service assigns the id itself and does not flush, so the INSERT runs when the transaction
 * commits, outside the service method. Only the global handler can map that failure.
 *
 * <p>The race is deterministic: another transaction inserts the slug without committing, so the
 * request's pre-check cannot see it. Once PostgreSQL reports the request blocked by that
 * transaction, it commits and the request loses.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ConstraintConflictIntegrationTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15");

    // The real JwtDecoder fetches Google's JWKS at startup; mock it so the context boots offline.
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private CurrentUser currentUser;

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager txManager;
    @Autowired private UserRepository users;
    @Autowired private GuideProfileRepository guideProfiles;
    @Autowired private UniversityRepository universities;
    @Autowired private GuideUniversityRepository guideUniversities;

    private UUID guideId;
    private UUID universityId;

    @Test
    void lostSlugRace_returns409WithoutInternals_andSameKeyRetrySucceeds() throws Exception {
        UserEntity user = seedVerifiedGuide();
        when(currentUser.requireRole(UserRole.GUIDE)).thenReturn(user);
        UUID source = insertOffering("Campus walk", "campus-walk");
        String key = "dup-" + UUID.randomUUID();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        MockHttpServletResponse lost;
        try {
            Future<MockHttpServletResponse> request =
                    new TransactionTemplate(txManager)
                            .execute(
                                    status -> {
                                        insertOffering(
                                                "Copy of Campus walk", "copy-of-campus-walk");
                                        Future<MockHttpServletResponse> pending =
                                                pool.submit(() -> duplicate(source, key));
                                        awaitBlockedByThisTransaction(pending);
                                        return pending;
                                    });
            lost = request.get(20, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(lost.getStatus()).isEqualTo(409);
        assertThat(lost.getContentType()).startsWith("application/problem+json");
        assertThat(lost.getContentAsString())
                .contains("\"code\":\"CONFLICT_CONSTRAINT\"")
                .doesNotContain("uq_tour_guide_slug")
                .doesNotContain("copy-of-campus-walk")
                .doesNotContainIgnoringCase("insert into");
        assertThat(slugs()).containsExactly("campus-walk", "copy-of-campus-walk");

        // Same key: the request must really run again, not replay the lost race for 24 hours.
        MockHttpServletResponse retry = duplicate(source, key);
        assertThat(retry.getStatus()).isEqualTo(200);
        assertThat(slugs())
                .containsExactly("campus-walk", "copy-of-campus-walk", "copy-of-campus-walk-2");

        // The success is recorded, so a further repeat replays it and creates nothing.
        assertThat(duplicate(source, key).getStatus()).isEqualTo(200);
        assertThat(slugs()).hasSize(3);
    }

    private MockHttpServletResponse duplicate(UUID source, String key) throws Exception {
        return mvc.perform(
                        post("/guide/offerings/{id}/duplicate", source)
                                .with(jwt().jwt(token -> token.subject("constraint-conflict")))
                                .header("Idempotency-Key", key))
                .andReturn()
                .getResponse();
    }

    /** Runs on the holding transaction's connection, so it only matches sessions WE block. */
    private void awaitBlockedByThisTransaction(Future<?> request) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
        while (Instant.now().isBefore(deadline)) {
            Integer blocked =
                    jdbc.queryForObject(
                            "SELECT count(*) FROM pg_locks WHERE NOT granted"
                                    + " AND pg_backend_pid() = ANY (pg_blocking_pids(pid))",
                            Integer.class);
            if (blocked != null && blocked > 0) return;
            if (request.isDone()) {
                throw new IllegalStateException("request finished without blocking on the slug");
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("request never blocked on the slug");
    }

    private List<String> slugs() {
        return jdbc.queryForList(
                "SELECT slug FROM tour_offerings WHERE guide_id = ? ORDER BY slug",
                String.class,
                guideId);
    }

    private UUID insertOffering(String title, String slug) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO tour_offerings (id, guide_id, university_id, title, slug, topic,"
                        + " duration_min, price_cents)"
                        + " VALUES (?, ?, ?, ?, ?, (enum_range(NULL::tour_topic))[1], 60, 5000)",
                id,
                guideId,
                universityId,
                title,
                slug);
        return id;
    }

    private UserEntity seedVerifiedGuide() {
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setOidcSubject("constraint-conflict-" + UUID.randomUUID());
        user.setEmail("constraint-conflict-" + UUID.randomUUID() + "@example.com");
        user.setDisplayName("Constraint Conflict Guide");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setPreferredLanguage("en-US");
        user.setTimezone("America/Los_Angeles");
        users.saveAndFlush(user);

        GuideProfileEntity profile = new GuideProfileEntity();
        profile.setId(UUID.randomUUID());
        profile.setUserId(user.getId());
        profile.setStatus(GuideStatus.VERIFIED);
        guideProfiles.saveAndFlush(profile);
        guideId = profile.getId();

        UniversityEntity university = new UniversityEntity();
        university.setId(UUID.randomUUID());
        university.setSlug("constraint-conflict-" + UUID.randomUUID());
        university.setName("Constraint Conflict University " + UUID.randomUUID());
        university.setCity("Testville");
        university.setTimezone("America/Los_Angeles");
        university.setStatus(UniversityStatus.ACTIVE);
        universities.saveAndFlush(university);
        universityId = university.getId();

        GuideUniversityEntity link = new GuideUniversityEntity();
        link.setId(UUID.randomUUID());
        link.setGuideProfileId(guideId);
        link.setUniversityId(universityId);
        link.setMajor("Marine Biology");
        link.setDegree("Bachelor's Degree");
        link.setClassYear("2024");
        link.setEntryYear(2020);
        link.setVerificationStatus(GuideVerificationStatus.VERIFIED);
        guideUniversities.saveAndFlush(link);
        return user;
    }
}

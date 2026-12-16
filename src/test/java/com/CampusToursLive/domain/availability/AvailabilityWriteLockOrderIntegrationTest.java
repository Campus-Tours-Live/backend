package com.CampusToursLive.domain.availability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.CampusToursLive.domain.guide.GuideProfileEntity;
import com.CampusToursLive.domain.guide.GuideProfileRepository;
import com.CampusToursLive.domain.guide.GuideStatus;
import com.CampusToursLive.domain.user.AccountStatus;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRepository;
import com.CampusToursLive.web.dto.AvailabilityRuleRequest;
import com.CampusToursLive.web.dto.RulesActiveRequest;
import com.CampusToursLive.web.dto.RulesReplaceRequest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Lock-order regressions for the availability write paths (CTL-60 review follow-up), with real
 * transactions on real Postgres.
 *
 * <p>Each test pauses the first transaction just before {@code rematerialize}, starts the second,
 * and waits until the second has either finished or is blocked on a lock (read from {@code
 * pg_locks}). It then resumes the first. With an inverted lock order the two wait on each other and
 * Postgres aborts one with "deadlock detected", so one of the futures fails.
 */
@SpringBootTest(properties = {"availability.horizon-job.cron=0 0 0 1 1 ?"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Timeout(90)
class AvailabilityWriteLockOrderIntegrationTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15");

    private static final long TIMEOUT_SECONDS = 20;
    private static final int DAY = 3;

    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoSpyBean private AvailabilityService availabilityService;

    @Autowired private AvailabilityWriteService writeService;
    @Autowired private GuideHorizonClaimService horizonClaims;
    @Autowired private GuideAvailabilityRuleRepository rules;
    @Autowired private GuideProfileRepository guides;
    @Autowired private UserRepository users;
    @Autowired private JdbcTemplate jdbc;

    /** Set on the one thread that should pause before its real {@code rematerialize} call. */
    private final ThreadLocal<Boolean> pauseHere = ThreadLocal.withInitial(() -> false);

    private ExecutorService pool;
    private CountDownLatch paused;
    private CountDownLatch resume;
    private UserEntity user;
    private UUID guideId;

    @BeforeEach
    void setUp() {
        pool = Executors.newFixedThreadPool(2);
        paused = new CountDownLatch(1);
        resume = new CountDownLatch(1);
        seedGuide();
        doAnswer(
                        invocation -> {
                            if (pauseHere.get()) {
                                pauseHere.set(false);
                                paused.countDown();
                                await(resume);
                            }
                            return invocation.callRealMethod();
                        })
                .when(availabilityService)
                .rematerialize(any());
    }

    @AfterEach
    void tearDown() {
        resume.countDown();
        pool.shutdownNow();
    }

    @Test
    void rulePatchThenDayToggle_bothCommit_withoutDeadlock() throws Exception {
        UUID edited = seedRule(LocalTime.of(9, 0));
        UUID other = seedRule(LocalTime.of(14, 0));

        runInterleaved(
                () -> writeService.updateRule(user, edited, windowPatch(90)),
                () -> writeService.setDayActive(guideId, new RulesActiveRequest(DAY, false)));

        assertRule(edited, 90, false);
        assertRule(other, 60, false);
    }

    @Test
    void dayToggleThenRulePatch_patchDoesNotRestoreStaleActiveState() throws Exception {
        // The rule has no @Version, so a PATCH that read it before waiting for the lock would write
        // its stale active=true back over the toggle.
        UUID edited = seedRule(LocalTime.of(9, 0));

        runInterleaved(
                () -> writeService.setDayActive(guideId, new RulesActiveRequest(DAY, false)),
                () -> writeService.updateRule(user, edited, windowPatch(90)));

        assertRule(edited, 90, false);
    }

    @Test
    void horizonJobThenCreateRule_bothCommit_withoutDeadlock() throws Exception {
        runInterleaved(
                () -> horizonClaims.claimAndRematerialize(guideId),
                () ->
                        writeService.createRule(
                                user,
                                new AvailabilityRuleRequest(DAY, "09:00", 60, null, null, null)));

        assertThat(rules.findByGuideId(guideId)).hasSize(1);
    }

    @Test
    void horizonJobThenReplaceRules_bothCommit_withoutDeadlock() throws Exception {
        seedRule(LocalTime.of(9, 0));

        runInterleaved(
                () -> horizonClaims.claimAndRematerialize(guideId),
                () ->
                        writeService.replaceRules(
                                guideId,
                                new RulesReplaceRequest(
                                        DAY,
                                        List.of(new RulesReplaceRequest.Window("14:00", 60)))));

        assertThat(rules.findByGuideId(guideId))
                .extracting(GuideAvailabilityRuleEntity::getStartLocal)
                .containsExactly(LocalTime.of(14, 0));
    }

    @Test
    void twoSchedulers_theSecondSkipsAGuideTheFirstHasClaimed() throws Exception {
        Future<?> first =
                pool.submit(
                        () -> {
                            pauseHere.set(true);
                            horizonClaims.claimAndRematerialize(guideId);
                        });
        await(paused);

        // Finishes while the first still holds the claim: it skips the guide and never waits.
        pool.submit(() -> horizonClaims.claimAndRematerialize(guideId))
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        verify(availabilityService, times(1)).rematerialize(guideId);

        resume.countDown();
        first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /** Runs {@code first} up to its rematerialize, lets {@code second} block or finish, resumes. */
    private void runInterleaved(Runnable first, Runnable second) throws Exception {
        Future<?> a =
                pool.submit(
                        () -> {
                            pauseHere.set(true);
                            first.run();
                        });
        await(paused);
        Future<?> b = pool.submit(second);
        awaitBlockedOrDone(b);
        resume.countDown();

        a.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        b.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private void awaitBlockedOrDone(Future<?> second) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(TIMEOUT_SECONDS));
        while (Instant.now().isBefore(deadline)) {
            Integer waiting =
                    jdbc.queryForObject(
                            "SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class);
            if (second.isDone() || (waiting != null && waiting > 0)) {
                return;
            }
            TimeUnit.MILLISECONDS.sleep(20);
        }
        throw new AssertionError("The second transaction neither blocked nor finished");
    }

    private void assertRule(UUID id, int windowMin, boolean active) {
        GuideAvailabilityRuleEntity rule = rules.findById(id).orElseThrow();
        assertThat(rule.getWindowMin()).isEqualTo(windowMin);
        assertThat(rule.isActive()).isEqualTo(active);
    }

    private static AvailabilityRuleRequest windowPatch(int windowMin) {
        return new AvailabilityRuleRequest(null, null, windowMin, null, null, null);
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            throw new AssertionError("Timed out waiting for latch");
        }
    }

    private UUID seedRule(LocalTime start) {
        GuideAvailabilityRuleEntity r = new GuideAvailabilityRuleEntity();
        r.setId(UUID.randomUUID());
        r.setGuideId(guideId);
        r.setDayOfWeek((short) DAY);
        r.setStartLocal(start);
        r.setWindowMin(60);
        r.setTimezone("America/Los_Angeles");
        r.setEffectiveFrom(LocalDate.now(ZoneOffset.UTC));
        r.setActive(true);
        return rules.saveAndFlush(r).getId();
    }

    private void seedGuide() {
        UserEntity u = new UserEntity();
        u.setId(UUID.randomUUID());
        u.setOidcSubject("lock-order-" + UUID.randomUUID());
        u.setEmail("lock-order-" + UUID.randomUUID() + "@example.com");
        u.setDisplayName("Lock Order Guide");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setPreferredLanguage("en-US");
        u.setTimezone("America/Los_Angeles");
        user = users.save(u);

        GuideProfileEntity g = new GuideProfileEntity();
        g.setId(UUID.randomUUID());
        g.setUserId(user.getId());
        g.setStatus(GuideStatus.VERIFIED);
        guideId = guides.save(g).getId();
    }
}

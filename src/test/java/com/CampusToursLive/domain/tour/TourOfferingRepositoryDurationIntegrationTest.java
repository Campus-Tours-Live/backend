package com.CampusToursLive.domain.tour;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Proves the optional duration filter in {@link TourOfferingRepository#findDiscoverable} against
 * real Postgres: any selected duration matches, and the count query agrees with the rows. Every
 * query is scoped to a freshly inserted university so the demo seed data cannot leak in.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class TourOfferingRepositoryDurationIntegrationTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15");

    @Autowired private TourOfferingRepository offerings;
    @Autowired private EntityManager entityManager;

    private UUID universityId;

    @BeforeEach
    void seedOneOfferingPerDuration() {
        String marker = UUID.randomUUID().toString().substring(0, 8);
        universityId = insertUniversity("uni-duration-" + marker);
        UUID guideId = insertGuide();
        for (int durationMin : new int[] {30, 45, 60, 90}) {
            insertOffering(
                    guideId, universityId, "duration-" + marker + "-" + durationMin, durationMin);
        }
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void noFilter_returnsEveryDuration() {
        assertThat(durations(search(false, List.of(0), 50)))
                .containsExactlyInAnyOrder(30, 45, 60, 90);
    }

    @Test
    void severalDurations_matchAnyOfThem() {
        assertThat(durations(search(true, List.of(30, 90), 50))).containsExactlyInAnyOrder(30, 90);
    }

    @Test
    void countAgreesWithFilteredRows_underPaging() {
        Page<TourOfferingEntity> page = search(true, List.of(30, 45, 60), 2);
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).hasSize(2);
    }

    private Page<TourOfferingEntity> search(boolean filter, List<Integer> values, int size) {
        return offerings.findDiscoverable(
                universityId,
                false,
                List.of(TourTopic.values()[0]),
                "",
                null,
                null,
                filter,
                values,
                false,
                "",
                PageRequest.of(0, size));
    }

    private static List<Integer> durations(Page<TourOfferingEntity> page) {
        return page.getContent().stream().map(TourOfferingEntity::getDurationMin).toList();
    }

    private UUID insertUniversity(String slug) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO universities (id, slug, name, city, status)
                        VALUES (:id, :slug, :name, 'Test City', CAST('ACTIVE' AS university_status))
                        """)
                .setParameter("id", id)
                .setParameter("slug", slug)
                .setParameter("name", "University " + slug)
                .executeUpdate();
        return id;
    }

    private UUID insertGuide() {
        UUID userId = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO users (id, display_name, account_status)
                        VALUES (:id, 'Duration Guide', 'ACTIVE')
                        """)
                .setParameter("id", userId)
                .executeUpdate();

        UUID guideId = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO guide_profiles (id, user_id, guide_status)
                        VALUES (:id, :userId, CAST('VERIFIED' AS guide_application_status))
                        """)
                .setParameter("id", guideId)
                .setParameter("userId", userId)
                .executeUpdate();
        return guideId;
    }

    private void insertOffering(UUID guideId, UUID universityId, String title, int durationMin) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO tour_offerings (
                          id, guide_id, university_id, title, slug, description, topic,
                          duration_min, price_cents, status
                        )
                        VALUES (
                          :id, :guideId, :universityId, :title, :slug, '',
                          CAST('GENERAL_CAMPUS' AS tour_topic), :durationMin, 5000,
                          CAST('ACTIVE' AS tour_status)
                        )
                        """)
                .setParameter("id", id)
                .setParameter("guideId", guideId)
                .setParameter("universityId", universityId)
                .setParameter("title", title)
                .setParameter("slug", "slug-" + id)
                .setParameter("durationMin", durationMin)
                .executeUpdate();
    }
}

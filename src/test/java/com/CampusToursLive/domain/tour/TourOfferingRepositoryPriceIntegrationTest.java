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
 * Proves the optional {@code minPriceCents} / {@code maxPriceCents} bounds in {@link
 * TourOfferingRepository#findDiscoverable} against real Postgres: inclusive on both ends, open when
 * {@code null}, and a count query that agrees with the filtered rows. Mirrors the Testcontainers
 * setup of {@link TourOfferingRepositoryTopicIntegrationTest}, and scopes every query to a freshly
 * inserted university so the demo seed data cannot leak in.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class TourOfferingRepositoryPriceIntegrationTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15");

    @Autowired private TourOfferingRepository offerings;
    @Autowired private EntityManager entityManager;

    private UUID universityId;

    @BeforeEach
    void seedOfferingsAcrossPrices() {
        String marker = UUID.randomUUID().toString().substring(0, 8);
        universityId = insertUniversity("uni-price-" + marker);
        UUID guideId = insertGuide();
        for (int priceCents : new int[] {2000, 3000, 5000, 7000, 9000}) {
            insertOffering(guideId, universityId, "price-" + marker + "-" + priceCents, priceCents);
        }
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void noBounds_returnsEveryPrice() {
        assertThat(prices(null, null)).containsExactlyInAnyOrder(2000, 3000, 5000, 7000, 9000);
    }

    @Test
    void minOnly_isInclusive() {
        assertThat(prices(5000, null)).containsExactlyInAnyOrder(5000, 7000, 9000);
    }

    @Test
    void maxOnly_isInclusive() {
        assertThat(prices(null, 3000)).containsExactlyInAnyOrder(2000, 3000);
    }

    @Test
    void minAndMax_returnsTheInclusiveRange() {
        assertThat(prices(3000, 7000)).containsExactlyInAnyOrder(3000, 5000, 7000);
    }

    @Test
    void equalMinAndMax_returnsExactPrice() {
        assertThat(prices(5000, 5000)).containsExactly(5000);
    }

    @Test
    void rangeWithNoMatches_returnsEmpty() {
        assertThat(prices(9500, 20000)).isEmpty();
    }

    @Test
    void countAgreesWithFilteredRows_underPaging() {
        Page<TourOfferingEntity> page =
                offerings.findDiscoverable(
                        universityId,
                        false,
                        List.of(TourTopic.values()[0]),
                        "",
                        3000,
                        7000,
                        false,
                        List.of(0),
                        false,
                        "",
                        PageRequest.of(0, 2));
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).hasSize(2);
    }

    @Test
    void fiveArgOverload_applyingNoPriceBounds_returnsEveryPrice() {
        Page<TourOfferingEntity> page =
                offerings.findDiscoverable(
                        universityId,
                        false,
                        List.of(TourTopic.values()[0]),
                        "",
                        PageRequest.of(0, 50));
        assertThat(page.getContent()).hasSize(5);
    }

    private List<Integer> prices(Integer min, Integer max) {
        return offerings
                .findDiscoverable(
                        universityId,
                        false,
                        List.of(TourTopic.values()[0]),
                        "",
                        min,
                        max,
                        false,
                        List.of(0),
                        false,
                        "",
                        PageRequest.of(0, 50))
                .getContent()
                .stream()
                .map(o -> (int) o.getPriceCents())
                .toList();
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
                        VALUES (:id, 'Price Guide', 'ACTIVE')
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

    private void insertOffering(UUID guideId, UUID universityId, String title, int priceCents) {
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
                          CAST('GENERAL_CAMPUS' AS tour_topic), 60, :priceCents,
                          CAST('ACTIVE' AS tour_status)
                        )
                        """)
                .setParameter("id", id)
                .setParameter("guideId", guideId)
                .setParameter("universityId", universityId)
                .setParameter("title", title)
                .setParameter("slug", "slug-" + id)
                .setParameter("priceCents", priceCents)
                .executeUpdate();
    }
}

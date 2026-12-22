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
 * Proves the optional language filter in {@link TourOfferingRepository#findDiscoverable} against
 * real Postgres: a tour matches if its {@code languages} JSON array contains any selected tag,
 * matching is on the full tag, and the count query agrees with the rows. Every query is scoped to a
 * freshly inserted university so the demo seed data cannot leak in.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class TourOfferingRepositoryLanguageIntegrationTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15");

    @Autowired private TourOfferingRepository offerings;
    @Autowired private EntityManager entityManager;

    private UUID universityId;

    @BeforeEach
    void seedOfferings() {
        String marker = UUID.randomUUID().toString().substring(0, 8);
        universityId = insertUniversity("uni-language-" + marker);
        UUID guideId = insertGuide();
        insertOffering(guideId, universityId, "english-" + marker, "[\"en-US\"]");
        insertOffering(guideId, universityId, "spanish-" + marker, "[\"es\"]");
        insertOffering(guideId, universityId, "en-es-" + marker, "[\"en-US\", \"es\"]");
        insertOffering(guideId, universityId, "british-" + marker, "[\"en-GB\"]");
        insertOffering(guideId, universityId, "chinese-" + marker, "[\"zh\"]");
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void noFilter_returnsEveryOffering() {
        assertThat(search(false, "", 50).getTotalElements()).isEqualTo(5);
    }

    @Test
    void singleLanguage_matchesOfferingsThatListIt() {
        assertThat(titles(search(true, "es", 50)))
                .allMatch(t -> t.startsWith("spanish-") || t.startsWith("en-es-"))
                .hasSize(2);
    }

    @Test
    void severalLanguages_matchAnyOfThem() {
        assertThat(search(true, "es,zh", 50).getTotalElements()).isEqualTo(3);
    }

    @Test
    void matchesTheFullTag_soEnUsDoesNotMatchEnGb() {
        assertThat(titles(search(true, "en-GB", 50)))
                .singleElement()
                .asString()
                .startsWith("british-");
        assertThat(search(true, "en-US", 50).getTotalElements()).isEqualTo(2);
    }

    @Test
    void unknownLanguage_matchesNothing() {
        assertThat(search(true, "it", 50).getTotalElements()).isZero();
    }

    @Test
    void countAgreesWithFilteredRows_underPaging() {
        Page<TourOfferingEntity> page = search(true, "es,zh", 2);
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).hasSize(2);
    }

    private Page<TourOfferingEntity> search(boolean filter, String csv, int size) {
        return offerings.findDiscoverable(
                universityId,
                false,
                List.of(TourTopic.values()[0]),
                "",
                null,
                null,
                false,
                List.of(0),
                filter,
                csv,
                PageRequest.of(0, size));
    }

    private static List<String> titles(Page<TourOfferingEntity> page) {
        return page.getContent().stream().map(TourOfferingEntity::getTitle).toList();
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
                        VALUES (:id, 'Language Guide', 'ACTIVE')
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

    private void insertOffering(
            UUID guideId, UUID universityId, String title, String languagesJson) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO tour_offerings (
                          id, guide_id, university_id, title, slug, description, topic,
                          duration_min, price_cents, status, languages
                        )
                        VALUES (
                          :id, :guideId, :universityId, :title, :slug, '',
                          CAST('GENERAL_CAMPUS' AS tour_topic), 60, 5000,
                          CAST('ACTIVE' AS tour_status), CAST(:languages AS jsonb)
                        )
                        """)
                .setParameter("id", id)
                .setParameter("guideId", guideId)
                .setParameter("universityId", universityId)
                .setParameter("title", title)
                .setParameter("slug", "slug-" + id)
                .setParameter("languages", languagesJson)
                .executeUpdate();
    }
}

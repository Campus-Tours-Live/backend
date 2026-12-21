package com.CampusToursLive.integration.scorecard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.CampusToursLive.integration.scorecard.SchoolDirectory.SchoolRef;
import com.CampusToursLive.integration.scorecard.UniversityDirectory.SchoolFacts;
import com.CampusToursLive.web.MetaController.Option;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * The outbound half of the Scorecard integration: HTTP + parsing + degradation. This is the
 * behavior that used to live in {@link ScorecardClient} before the cache/rate-limit split — it must
 * be preserved exactly, since {@code ScorecardClient} is now a thin caching facade over it.
 */
class ScorecardApiTest {

    private static final String BASE = "https://scorecard.test/v1";

    /** Wire an api against a mock transport; returns both so tests can set expectations. */
    private record Fixture(ScorecardApi api, MockRestServiceServer server) {}

    private static Fixture fixture(String apiKey) {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new Fixture(new ScorecardApi(builder.build(), apiKey), server);
    }

    // --- the directory boundary -------------------------------------------------------------

    /**
     * The boundary is what makes "university" mean the same thing to the onboarding picker and to
     * the browse-by-state pages. Without it Scorecard answers with all 6,273 schools it knows —
     * trade and certificate programmes included — and a guide typing "academy" is offered them.
     *
     * <p>Asserted on the wire, not on a constant: the filter only exists if it reaches the query
     * string, and a refactor that dropped it would leave any in-Java assertion green.
     */
    @Test
    void bothTheSearchAndTheDirectoryAreScopedToTheBoundary() {
        Fixture search = fixture("KEY");
        search.server()
                .expect(requestTo(Matchers.allOf(BOUNDARY_IN_QUERY)))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
        search.api().searchSchools("academy", 5);
        search.server().verify();

        Fixture directory = fixture("KEY");
        directory
                .server()
                .expect(requestTo(Matchers.allOf(BOUNDARY_IN_QUERY)))
                .andRespond(
                        withSuccess(
                                "{\"metadata\":{\"total\":0},\"results\":[]}",
                                MediaType.APPLICATION_JSON));
        directory.api().directoryPage(0);
        directory.server().verify();
    }

    private static final org.hamcrest.Matcher<String> BOUNDARY_IN_QUERY =
            Matchers.allOf(
                    Matchers.containsString("school.operating=1"),
                    Matchers.containsString("school.degrees_awarded.predominant=3"));

    // --- directoryPage ----------------------------------------------------------------------

    @Test
    void directoryPage_parsesRowsAndUpstreamsTotal() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(
                        requestTo(
                                Matchers.allOf(
                                        Matchers.containsString("per_page=100"),
                                        Matchers.containsString("page=2"))))
                .andRespond(
                        withSuccess(
                                """
                                {"metadata":{"total":1944,"page":2},
                                 "results":[
                                   {"id":243744,"school.name":"Stanford University",
                                    "school.city":"Stanford","school.state":"CA",
                                    "latest.student.size":7841,
                                    "latest.cost.avg_net_price.overall":16597,
                                    "latest.cost.attendance.academic_year":87833}
                                 ]}
                                """,
                                MediaType.APPLICATION_JSON));

        ScorecardApi.DirectoryPage page = f.api().directoryPage(2);

        assertThat(page.total()).isEqualTo(1944);
        assertThat(page.rows())
                .containsExactly(
                        new ScorecardApi.DirectoryRow(
                                "243744",
                                "Stanford University",
                                "Stanford",
                                "CA",
                                new SchoolFacts(7841, 16597, 87833)));
        f.server().verify();
    }

    /**
     * Rows are returned UNFILTERED, blanks and all. The caller counts them against upstream's total
     * to prove nothing was lost, so dropping a row here would make a healthy page look short and
     * discard a perfectly good directory.
     */
    @Test
    void directoryPage_keepsEveryRow_soTheIntegrityCheckDownstreamIsMeaningful() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(
                        withSuccess(
                                """
                                {"metadata":{"total":3},
                                 "results":[
                                   {"id":"","school.name":"No Id"},
                                   {"id":"2","school.name":""},
                                   {"id":"3","school.name":"Real College",
                                    "school.city":"Town","school.state":"OH"}
                                 ]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().directoryPage(0).rows()).hasSize(3);
    }

    /**
     * Size and cost ride on the request that already fetches the names, so adding them costs no
     * extra calls. Asserted on the wire: a field only arrives if it is in the query string.
     */
    @Test
    void directoryPage_asksForSizeAndCostInTheSameSingleRequest() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(
                        requestTo(
                                Matchers.allOf(
                                        Matchers.containsString("latest.student.size"),
                                        Matchers.containsString(
                                                "latest.cost.avg_net_price.overall"),
                                        Matchers.containsString(
                                                "latest.cost.attendance.academic_year"))))
                .andRespond(
                        withSuccess(
                                "{\"metadata\":{\"total\":0},\"results\":[]}",
                                MediaType.APPLICATION_JSON));

        f.api().directoryPage(0);

        f.server().verify(); // exactly the one expected request, no follow-up calls
    }

    /**
     * Scorecard leaves a value out, sends null, or sends a suppression marker when it has no
     * figure. All of those are unknown (null), never 0: a missing net price read as $0 would match
     * every budget. A reported 0 is kept as 0.
     */
    @Test
    void directoryPage_treatsMissingOrUnusableSizeAndCostAsUnknown() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(
                        withSuccess(
                                """
                                {"metadata":{"total":5},
                                 "results":[
                                   {"id":1,"school.name":"Absent","school.state":"CA"},
                                   {"id":2,"school.name":"Nulls","school.state":"CA",
                                    "latest.student.size":null,
                                    "latest.cost.avg_net_price.overall":null,
                                    "latest.cost.attendance.academic_year":null},
                                   {"id":3,"school.name":"Odd","school.state":"CA",
                                    "latest.student.size":"PrivacySuppressed",
                                    "latest.cost.avg_net_price.overall":-5,
                                    "latest.cost.attendance.academic_year":1e12},
                                   {"id":4,"school.name":"Overflow","school.state":"CA",
                                    "latest.student.size":1e400},
                                   {"id":5,"school.name":"Edges","school.state":"CA",
                                    "latest.student.size":0,
                                    "latest.cost.avg_net_price.overall":14814.6,
                                    "latest.cost.attendance.academic_year":85960}
                                 ]}
                                """,
                                MediaType.APPLICATION_JSON));

        List<ScorecardApi.DirectoryRow> rows = f.api().directoryPage(0).rows();

        assertThat(rows)
                .extracting(ScorecardApi.DirectoryRow::facts)
                .containsExactly(
                        SchoolFacts.UNKNOWN,
                        SchoolFacts.UNKNOWN,
                        SchoolFacts.UNKNOWN,
                        SchoolFacts.UNKNOWN,
                        new SchoolFacts(0, 14815, 85960));
    }

    @Test
    void directoryPage_returnsNullWhenItCannotKnow() {
        assertThat(fixture("").api().directoryPage(0)).isNull();
        assertThat(fixture("KEY").api().directoryPage(-1)).isNull();

        Fixture broken = fixture("KEY");
        broken.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(withServerError());
        assertThat(broken.api().directoryPage(0)).isNull();

        Fixture noTotal = fixture("KEY");
        noTotal.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
        assertThat(noTotal.api().directoryPage(0)).isNull();
    }

    // --- searchSchools ----------------------------------------------------------------------

    @Test
    void searchSchools_parsesResultsIntoValueLabelOptions() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("school.name=Stanford")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[
                                  {"id":243744,"school.name":"Stanford University",
                                   "school.city":"Stanford","school.state":"CA"}
                                ]}
                                """,
                                MediaType.APPLICATION_JSON));

        List<Option> out = f.api().searchSchools("Stanford", 5);

        assertThat(out).containsExactly(new Option("243744", "Stanford University — Stanford, CA"));
        f.server().verify();
    }

    @Test
    void searchSchools_skipsRowsMissingIdOrName_andOmitsLocationWhenAbsent() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[
                                  {"id":"","school.name":"No Id University"},
                                  {"id":"1","school.name":""},
                                  {"id":"2","school.name":"Nowhere College",
                                   "school.city":"","school.state":""}
                                ]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().searchSchools("x", 5))
                .containsExactly(new Option("2", "Nowhere College"));
    }

    @Test
    void searchSchools_clampsPerPageIntoOneToFifty() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("per_page=50")))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
        assertThat(f.api().searchSchools("x", 999)).isEmpty();
        f.server().verify();

        Fixture g = fixture("KEY");
        g.server()
                .expect(requestTo(Matchers.containsString("per_page=1")))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
        assertThat(g.api().searchSchools("x", 0)).isEmpty();
        g.server().verify();
    }

    @Test
    void searchSchools_degradesToEmptyOnUpstreamFailure() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(withServerError());

        assertThat(f.api().searchSchools("Stanford", 5)).isEmpty();
    }

    @Test
    void searchSchools_returnsEmptyForBlankKeyOrBlankQuery_withoutCallingUpstream() {
        // No MockRestServiceServer expectations are set: any HTTP call would fail the test.
        assertThat(fixture("").api().searchSchools("Stanford", 5)).isEmpty();
        assertThat(fixture("KEY").api().searchSchools(null, 5)).isEmpty();
        assertThat(fixture("KEY").api().searchSchools("   ", 5)).isEmpty();
        // A null key is normalised to blank rather than NPE-ing.
        assertThat(new ScorecardApi(RestClient.builder().build(), null).searchSchools("x", 5))
                .isEmpty();
    }

    // --- majorsForSchool --------------------------------------------------------------------

    @Test
    void majorsForSchool_dedupesCleanedTitlesAndSortsCaseInsensitively() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("id=243744")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"latest.programs.cip_4_digit":[
                                  {"title":"Computer   Science."},
                                  {"title":"Computer Science"},
                                  {"title":"anthropology."},
                                  {"title":"   "},
                                  {"title":"Biology."}
                                ]}]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().majorsForSchool("243744"))
                .extracting(Option::label)
                .containsExactly("anthropology", "Biology", "Computer Science");
    }

    @Test
    void majorsForSchool_degradesToEmptyOnFailureOrBlankInput() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(withServerError());
        assertThat(f.api().majorsForSchool("243744")).isEmpty();

        assertThat(fixture("").api().majorsForSchool("243744")).isEmpty();
        assertThat(fixture("KEY").api().majorsForSchool(null)).isEmpty();
        assertThat(fixture("KEY").api().majorsForSchool(" ")).isEmpty();
    }

    // --- degreesForSchool -------------------------------------------------------------------

    @Test
    void degreesForSchool_dedupesByLevelAndOrdersLowestToHighest() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("id=243744")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"latest.programs.cip_4_digit":[
                                  {"credential":{"level":5,"title":"Master's Degree."}},
                                  {"credential":{"level":3,"title":"Bachelor's Degree"}},
                                  {"credential":{"level":3,"title":"Bachelor's Degree"}},
                                  {"credential":{"level":2,"title":"Associate's Degree"}},
                                  {"credential":{"level":0,"title":"skip: no level"}},
                                  {"credential":{"level":6,"title":"   "}}
                                ]}]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().degreesForSchool("243744"))
                .extracting(Option::label)
                .containsExactly("Associate's Degree", "Bachelor's Degree", "Master's Degree");
    }

    @Test
    void degreesForSchool_degradesToEmptyOnFailureOrBlankInput() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(withServerError());
        assertThat(f.api().degreesForSchool("243744")).isEmpty();

        assertThat(fixture("").api().degreesForSchool("243744")).isEmpty();
        assertThat(fixture("KEY").api().degreesForSchool(null)).isEmpty();
        assertThat(fixture("KEY").api().degreesForSchool(" ")).isEmpty();
    }

    // --- getSchool --------------------------------------------------------------------------

    @Test
    void getSchool_mapsIdentityAndTrimsId() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("id=243744")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"id":243744,"school.name":"Stanford University",
                                 "school.alias":"Stanford, LSJU",
                                 "school.city":"Stanford","school.state":"CA"}]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().getSchool("  243744  "))
                .isEqualTo(
                        new SchoolRef(
                                "243744", "Stanford University", "Stanford", "Stanford", "CA"));
    }

    @Test
    void getSchool_shortNameIsFirstCommaTrimmedAliasToken() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("id=166683")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"id":166683,"school.name":
                                 "Massachusetts Institute of Technology",
                                 "school.alias":"MIT, M.I.T.",
                                 "school.city":"Cambridge","school.state":"MA"}]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().getSchool("166683").shortName()).isEqualTo("MIT");
    }

    @Test
    void getSchool_shortNameToleratesASingleAliasWithNoComma() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("id=243744")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"id":243744,"school.name":"Stanford University",
                                 "school.alias":"Stanford",
                                 "school.city":"Stanford","school.state":"CA"}]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().getSchool("243744").shortName()).isEqualTo("Stanford");
    }

    @Test
    void getSchool_shortNameSkipsLeadingBlankTokens() {
        Fixture f = fixture("KEY");
        f.server()
                .expect(requestTo(Matchers.containsString("id=243744")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"id":243744,"school.name":"Stanford University",
                                 "school.alias":" , MIT",
                                 "school.city":"Stanford","school.state":"CA"}]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(f.api().getSchool("243744").shortName()).isEqualTo("MIT");
    }

    @Test
    void getSchool_shortNameIsNullWhenAliasAbsentOrAllBlank() {
        Fixture absent = fixture("KEY");
        absent.server()
                .expect(requestTo(Matchers.containsString("id=243744")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"id":243744,"school.name":"Stanford University",
                                 "school.city":"Stanford","school.state":"CA"}]}
                                """,
                                MediaType.APPLICATION_JSON));
        assertThat(absent.api().getSchool("243744").shortName()).isNull();

        Fixture allBlank = fixture("KEY");
        allBlank.server()
                .expect(requestTo(Matchers.containsString("id=243744")))
                .andRespond(
                        withSuccess(
                                """
                                {"results":[{"id":243744,"school.name":"Stanford University",
                                 "school.alias":" , , ",
                                 "school.city":"Stanford","school.state":"CA"}]}
                                """,
                                MediaType.APPLICATION_JSON));
        assertThat(allBlank.api().getSchool("243744").shortName()).isNull();
    }

    @Test
    void getSchool_returnsNullWhenNotFoundOrFailedOrBlank() {
        Fixture notFound = fixture("KEY");
        notFound.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));
        assertThat(notFound.api().getSchool("999")).isNull();

        Fixture failed = fixture("KEY");
        failed.server()
                .expect(requestTo(Matchers.containsString("/schools")))
                .andRespond(withServerError());
        assertThat(failed.api().getSchool("243744")).isNull();

        assertThat(fixture("").api().getSchool("243744")).isNull();
        assertThat(fixture("KEY").api().getSchool(null)).isNull();
        assertThat(fixture("KEY").api().getSchool(" ")).isNull();
    }

    // --- rate-limiter fallbacks -------------------------------------------------------------

    /**
     * The fallbacks are what a caller sees when the "scorecard" limiter is exhausted. They must
     * return the same degraded value the happy path degrades to, and must never rethrow — a
     * propagating RequestNotPermittedException would surface as a 500 on the public typeahead.
     */
    @Test
    void rateLimiterFallbacks_returnDegradedValuesAndNeverThrow() {
        ScorecardApi api = fixture("KEY").api();
        Throwable limitHit = new RuntimeException("RequestNotPermitted");

        assertThatCode(
                        () -> {
                            assertThat(api.searchSchoolsRateLimited("stanford", 5, limitHit))
                                    .isEmpty();
                            assertThat(api.majorsForSchoolRateLimited("243744", limitHit))
                                    .isEmpty();
                            assertThat(api.degreesForSchoolRateLimited("243744", limitHit))
                                    .isEmpty();
                            assertThat(api.getSchoolRateLimited("243744", limitHit)).isNull();
                            assertThat(api.directoryPageRateLimited(0, limitHit)).isNull();
                        })
                .doesNotThrowAnyException();
    }
}

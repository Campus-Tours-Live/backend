package com.CampusToursLive.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.CampusToursLive.domain.guide.GuideApplicationReadService;
import com.CampusToursLive.domain.guide.GuideDecision;
import com.CampusToursLive.domain.guide.GuideDecisionService;
import com.CampusToursLive.domain.guide.GuideStatus;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRole;
import com.CampusToursLive.error.ConflictException;
import com.CampusToursLive.error.ForbiddenException;
import com.CampusToursLive.error.NotFoundException;
import com.CampusToursLive.error.ValidationException;
import com.CampusToursLive.security.CurrentUser;
import com.CampusToursLive.web.dto.AdminGuideApplicationResponse;
import com.CampusToursLive.web.dto.AdminGuideApplicationUniversity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = AdminGuideController.class,
        excludeAutoConfiguration = {
            SecurityAutoConfiguration.class,
            OAuth2ResourceServerAutoConfiguration.class
        })
class AdminGuideControllerTest {

    @Autowired private MockMvc mvc;

    @MockitoBean private CurrentUser currentUser;
    @MockitoBean private GuideDecisionService decisions;
    @MockitoBean private GuideApplicationReadService applications;

    private final UUID adminId = UUID.randomUUID();
    private final UUID guideUserId = UUID.randomUUID();

    private UserEntity admin() {
        UserEntity u = new UserEntity();
        u.setId(adminId);
        return u;
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder decide(
            String body) {
        return post("/admin/guides/{userId}/decision", guideUserId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    @Test
    void list_defaultsToFirstPageOfPending_andReturnsOnlyTheAgreedFields() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN)).thenReturn(admin());
        AdminGuideApplicationResponse row =
                new AdminGuideApplicationResponse(
                        guideUserId.toString(),
                        "Maya Chen",
                        "maya@example.com",
                        "PENDING",
                        Instant.parse("2026-11-20T18:30:00Z"),
                        List.of(
                                new AdminGuideApplicationUniversity(
                                        "u1",
                                        "Michigan",
                                        "maya@school.edu",
                                        "Bachelor's Degree",
                                        "History",
                                        "PENDING")));
        when(applications.list(GuideStatus.PENDING, 0, 20))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        mvc.perform(get("/admin/guides"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].length()").value(6))
                .andExpect(jsonPath("$.data.items[0].userId").value(guideUserId.toString()))
                .andExpect(jsonPath("$.data.items[0].displayName").value("Maya Chen"))
                .andExpect(jsonPath("$.data.items[0].email").value("maya@example.com"))
                .andExpect(jsonPath("$.data.items[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data.items[0].submittedAt").value("2026-11-20T18:30:00Z"))
                .andExpect(jsonPath("$.data.items[0].universities[0].length()").value(6))
                .andExpect(
                        jsonPath("$.data.items[0].universities[0].schoolEmail")
                                .value("maya@school.edu"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.meta.requestId").exists());
    }

    @Test
    void list_passesStatusAndPagingThrough() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN)).thenReturn(admin());
        when(applications.list(GuideStatus.REJECTED, 2, 5))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(2, 5), 0));

        mvc.perform(get("/admin/guides?status=REJECTED&page=2&limit=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(2))
                .andExpect(jsonPath("$.data.size").value(5));
    }

    @Test
    void list_withoutAdmin_is403_andReadsNothing() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN))
                .thenThrow(new ForbiddenException("Missing required role: ADMIN", "ROLE_REQUIRED"));

        mvc.perform(get("/admin/guides"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_REQUIRED"));
        verifyNoInteractions(applications);
    }

    @Test
    void list_unknownStatusOrNonNumericPage_is422() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN)).thenReturn(admin());

        mvc.perform(get("/admin/guides?status=BOGUS")).andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/admin/guides?page=abc")).andExpect(status().isUnprocessableEntity());
        verifyNoInteractions(applications);
    }

    @Test
    void approve_returnsEnvelope() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN)).thenReturn(admin());
        when(decisions.decide(adminId, guideUserId, GuideDecision.APPROVE, null))
                .thenReturn(GuideStatus.VERIFIED);

        mvc.perform(decide("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(guideUserId.toString()))
                .andExpect(jsonPath("$.data.status").value("VERIFIED"))
                .andExpect(jsonPath("$.meta.requestId").exists());
    }

    @Test
    void missingAdmin_is403() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN))
                .thenThrow(new ForbiddenException("Missing required role: ADMIN", "ROLE_REQUIRED"));

        mvc.perform(decide("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_REQUIRED"));
    }

    @Test
    void pendingCaller_is404() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN))
                .thenThrow(
                        new NotFoundException(
                                "Account not provisioned", "ACCOUNT_NOT_PROVISIONED"));

        mvc.perform(decide("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_PROVISIONED"));
    }

    @Test
    void unknownGuide_is404() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN)).thenReturn(admin());
        when(decisions.decide(eq(adminId), eq(guideUserId), eq(GuideDecision.APPROVE), isNull()))
                .thenThrow(new NotFoundException("Guide not found"));

        mvc.perform(decide("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Guide not found"));
    }

    @Test
    void notPending_is409() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN)).thenReturn(admin());
        when(decisions.decide(any(), any(), any(), any()))
                .thenThrow(ConflictException.guideApplicationNotPending("VERIFIED"));

        mvc.perform(decide("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GUIDE_APPLICATION_NOT_PENDING"))
                .andExpect(jsonPath("$.currentStatus").value("VERIFIED"));
    }

    @Test
    void rejectWithoutReason_is422() throws Exception {
        when(currentUser.requireRole(UserRole.ADMIN)).thenReturn(admin());
        when(decisions.decide(adminId, guideUserId, GuideDecision.REJECT, null))
                .thenThrow(
                        new ValidationException(
                                "A reason is required to reject a guide application"));

        mvc.perform(decide("{\"decision\":\"REJECT\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void missingDecision_is422() throws Exception {
        mvc.perform(decide("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.decision").exists());
    }
}

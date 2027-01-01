package com.CampusToursLive.domain.guide;

import com.CampusToursLive.domain.university.UniversityEntity;
import com.CampusToursLive.domain.university.UniversityRepository;
import com.CampusToursLive.domain.user.UserEntity;
import com.CampusToursLive.domain.user.UserRepository;
import com.CampusToursLive.web.dto.AdminGuideApplicationResponse;
import com.CampusToursLive.web.dto.AdminGuideApplicationUniversity;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin list of guide applications. Role checks live in the web layer. */
@Service
public class GuideApplicationReadService {

    private static final int MAX_LIMIT = 50;

    /** Oldest first, so nobody waits behind newer applicants; the id keeps paging stable. */
    private static final Sort OLDEST_FIRST = Sort.by("createdAt", "id");

    private final GuideProfileRepository guides;
    private final GuideUniversityRepository guideUniversities;
    private final UniversityRepository universities;
    private final UserRepository users;

    public GuideApplicationReadService(
            GuideProfileRepository guides,
            GuideUniversityRepository guideUniversities,
            UniversityRepository universities,
            UserRepository users) {
        this.guides = guides;
        this.guideUniversities = guideUniversities;
        this.universities = universities;
        this.users = users;
    }

    /**
     * A page of applications with the given status, oldest first.
     *
     * <p>{@code guide_status} defaults to PENDING, so on its own it does not mean there is
     * something to decide. {@link GuideDecisionService#decide} also needs a PENDING university and
     * returns a 409 without one, so the PENDING list requires both.
     *
     * <p>{@code submittedAt} is the profile's {@code created_at}: onboarding creates the profile
     * and submits the application in one transaction, and a guide can onboard only once.
     */
    @Transactional(readOnly = true)
    public Page<AdminGuideApplicationResponse> list(GuideStatus status, int page, int limit) {
        int capped = Math.min(Math.max(limit, 1), MAX_LIMIT);
        int safePage = Math.max(page, 0);
        Page<GuideProfileEntity> rows =
                guides.findApplications(
                        status,
                        status == GuideStatus.PENDING,
                        PageRequest.of(safePage, capped, OLDEST_FIRST));

        // One query per table for the whole page, rather than one per row.
        Map<UUID, UserEntity> usersById =
                users.findAllById(rows.map(GuideProfileEntity::getUserId).getContent()).stream()
                        .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        Map<UUID, List<GuideUniversityEntity>> submittedByGuide =
                guideUniversities
                        .findByGuideProfileIdIn(rows.map(GuideProfileEntity::getId).getContent())
                        .stream()
                        .filter(
                                gu ->
                                        gu.getVerificationStatus()
                                                != GuideVerificationStatus.NOT_SUBMITTED)
                        .collect(Collectors.groupingBy(GuideUniversityEntity::getGuideProfileId));
        Map<UUID, String> universityNames =
                universities
                        .findAllById(
                                submittedByGuide.values().stream()
                                        .flatMap(List::stream)
                                        .map(GuideUniversityEntity::getUniversityId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        UniversityEntity::getId, UniversityEntity::getName));

        return rows.map(
                guide -> {
                    UserEntity user = usersById.get(guide.getUserId());
                    return new AdminGuideApplicationResponse(
                            user.getId().toString(),
                            user.getDisplayName(),
                            user.getEmail(),
                            guide.getStatus().name(),
                            guide.getCreatedAt(),
                            submittedByGuide.getOrDefault(guide.getId(), List.of()).stream()
                                    .map(gu -> toUniversity(gu, universityNames))
                                    .toList());
                });
    }

    private static AdminGuideApplicationUniversity toUniversity(
            GuideUniversityEntity gu, Map<UUID, String> universityNames) {
        return new AdminGuideApplicationUniversity(
                gu.getUniversityId().toString(),
                universityNames.get(gu.getUniversityId()),
                gu.getSchoolEmail(),
                gu.getDegree(),
                gu.getMajor(),
                gu.getVerificationStatus().name());
    }
}

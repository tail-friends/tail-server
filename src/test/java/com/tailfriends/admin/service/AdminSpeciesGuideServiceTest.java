package com.tailfriends.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.tailfriends.admin.dto.AdminSpeciesGuideRequest;
import com.tailfriends.admin.dto.AdminSpeciesGuideRequest.Section;
import com.tailfriends.global.exception.BusinessException;
import com.tailfriends.global.exception.ErrorCode;
import com.tailfriends.species.domain.GuideSection;
import com.tailfriends.species.domain.Home;
import com.tailfriends.species.domain.Shape;
import com.tailfriends.species.domain.Species;
import com.tailfriends.species.domain.SpeciesGuide;
import com.tailfriends.admin.dto.AdminSpeciesGuideResponse;
import com.tailfriends.global.security.CurrentUser;
import com.tailfriends.species.dto.SpeciesGuideResponse;
import com.tailfriends.user.domain.Provider;
import com.tailfriends.user.domain.User;
import com.tailfriends.user.repository.UserRepository;
import java.time.Clock;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import com.tailfriends.species.repository.SpeciesGuideRepository;
import com.tailfriends.species.repository.SpeciesRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminSpeciesGuideServiceTest {

    // 2026-10-20 15:30 UTC = 2026-10-21 00:30 KST
    private static final Instant SAVED_AT = Instant.parse("2026-10-20T15:30:00Z");
    private static final Long ADMIN_ID = 1L;
    // 2026-11-20 15:30 UTC = 2026-11-21 00:30 KST
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T15:30:00Z"), ZoneOffset.UTC);

    @Mock
    private SpeciesRepository speciesRepository;

    @Mock
    private SpeciesGuideRepository speciesGuideRepository;

    @Mock
    private CurrentUser currentUser;

    @Mock
    private UserRepository userRepository;

    private AdminSpeciesGuideService adminSpeciesGuideService;

    private final Species species = Species.builder()
            .name("레오파드 게코").shape(Shape.GECKO).feedIntervalDays(4).defaultHome(Home.DESERT).build();

    private final User admin = User.builder().provider(Provider.KAKAO).providerId("1").nickname("운영자").build();

    @BeforeEach
    void setUp() {
        // 편집용 조회는 운영자를 묻지 않는다
        lenient().when(currentUser.id()).thenReturn(ADMIN_ID);
        adminSpeciesGuideService = new AdminSpeciesGuideService(
                currentUser, userRepository, speciesRepository, speciesGuideRepository, CLOCK);
    }

    @Test
    void 바뀐_섹션이_있으면_마지막_수정_날짜와_운영자를_남긴다() {
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));
        given(speciesGuideRepository.findAllBySpeciesId(1L)).willReturn(List.of());
        given(speciesGuideRepository.save(any())).willAnswer(invocation -> saved(invocation.getArgument(0)));
        given(userRepository.getReferenceById(ADMIN_ID)).willReturn(admin);

        AdminSpeciesGuideResponse response = adminSpeciesGuideService.saveGuide(1L,
                new AdminSpeciesGuideRequest(List.of(new Section(GuideSection.FEED, "귀뚜라미")), null));

        assertThat(response.updatedAt()).isEqualTo(LocalDate.of(2026, 11, 21));
        assertThat(response.updatedBy()).isEqualTo("운영자");
    }

    @Test
    void 내용이_모두_같으면_마지막_수정_날짜와_운영자를_바꾸지_않는다() {
        Instant before = Instant.parse("2026-10-01T00:00:00Z");
        species.markGuideUpdated(null, before);
        SpeciesGuide feed = saved(SpeciesGuide.of(species, GuideSection.FEED, "귀뚜라미"));
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));
        given(speciesGuideRepository.findAllBySpeciesId(1L)).willReturn(List.of(feed));

        AdminSpeciesGuideResponse response = adminSpeciesGuideService.saveGuide(1L,
                new AdminSpeciesGuideRequest(List.of(new Section(GuideSection.FEED, "귀뚜라미")), before));

        assertThat(species.getGuideUpdatedAt()).isEqualTo(before);
        assertThat(response.savedAt()).isEqualTo(before);
        assertThat(response.updatedBy()).isNull();
        verify(userRepository, never()).getReferenceById(any());
    }

    @Test
    void 섹션을_지우기만_해도_수정으로_본다() {
        SpeciesGuide feed = saved(SpeciesGuide.of(species, GuideSection.FEED, "귀뚜라미"));
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));
        given(speciesGuideRepository.findAllBySpeciesId(1L)).willReturn(List.of(feed));
        given(userRepository.getReferenceById(ADMIN_ID)).willReturn(admin);

        adminSpeciesGuideService.saveGuide(1L, new AdminSpeciesGuideRequest(List.of(), null));

        assertThat(species.getGuideUpdatedBy()).isSameAs(admin);
        assertThat(species.getGuideUpdatedAt()).isEqualTo(CLOCK.instant());
    }

    @Test
    void 편집용_조회는_작성_전이면_작성_현황이_null이다() {
        given(speciesRepository.findById(1L)).willReturn(Optional.of(species));
        given(speciesGuideRepository.findAllBySpeciesId(1L)).willReturn(List.of());

        AdminSpeciesGuideResponse response = adminSpeciesGuideService.getGuide(1L);

        assertThat(response.sections()).isEmpty();
        assertThat(response.updatedAt()).isNull();
        assertThat(response.updatedBy()).isNull();
    }

    @Test
    void 없던_섹션은_만들고_있던_섹션은_내용을_바꾸고_보내지_않은_섹션은_지운다() {
        SpeciesGuide habit = saved(SpeciesGuide.of(species, GuideSection.HABIT, "야행성"));
        SpeciesGuide health = saved(SpeciesGuide.of(species, GuideSection.HEALTH, "탈피 부전 주의"));
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));
        given(speciesGuideRepository.findAllBySpeciesId(1L)).willReturn(List.of(habit, health));
        given(speciesGuideRepository.save(any())).willAnswer(invocation -> saved(invocation.getArgument(0)));
        given(userRepository.getReferenceById(ADMIN_ID)).willReturn(admin);

        AdminSpeciesGuideResponse response = adminSpeciesGuideService.saveGuide(1L,
                new AdminSpeciesGuideRequest(List.of(
                new Section(GuideSection.FEED, "귀뚜라미, 밀웜"),
                new Section(GuideSection.HABIT, "야행성, 온순함")), null));

        assertThat(habit.getBody()).isEqualTo("야행성, 온순함");
        verify(speciesGuideRepository).delete(health);
        verify(speciesGuideRepository).flush();
        assertThat(response.sections()).extracting(SpeciesGuideResponse.Section::key)
                .containsExactly(GuideSection.HABIT, GuideSection.FEED);
        assertThat(response.sections().get(1).title()).isEqualTo("먹이");
        assertThat(response.sections().get(1).updatedAt()).isEqualTo(LocalDate.of(2026, 10, 21));
    }

    @Test
    void 빈_목록을_보내면_모든_섹션을_지운다() {
        SpeciesGuide habit = saved(SpeciesGuide.of(species, GuideSection.HABIT, "야행성"));
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));
        given(speciesGuideRepository.findAllBySpeciesId(1L)).willReturn(List.of(habit));
        given(userRepository.getReferenceById(ADMIN_ID)).willReturn(admin);

        AdminSpeciesGuideResponse response =
                adminSpeciesGuideService.saveGuide(1L, new AdminSpeciesGuideRequest(List.of(), null));

        verify(speciesGuideRepository).delete(habit);
        assertThat(response.sections()).isEmpty();
    }

    @Test
    void 같은_섹션을_두_번_보내면_INVALID_INPUT() {
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));

        assertThatThrownBy(() -> adminSpeciesGuideService.saveGuide(1L, new AdminSpeciesGuideRequest(List.of(
                new Section(GuideSection.FEED, "귀뚜라미"),
                new Section(GuideSection.FEED, "밀웜")), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_INPUT);
        verify(speciesGuideRepository, never()).save(any());
    }

    @Test
    void 없는_종이면_SPECIES_NOT_FOUND() {
        given(speciesRepository.findByIdForUpdate(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> adminSpeciesGuideService.saveGuide(99L, new AdminSpeciesGuideRequest(List.of(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.SPECIES_NOT_FOUND);
    }

    @Test
    void 고치기_시작한_뒤_다른_저장이_있었으면_아무것도_바꾸지_않고_GUIDE_CONFLICT() {
        Instant other = Instant.parse("2026-11-01T00:00:00Z");
        species.markGuideUpdated(null, other);
        SpeciesGuide feed = saved(SpeciesGuide.of(species, GuideSection.FEED, "귀뚜라미"));
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));

        assertThatThrownBy(() -> adminSpeciesGuideService.saveGuide(1L, new AdminSpeciesGuideRequest(
                List.of(new Section(GuideSection.FEED, "밀웜")), Instant.parse("2026-10-01T00:00:00Z"))))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.GUIDE_CONFLICT);
        assertThat(feed.getBody()).isEqualTo("귀뚜라미");
        assertThat(species.getGuideUpdatedAt()).isEqualTo(other);
        verify(speciesGuideRepository, never()).findAllBySpeciesId(any());
    }

    @Test
    void 작성된_가이드에_baseSavedAt_없이_저장하면_GUIDE_CONFLICT() {
        species.markGuideUpdated(null, Instant.parse("2026-11-01T00:00:00Z"));
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));

        assertThatThrownBy(() -> adminSpeciesGuideService.saveGuide(1L, new AdminSpeciesGuideRequest(List.of(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.GUIDE_CONFLICT);
    }

    @Test
    void 작성_전_가이드에_저장하면_baseSavedAt이_있어도_GUIDE_CONFLICT() {
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));

        assertThatThrownBy(() -> adminSpeciesGuideService.saveGuide(1L, new AdminSpeciesGuideRequest(
                List.of(), Instant.parse("2026-11-01T00:00:00Z"))))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.GUIDE_CONFLICT);
    }

    @Test
    void 저장_시각은_DB_정밀도인_마이크로초로_잘라_남기고_응답의_savedAt과_같다() {
        Clock nanoClock = Clock.fixed(Instant.parse("2026-11-20T15:30:00.123456789Z"), ZoneOffset.UTC);
        adminSpeciesGuideService = new AdminSpeciesGuideService(
                currentUser, userRepository, speciesRepository, speciesGuideRepository, nanoClock);
        given(speciesRepository.findByIdForUpdate(1L)).willReturn(Optional.of(species));
        given(speciesGuideRepository.findAllBySpeciesId(1L)).willReturn(List.of());
        given(speciesGuideRepository.save(any())).willAnswer(invocation -> saved(invocation.getArgument(0)));
        given(userRepository.getReferenceById(ADMIN_ID)).willReturn(admin);

        AdminSpeciesGuideResponse response = adminSpeciesGuideService.saveGuide(1L,
                new AdminSpeciesGuideRequest(List.of(new Section(GuideSection.FEED, "귀뚜라미")), null));

        Instant expected = Instant.parse("2026-11-20T15:30:00.123456Z");
        assertThat(species.getGuideUpdatedAt()).isEqualTo(expected);
        assertThat(response.savedAt()).isEqualTo(expected);
    }

    private static SpeciesGuide saved(SpeciesGuide guide) {
        ReflectionTestUtils.setField(guide, "updatedAt", SAVED_AT);
        return guide;
    }
}

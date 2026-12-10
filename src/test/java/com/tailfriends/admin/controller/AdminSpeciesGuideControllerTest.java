package com.tailfriends.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tailfriends.admin.dto.AdminSpeciesGuideResponse;
import com.tailfriends.admin.service.AdminSpeciesGuideService;
import com.tailfriends.global.exception.BusinessException;
import com.tailfriends.global.exception.ErrorCode;
import com.tailfriends.global.support.WebMvcTestSupport;
import com.tailfriends.global.support.WithMockUserId;
import com.tailfriends.species.domain.GuideSection;
import com.tailfriends.species.dto.SpeciesGuideResponse;
import com.tailfriends.user.domain.Role;
import com.tailfriends.user.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminSpeciesGuideController.class)
@WebMvcTestSupport
class AdminSpeciesGuideControllerTest {

    private static final String BODY = """
            { "sections": [ { "key": "FEED", "body": "귀뚜라미, 밀웜" } ] }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private AdminSpeciesGuideService adminSpeciesGuideService;

    @BeforeEach
    void setUp() {
        // @WithMockUserId의 기본 ID(1)를 관리자로 둔다. 일반 사용자는 다른 ID로 테스트한다
        given(userRepository.findRoleById(1L)).willReturn(Optional.of(Role.ADMIN));
    }

    @Test
    @WithMockUserId(role = "ADMIN")
    void 가이드를_저장한다() throws Exception {
        given(adminSpeciesGuideService.saveGuide(eq(1L), any())).willReturn(guide());

        mockMvc.perform(put("/api/v1/admin/species/1/guide").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0].key").value("FEED"))
                .andExpect(jsonPath("$.data.sections[0].title").value("먹이"))
                .andExpect(jsonPath("$.data.updatedAt").value("2026-10-21"))
                .andExpect(jsonPath("$.data.updatedBy").value("운영자"))
                .andExpect(jsonPath("$.data.savedAt").value("2026-10-20T15:30:00.123456Z"));
    }

    @Test
    @WithMockUserId(role = "ADMIN")
    void 저장_요청의_baseSavedAt을_서비스에_넘긴다() throws Exception {
        given(adminSpeciesGuideService.saveGuide(eq(1L), any())).willReturn(guide());

        mockMvc.perform(put("/api/v1/admin/species/1/guide").contentType(MediaType.APPLICATION_JSON).content("""
                        { "sections": [], "baseSavedAt": "2026-10-20T15:30:00.123456Z" }
                        """))
                .andExpect(status().isOk());

        verify(adminSpeciesGuideService).saveGuide(eq(1L), argThat(request ->
                Instant.parse("2026-10-20T15:30:00.123456Z").equals(request.baseSavedAt())));
    }

    @Test
    @WithMockUserId(role = "ADMIN")
    void 다른_운영자가_먼저_저장했으면_409() throws Exception {
        given(adminSpeciesGuideService.saveGuide(eq(1L), any()))
                .willThrow(new BusinessException(ErrorCode.GUIDE_CONFLICT));

        mockMvc.perform(put("/api/v1/admin/species/1/guide").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("GUIDE_CONFLICT"));
    }

    @Test
    @WithMockUserId(role = "ADMIN")
    void 편집용_가이드를_마지막_수정_날짜와_운영자와_함께_조회한다() throws Exception {
        given(adminSpeciesGuideService.getGuide(1L)).willReturn(guide());

        mockMvc.perform(get("/api/v1/admin/species/1/guide"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0].body").value("귀뚜라미, 밀웜"))
                .andExpect(jsonPath("$.data.updatedAt").value("2026-10-21"))
                .andExpect(jsonPath("$.data.updatedBy").value("운영자"))
                .andExpect(jsonPath("$.data.savedAt").value("2026-10-20T15:30:00.123456Z"));
    }

    @Test
    @WithMockUserId(2L)
    void 일반_사용자는_편집용_조회도_403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/species/1/guide"))
                .andExpect(status().isForbidden());
    }

    private static AdminSpeciesGuideResponse guide() {
        return new AdminSpeciesGuideResponse(1L, "레오파드 게코",
                List.of(new SpeciesGuideResponse.Section(GuideSection.FEED, "먹이", "귀뚜라미, 밀웜",
                        LocalDate.of(2026, 10, 21))),
                LocalDate.of(2026, 10, 21), "운영자", Instant.parse("2026-10-20T15:30:00.123456Z"));
    }

    @Test
    @WithMockUserId(role = "ADMIN")
    void 내용이_비어_있으면_400() throws Exception {
        mockMvc.perform(put("/api/v1/admin/species/1/guide").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"sections\": [ { \"key\": \"FEED\", \"body\": \" \" } ] }"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @WithMockUserId(role = "ADMIN")
    void 없는_섹션_키면_400() throws Exception {
        mockMvc.perform(put("/api/v1/admin/species/1/guide").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"sections\": [ { \"key\": \"SLEEP\", \"body\": \"낮잠\" } ] }"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @WithMockUserId(2L)
    void 일반_사용자는_403() throws Exception {
        mockMvc.perform(put("/api/v1/admin/species/1/guide").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }
}

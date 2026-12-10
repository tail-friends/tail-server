package com.tailfriends.admin.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tailfriends.global.security.JwtProvider;
import com.tailfriends.global.support.AdminTokens;
import com.tailfriends.global.support.IntegrationTestSupport;
import com.tailfriends.global.util.KstDate;
import com.tailfriends.species.repository.SpeciesRepository;
import com.tailfriends.user.domain.Provider;
import com.tailfriends.user.domain.Role;
import com.tailfriends.user.domain.User;
import com.tailfriends.user.repository.UserRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 컨테이너 DB를 다른 통합 테스트와 함께 쓰므로, 만든 종은 테스트가 끝나면 지운다. (공개 종 목록은 초기 10종 기준)
 */
class AdminSpeciesIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtProvider jwtProvider;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SpeciesRepository speciesRepository;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        speciesRepository.deleteAllById(createdIds);
    }

    @Test
    void 관리자가_추가한_종은_앱의_종_목록에_보이고_숨기면_빠진다() throws Exception {
        String admin = adminToken();
        Integer id = createSpecies(admin, "토케이 게코 " + System.nanoTime());

        mockMvc.perform(get("/api/v1/species"))
                .andExpect(jsonPath("$.data.species[*].id", hasItem(id)));

        mockMvc.perform(delete("/api/v1/admin/species/" + id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/species"))
                .andExpect(jsonPath("$.data.species[*].id", not(hasItem(id))));
        mockMvc.perform(get("/api/v1/admin/species").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.species[?(@.id == " + id + ")].hidden").value(true));
    }

    @Test
    void 보낸_필드만_수정하고_hidden_false로_다시_보이게_한다() throws Exception {
        String admin = adminToken();
        Integer id = createSpecies(admin, "토케이 게코 " + System.nanoTime());
        mockMvc.perform(delete("/api/v1/admin/species/" + id).header(HttpHeaders.AUTHORIZATION, admin));

        mockMvc.perform(patch("/api/v1/admin/species/" + id).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"feedIntervalDays\": 6, \"hidden\": false }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.feedIntervalDays").value(6))
                .andExpect(jsonPath("$.data.shape").value("gecko"))
                .andExpect(jsonPath("$.data.envRange.humidity.min").value(60))
                .andExpect(jsonPath("$.data.hidden").value(false));
    }

    @Test
    void 검색용_이름과_노출_순서를_저장하고_노출_순서대로_목록에_나온다() throws Exception {
        String admin = adminToken();
        String name = "토케이 게코 " + System.nanoTime();
        String body = mockMvc.perform(post("/api/v1/admin/species").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "%s", "shape": "GECKO", "feedIntervalDays": 5, "defaultHome": "FOREST",
                                  "category": "reptile", "englishName": " Tokay gecko ", "scientificName": "Gekko gecko",
                                  "aliases": ["토케이", " 토케이 "], "displayOrder": 15 }
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.category").value("reptile"))
                .andExpect(jsonPath("$.data.englishName").value("Tokay gecko"))
                .andExpect(jsonPath("$.data.aliases", contains("토케이")))
                .andExpect(jsonPath("$.data.displayOrder").value(15))
                .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.data.id");
        createdIds.add(id.longValue());

        // 레오파드 게코(10)와 크레스티드 게코(20) 사이
        mockMvc.perform(get("/api/v1/species"))
                .andExpect(jsonPath("$.data.species[1].id").value(id))
                .andExpect(jsonPath("$.data.species[1].scientificName").value("Gekko gecko"))
                .andExpect(jsonPath("$.data.species[1].displayOrder").doesNotExist());

        mockMvc.perform(patch("/api/v1/admin/species/" + id).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"aliases\": [\"게코 게코\"] }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aliases", contains("게코 게코")))
                .andExpect(jsonPath("$.data.englishName").value("Tokay gecko"));
    }

    @Test
    void 이미_있는_이름이면_400() throws Exception {
        mockMvc.perform(post("/api/v1/admin/species").header(HttpHeaders.AUTHORIZATION, adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("레오파드 게코")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void 가이드를_저장하면_종_목록과_편집용_조회에_마지막_수정_날짜와_운영자가_나온다() throws Exception {
        String admin = adminToken();
        Integer id = createSpecies(admin, "토케이 게코 " + System.nanoTime());
        String today = LocalDate.now(KstDate.ZONE).toString();

        mockMvc.perform(get("/api/v1/admin/species").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.data.species[?(@.id == " + id + ")].guideUpdatedAt").value((Object) null));

        mockMvc.perform(put("/api/v1/admin/species/" + id + "/guide").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"sections\": [ { \"key\": \"FEED\", \"body\": \"귀뚜라미\" } ] }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedAt").value(today))
                .andExpect(jsonPath("$.data.updatedBy").value("관리자"));

        mockMvc.perform(get("/api/v1/admin/species").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.data.species[?(@.id == " + id + ")].guideUpdatedAt").value(today))
                .andExpect(jsonPath("$.data.species[?(@.id == " + id + ")].guideUpdatedBy").value("관리자"));
        mockMvc.perform(get("/api/v1/admin/species/" + id + "/guide").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.data.sections[0].body").value("귀뚜라미"))
                .andExpect(jsonPath("$.data.updatedBy").value("관리자"));

        clearGuide(admin, id);
    }

    @Test
    void 응답의_savedAt으로_다시_저장하면_성공하고_그_전_savedAt으로_저장하면_409() throws Exception {
        String admin = adminToken();
        Integer id = createSpecies(admin, "토케이 게코 " + System.nanoTime());

        String first = saveGuide(admin, id, "귀뚜라미", null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String firstSavedAt = JsonPath.read(first, "$.data.savedAt");
        mockMvc.perform(get("/api/v1/admin/species/" + id + "/guide").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.data.savedAt").value(firstSavedAt));

        // DB에서 다시 읽은 값과 응답 값이 같아야 바로 다시 저장할 수 있다
        String second = saveGuide(admin, id, "귀뚜라미, 밀웜", firstSavedAt)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String secondSavedAt = JsonPath.read(second, "$.data.savedAt");

        saveGuide(admin, id, "밀웜", firstSavedAt)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("GUIDE_CONFLICT"));
        // 작성된 가이드에 baseSavedAt 없이 보내는 이전 클라이언트도 막는다
        saveGuide(admin, id, "밀웜", null)
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/admin/species/" + id + "/guide").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.data.sections[0].body").value("귀뚜라미, 밀웜"))
                .andExpect(jsonPath("$.data.savedAt").value(secondSavedAt));

        clearGuide(admin, id);
    }

    @Test
    void 같은_savedAt으로_동시에_저장하면_하나만_성공한다() throws Exception {
        String admin = adminToken();
        Integer id = createSpecies(admin, "토케이 게코 " + System.nanoTime());
        String base = JsonPath.read(saveGuide(admin, id, "귀뚜라미", null)
                .andReturn().getResponse().getContentAsString(), "$.data.savedAt");

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (String body : List.of("밀웜", "슈퍼웜")) {
                Callable<Integer> task = () -> {
                    start.await();
                    return saveGuide(admin, id, body, base).andReturn().getResponse().getStatus();
                };
                results.add(executor.submit(task));
            }
            start.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        clearGuide(admin, id);
    }

    @Test
    void 일반_사용자는_관리자_API를_쓸_수_없다() throws Exception {
        // ID를 고정하면 다른 테스트가 만든 관리자일 수 있어 일반 사용자를 직접 만든다
        User user = userRepository.save(User.builder()
                .provider(Provider.KAKAO).providerId(UUID.randomUUID().toString()).nickname("사육자").build());
        String keeper = "Bearer " + jwtProvider.createAccessToken(user.getId(), Role.KEEPER);

        mockMvc.perform(get("/api/v1/admin/species").header(HttpHeaders.AUTHORIZATION, keeper))
                .andExpect(status().isForbidden());
    }

    private ResultActions saveGuide(String token, Integer id, String body, String baseSavedAt) throws Exception {
        String base = baseSavedAt == null ? "null" : "\"" + baseSavedAt + "\"";
        return mockMvc.perform(put("/api/v1/admin/species/" + id + "/guide").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "sections": [ { "key": "FEED", "body": "%s" } ], "baseSavedAt": %s }
                        """.formatted(body, base)));
    }

    /**
     * 종을 지우기 전에 가이드를 비운다 (species_guides가 종을 참조한다).
     */
    private void clearGuide(String token, Integer id) throws Exception {
        String savedAt = JsonPath.read(mockMvc.perform(get("/api/v1/admin/species/" + id + "/guide")
                .header(HttpHeaders.AUTHORIZATION, token)).andReturn().getResponse().getContentAsString(),
                "$.data.savedAt");
        mockMvc.perform(put("/api/v1/admin/species/" + id + "/guide").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"sections\": [], \"baseSavedAt\": \"" + savedAt + "\" }"))
                .andExpect(status().isOk());
    }

    private Integer createSpecies(String token, String name) throws Exception {
        String body = mockMvc.perform(post("/api/v1/admin/species").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(name)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.hidden").value(false))
                .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.data.id");
        createdIds.add(id.longValue());
        return id;
    }

    private static String createBody(String name) {
        return """
                { "name": "%s", "shape": "GECKO", "feedIntervalDays": 5,
                  "humidityMin": 60, "humidityMax": 80, "defaultHome": "FOREST" }
                """.formatted(name);
    }

    private String adminToken() {
        return AdminTokens.newAdmin(userRepository, jwtProvider);
    }
}

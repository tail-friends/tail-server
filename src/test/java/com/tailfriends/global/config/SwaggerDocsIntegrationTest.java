package com.tailfriends.global.config;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tailfriends.global.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class SwaggerDocsIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 가이드_응답과_관리자_저장_요청의_섹션이_각자의_필드로_문서에_나온다() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.SpeciesGuideResponse.properties.sections.items.$ref")
                        .value("#/components/schemas/SpeciesGuideSection"))
                .andExpect(jsonPath("$.components.schemas.SpeciesGuideSection.properties",
                        allOf(hasKey("key"), hasKey("title"), hasKey("body"), hasKey("updatedAt"))))
                .andExpect(jsonPath("$.components.schemas.AdminSpeciesGuideRequest.properties.sections.items.$ref")
                        .value("#/components/schemas/AdminSpeciesGuideSection"))
                .andExpect(jsonPath("$.components.schemas.AdminSpeciesGuideSection.properties",
                        allOf(hasKey("key"), hasKey("body"), not(hasKey("title")))));
    }
}

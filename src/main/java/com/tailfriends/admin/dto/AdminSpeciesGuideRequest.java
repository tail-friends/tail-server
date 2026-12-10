package com.tailfriends.admin.dto;

import com.tailfriends.species.domain.GuideSection;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * 종의 가이드 전체. 보내지 않은 섹션은 지운다.
 *
 * @param baseSavedAt 고치기 시작할 때 받은 가이드 저장 시각(savedAt). 작성 전이었으면 null.
 *                    지금 저장 시각과 다르면 그 사이 다른 저장이 있었던 것이라 409 GUIDE_CONFLICT
 */
public record AdminSpeciesGuideRequest(
        @NotNull @Size(max = 4) List<@NotNull @Valid Section> sections,
        Instant baseSavedAt
) {

    @Schema(name = "AdminSpeciesGuideSection")
    public record Section(
            @NotNull GuideSection key,
            @NotBlank @Size(max = 2000) String body
    ) {
    }
}

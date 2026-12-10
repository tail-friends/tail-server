package com.tailfriends.admin.service;

import com.tailfriends.admin.dto.AdminSpeciesGuideRequest;
import com.tailfriends.admin.dto.AdminSpeciesGuideResponse;
import com.tailfriends.global.exception.BusinessException;
import com.tailfriends.global.exception.ErrorCode;
import com.tailfriends.global.security.CurrentUser;
import com.tailfriends.species.domain.GuideSection;
import com.tailfriends.species.domain.Species;
import com.tailfriends.species.domain.SpeciesGuide;
import com.tailfriends.species.repository.SpeciesGuideRepository;
import com.tailfriends.species.repository.SpeciesRepository;
import com.tailfriends.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminSpeciesGuideService {

    private final CurrentUser currentUser;
    private final UserRepository userRepository;
    private final SpeciesRepository speciesRepository;
    private final SpeciesGuideRepository speciesGuideRepository;
    private final Clock clock;

    /**
     * 작성 현황(마지막 수정 날짜·운영자)을 담은 가이드. 작성 전이면 sections는 빈 목록이고 작성 현황은 null이다.
     */
    @Transactional(readOnly = true)
    public AdminSpeciesGuideResponse getGuide(Long speciesId) {
        Species species = findSpecies(speciesId);
        return AdminSpeciesGuideResponse.of(species, speciesGuideRepository.findAllBySpeciesId(speciesId));
    }

    /**
     * 보낸 섹션으로 가이드 전체를 바꾼다. 없던 섹션은 만들고, 보내지 않은 섹션은 지운다.
     * 내용이 같은 섹션은 수정 날짜가 바뀌지 않는다. 바뀐 섹션이 하나라도 있으면 가이드의 마지막 수정 시각과
     * 운영자를 지금 요청한 운영자로 바꾼다.
     * <p>
     * 요청의 baseSavedAt이 지금 저장 시각과 다르면 고치기 시작한 뒤 다른 저장이 있었던 것이라 아무것도 바꾸지 않고
     * GUIDE_CONFLICT를 던진다. 종 행을 잠그고 비교하므로 같은 baseSavedAt으로 동시에 온 저장은 하나만 성공한다.
     */
    @Transactional
    public AdminSpeciesGuideResponse saveGuide(Long speciesId, AdminSpeciesGuideRequest request) {
        Long editorId = currentUser.id();
        Species species = speciesRepository.findByIdForUpdate(speciesId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SPECIES_NOT_FOUND));
        if (!Objects.equals(request.baseSavedAt(), species.getGuideUpdatedAt())) {
            throw new BusinessException(ErrorCode.GUIDE_CONFLICT);
        }

        Map<GuideSection, String> bodies = new EnumMap<>(GuideSection.class);
        for (AdminSpeciesGuideRequest.Section section : request.sections()) {
            if (bodies.put(section.key(), section.body()) != null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "같은 섹션을 두 번 보낼 수 없어요");
            }
        }

        boolean changed = false;
        List<SpeciesGuide> saved = new ArrayList<>();
        for (SpeciesGuide guide : speciesGuideRepository.findAllBySpeciesId(speciesId)) {
            String body = bodies.remove(guide.getSection());
            if (body == null) {
                speciesGuideRepository.delete(guide);
                changed = true;
            } else {
                changed |= !body.equals(guide.getBody());
                guide.changeBody(body);
                saved.add(guide);
            }
        }
        changed |= !bodies.isEmpty();
        bodies.forEach((section, body) ->
                saved.add(speciesGuideRepository.save(SpeciesGuide.of(species, section, body))));

        if (changed) {
            species.markGuideUpdated(userRepository.getReferenceById(editorId), now());
        }
        // 수정 날짜는 flush 때 채워지므로 응답을 만들기 전에 반영한다.
        speciesGuideRepository.flush();
        return AdminSpeciesGuideResponse.of(species, saved);
    }

    /**
     * DB(timestamptz)는 마이크로초까지 저장한다. 응답의 savedAt을 다시 조회한 값과 같게 하려고 미리 자른다.
     * 자르지 않으면 클라이언트가 응답의 savedAt으로 바로 다시 저장할 때 DB 값과 달라 잘못된 409가 난다.
     */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private Species findSpecies(Long speciesId) {
        return speciesRepository.findById(speciesId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SPECIES_NOT_FOUND));
    }
}

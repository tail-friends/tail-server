package com.tailfriends.animal.dto;

import com.tailfriends.animal.domain.Animal;
import com.tailfriends.animal.domain.FeedSchedule;

/**
 * 개체 목록의 한 줄. alertCount는 열린(OPEN) 건강 경고 수. thumbnailUrl, latestWeight는 사진·체중 계산이 생기면 추가한다.
 * speciesId는 종 목록의 종 ID로 사육 가이드 조회에 쓴다. 직접 입력한 종이면 null이고 species(이름)만 있다.
 */
public record AnimalSummaryResponse(
        Long id,
        String name,
        String species,
        Long speciesId,
        String morph,
        FeedResponse feed,
        long alertCount
) {

    public static AnimalSummaryResponse of(Animal animal, FeedSchedule feed, long alertCount) {
        return new AnimalSummaryResponse(animal.getId(), animal.getName(), animal.getSpeciesName(),
                animal.getSpeciesId(), animal.getMorph(),
                FeedResponse.from(feed), alertCount);
    }
}

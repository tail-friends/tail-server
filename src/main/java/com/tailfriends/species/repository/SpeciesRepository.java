package com.tailfriends.species.repository;

import com.tailfriends.species.domain.Species;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpeciesRepository extends JpaRepository<Species, Long> {

    List<Species> findAllByHiddenFalseOrderByDisplayOrderAscNameAsc();

    /**
     * 관리용 종 목록. 가이드를 마지막으로 바꾼 운영자를 함께 읽는다.
     */
    @Query("""
            select s from Species s left join fetch s.guideUpdatedBy
            order by s.displayOrder, s.name
            """)
    List<Species> findAllWithGuideEditor();

    /**
     * 종 행을 잠근다. 같은 종의 가이드 저장이 동시에 오면 차례로 처리해서, 같은 저장 시각을 보고 고친 저장 중
     * 하나만 성공하게 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Species s where s.id = :id")
    Optional<Species> findByIdForUpdate(@Param("id") Long id);

    Optional<Species> findByName(String name);

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);
}

package com.example.cau_likelion_spring.recruitment.repository;

import com.example.cau_likelion_spring.recruitment.domain.Round;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RoundRepository extends JpaRepository<Round, Long> {

    /** 현재 회차 = 가장 최근에 만든 회차 */
    Optional<Round> findTopByOrderByIdDesc();

    /**
     * 모집공고가 등록된(서류접수 시작일이 있는) 회차 중 가장 최근에 만든 회차.
     * 새 기수 회차는 일정 없이 만들어지므로, 그 공고가 등록되기 전까지는 이전 기수 회차가 나온다.
     */
    Optional<Round> findTopByApplyPeriod_StartAtIsNotNullOrderByIdDesc();

    /** 전체 회차 (최근에 만든 회차 먼저) */
    List<Round> findAllByOrderByIdDesc();

    /**
     * 회차를 기수와 함께 조회한다.
     * 모집공고 수정은 FAQ를 지울 때 영속성 컨텍스트를 비우므로(deleteAllByRound), 응답에 쓰는 기수를 미리 불러둔다.
     */
    @EntityGraph(attributePaths = "generation")
    Optional<Round> findWithGenerationById(Long id);

    /** 결과 확인 종료일이 정해진 회차 (지원자 데이터 파기 대상 후보, 오래된 회차 먼저) */
    List<Round> findAllByResultPublication_ResultCheckEndAtIsNotNullOrderByIdAsc();

    /**
     * 회차 행에 쓰기 락을 걸고 조회한다 (SELECT ... FOR UPDATE).
     * 통계 스냅샷을 회차당 한 번만 만들기 위해, 동시에 들어온 요청을 줄 세우는 데 쓴다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Round r WHERE r.id = :id")
    Optional<Round> findByIdForUpdate(@Param("id") Long id);
}

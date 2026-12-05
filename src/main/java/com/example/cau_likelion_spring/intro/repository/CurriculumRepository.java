package com.example.cau_likelion_spring.intro.repository;

import com.example.cau_likelion_spring.intro.domain.Curriculum;
import com.example.cau_likelion_spring.intro.domain.Track;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CurriculumRepository extends JpaRepository<Curriculum, Long> {

    /** 트랙의 커리큘럼을 한 번의 DELETE 쿼리로 모두 삭제 (트랙 삭제 전에 호출) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM Curriculum c WHERE c.track = :track")
    int deleteAllByTrack(@Param("track") Track track);
}

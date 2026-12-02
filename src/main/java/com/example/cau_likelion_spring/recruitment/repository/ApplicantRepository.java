package com.example.cau_likelion_spring.recruitment.repository;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ApplicantRepository extends JpaRepository<Applicant, Long> {

    /** 해당 회차에 이 이메일로 가입한 계정 (회차마다 이메일당 1개) */
    Optional<Applicant> findByRoundAndEmail(Round round, String email);

    /** 해당 회차에 가입한 지원자 전체 (가입 순) */
    List<Applicant> findAllByRoundOrderByIdAsc(Round round);

    /** 지원자 계정이 하나라도 남아 있는 회차 id (회차 목록의 데이터 보관 여부 표시용) */
    @Query("select distinct a.round.id from Applicant a where a.round is not null")
    Set<Long> findRoundIdsWithApplicants();
}

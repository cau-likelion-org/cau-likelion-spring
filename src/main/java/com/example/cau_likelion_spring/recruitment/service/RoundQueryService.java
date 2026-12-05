package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.dto.RoundSummaryResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoundQueryService {

    private final RoundRepository roundRepository;
    private final ApplicantRepository applicantRepository;

    /**
     * 전체 회차를 최근에 만든 회차 먼저 조회한다. 회차가 없으면 빈 목록이다.
     * 파기된 회차도 대시보드(통계 스냅샷)에서는 봐야 하므로 거르지 않고, 지원자 데이터가 남았는지만 함께 알려준다.
     */
    public List<RoundSummaryResponse> getRounds() {
        Set<Long> roundIdsWithApplicants = applicantRepository.findRoundIdsWithApplicants();
        return roundRepository.findAllByOrderByIdDesc().stream()
                .map(round -> RoundSummaryResponse.of(round, roundIdsWithApplicants.contains(round.getId())))
                .toList();
    }
}

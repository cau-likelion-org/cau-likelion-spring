package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 보관 기간이 지난 지원자 데이터 파기 (7.7.5). 스케줄러(ApplicantDataPurgeScheduler)가 회차마다 호출한다.
 *
 * | 대상     | 기준                                         | 파기 시점                                  |
 * | 미제출자 | 계정만 있고 지원서 없음                        | 결과 확인 종료일 + 3개월 경과               |
 * | 불합격자 | 지원서는 있지만 면접 결과가 PASS가 아님 (FAIL·HOLD·미입력) | 결과 확인 종료일 + 3개월 경과 |
 * | 합격자   | 면접 결과 PASS                                | 회차 기수의 활동 연도 12월 31일 경과        |
 *
 * 파기 내용: 지원서·첨부 파일·결과·지원자 계정 (+ 2단계 답변, 고른 면접 가능 시간). ApplicantDataEraser가 지운다.
 *
 * 통계 보관: 원본을 지우기 전에 같은 트랜잭션에서 StatsSnapshotService.createSnapshotIfAbsent를 먼저 호출한다.
 * - 스냅샷이 없으면 아직 아무것도 지워지지 않은 원본으로 이때 만들고, 있으면 아무것도 안 한다.
 * - 같은 트랜잭션이라 스냅샷 생성이 실패하면 삭제도 함께 롤백된다 (통계 없이 원본만 사라지지 않음).
 * - 회차의 첫 파기(불합격자·미제출자) 직전에 전체 인원으로 찍히고, 나중의 합격자 파기 때는 이미 있어서 그대로 둔다.
 */
@Service
@RequiredArgsConstructor
public class ApplicantDataPurgeService {

    private final RoundRepository roundRepository;
    private final ApplicantRepository applicantRepository;
    private final ResultRepository resultRepository;
    private final StatsSnapshotService statsSnapshotService;
    private final ApplicantDataEraser applicantDataEraser;

    /** 파기 후보 회차 id (결과 확인 종료일이 정해진 회차, 오래된 회차 먼저) */
    @Transactional(readOnly = true)
    public List<Long> findCandidateRoundIds() {
        return roundRepository.findAllByResultPublication_ResultCheckEndAtIsNotNullOrderByIdAsc().stream()
                .map(Round::getId)
                .toList();
    }

    /**
     * 회차 하나에서 보관 기간이 지난 지원자를 파기한다 (회차 하나 = 트랜잭션 하나).
     * 파기할 지원자가 없으면 스냅샷도 만들지 않고 끝낸다.
     */
    @Transactional
    public PurgeResult purgeRound(Long roundId, LocalDateTime now) {
        Round round = roundRepository.findById(roundId).orElse(null);
        if (round == null) {
            return PurgeResult.NONE;
        }
        boolean nonPassedExpired = round.isNonPassedRetentionExpired(now);
        boolean passedExpired = round.isPassedRetentionExpired(now);
        if (!nonPassedExpired && !passedExpired) {
            return PurgeResult.NONE;
        }

        Set<Long> passedApplicantIds = new HashSet<>(
                resultRepository.findApplicantIdsByFinalResult(round, ApplicationResult.PASS));
        List<Applicant> passed = List.of();
        List<Applicant> nonPassed = List.of();
        List<Applicant> applicants = applicantRepository.findAllByRoundOrderByIdAsc(round);
        if (passedExpired) {
            passed = applicants.stream().filter(applicant -> passedApplicantIds.contains(applicant.getId())).toList();
        }
        if (nonPassedExpired) {
            nonPassed = applicants.stream().filter(applicant -> !passedApplicantIds.contains(applicant.getId())).toList();
        }
        if (passed.isEmpty() && nonPassed.isEmpty()) {
            return PurgeResult.NONE;
        }

        // 반드시 원본 삭제 전, 같은 트랜잭션에서 (스냅샷이 없으면 지금 원본으로 만들고, 있으면 아무것도 안 함)
        statsSnapshotService.createSnapshotIfAbsent(round);

        List<Applicant> targets = new ArrayList<>(passed);
        targets.addAll(nonPassed);
        applicantDataEraser.erase(targets);
        return new PurgeResult(passed.size(), nonPassed.size());
    }

    /** 회차 하나의 파기 인원 (로그용, 개인 정보 없음) */
    public record PurgeResult(int passedCount, int nonPassedCount) {

        public static final PurgeResult NONE = new PurgeResult(0, 0);

        public int total() {
            return passedCount + nonPassedCount;
        }
    }
}

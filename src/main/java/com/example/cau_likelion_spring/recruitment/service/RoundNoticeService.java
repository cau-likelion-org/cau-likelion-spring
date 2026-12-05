package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.FAQ;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.RoundNoticeRequest;
import com.example.cau_likelion_spring.recruitment.dto.RoundNoticeResponse;
import com.example.cau_likelion_spring.recruitment.repository.RoundFaqRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 모집공고 관리 (일정 + FAQ).
 * 회차와 공고가 1:1이라 공고 = Round. 회차는 새 기수가 생성될 때 일정 없이 만들어지고(RoundService),
 * 공고를 등록하면 현재 회차(가장 최근에 만든 회차, CurrentRoundFinder 참고)에 일정과 FAQ가 채워진다.
 *
 * 관리자 화면에서 일정과 FAQ 목록을 한 번에 저장하므로 한 트랜잭션에서 함께 처리한다
 * (하나라도 실패하면 전부 롤백 → FAQ 없는 공고가 생기지 않음).
 * FAQ는 저장할 때마다 회차의 기존 FAQ를 모두 지우고 요청 순서대로 새로 만든다
 * (FAQ를 참조하는 다른 엔티티가 없어 id가 바뀌어도 영향 없음).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoundNoticeService {

    private final RoundRepository roundRepository;
    private final RoundFaqRepository roundFaqRepository;
    private final CurrentRoundFinder currentRoundFinder;

    /**
     * 현재 회차(기수 생성 때 만들어진 회차)에 모집공고 일정과 FAQ를 처음 저장한다.
     * 이미 등록된 회차면 409 (수정은 PUT).
     */
    @Transactional
    public RoundNoticeResponse createNotice(RoundNoticeRequest request) {
        validateSchedule(request);

        Round round = currentRoundFinder.find();
        if (round.isNoticeRegistered()) {
            throw new CustomException(ErrorCode.RECRUITMENT_NOTICE_ALREADY_EXISTS,
                    "현재 회차에 이미 모집공고가 등록되어 있습니다. 수정은 PUT을 사용하세요. roundId=" + round.getId());
        }

        round.updateNoticeSchedule(request.startDate(), request.deadLine(),
                request.documentResultDate(), request.interviewStartDate(), request.interviewDeadLine(),
                request.finalResultAnnounceDate(), request.otDate()); // 영속 상태라 더티 체킹으로 반영
        updateVisibility(round, request);

        List<FAQ> faqs = saveFaqs(round, request.faqs());
        return RoundNoticeResponse.of(round, faqs, true);
    }

    /** 현재 회차의 모집공고 (백오피스 공고 등록·편집용, 새 기수 공고 등록 전이면 일정이 비어 있음) */
    public RoundNoticeResponse getCurrentNotice() {
        Round round = currentRoundFinder.find();
        return RoundNoticeResponse.of(round, roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round), true);
    }

    /**
     * 공고가 등록된 가장 최근 회차의 모집공고 (지원하기 페이지용).
     * 새 기수 회차는 일정 없이 만들어지므로, 그 공고가 등록되기 전까지는 이전 기수 공고를 current=false로 내려준다
     * (빈 일정 대신 이전 기수 정보를 보여주기 위함, 모집 상태는 '모집 전'으로 처리).
     * 공고가 한 번도 등록되지 않았으면 404.
     */
    public RoundNoticeResponse getLatestNotice() {
        Round round = roundRepository.findTopByStartDateIsNotNullOrderByIdDesc()
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_ROUND_NOT_FOUND,
                        "등록된 모집공고가 없습니다."));
        return RoundNoticeResponse.of(round, roundFaqRepository.findAllByRoundOrderByDisplayOrderAsc(round),
                isCurrentRound(round));
    }

    @Transactional
    public RoundNoticeResponse updateNotice(Long roundId, RoundNoticeRequest request) {
        validateSchedule(request);

        // 아래 deleteAllByRound가 영속성 컨텍스트를 비우므로, 응답에 쓰는 기수를 함께 불러둔다 (지연 로딩 실패 방지)
        Round round = roundRepository.findWithGenerationById(roundId)
                .orElseThrow(() -> new CustomException(ErrorCode.RECRUITMENT_ROUND_NOT_FOUND,
                        "존재하지 않는 모집 회차입니다. roundId=" + roundId));

        round.updateNoticeSchedule(request.startDate(), request.deadLine(),
                request.documentResultDate(), request.interviewStartDate(), request.interviewDeadLine(),
                request.finalResultAnnounceDate(), request.otDate());
        updateVisibility(round, request);

        // deleteAllByRound가 flush + clear하므로, 위 일정 변경이 먼저 반영된 뒤 FAQ를 교체한다
        roundFaqRepository.deleteAllByRound(round);
        List<FAQ> faqs = saveFaqs(round, request.faqs());

        return RoundNoticeResponse.of(round, faqs, isCurrentRound(round));
    }

    /** 현재 회차(가장 최근에 만든 회차)인지 */
    private boolean isCurrentRound(Round round) {
        return round.getId().equals(currentRoundFinder.find().getId());
    }

    /** 요청 순서대로 노출 순서(1부터)를 매겨 저장한다 */
    private List<FAQ> saveFaqs(Round round, List<RoundNoticeRequest.FaqItem> items) {
        List<FAQ> faqs = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            RoundNoticeRequest.FaqItem item = items.get(i);
            faqs.add(FAQ.builder()
                    .round(round)
                    .question(item.question())
                    .answer(item.answer())
                    .displayOrder(i + 1)
                    .build());
        }
        return roundFaqRepository.saveAll(faqs);
    }

    private void updateVisibility(Round round, RoundNoticeRequest request) {
        round.updateNoticeVisibility(request.documentResultVisible(), request.interviewVisible(),
                request.finalResultVisible(), request.otVisible());
    }

    /**
     * 노출이 켜진 항목은 날짜가 있어야 하고, 입력된 날짜끼리는
     * 서류접수 시작 < 서류접수 마감 < 서류 결과발표 < 면접 시작 < 면접 종료 < 최종 결과발표 < OT 순서여야 한다.
     * 꺼진 항목은 날짜가 없어도 되고, 날짜를 넣었다면 그 날짜도 순서 검사에 포함한다.
     */
    private void validateSchedule(RoundNoticeRequest request) {
        requireWhenVisible(request.documentResultVisible(), "서류 결과발표", request.documentResultDate());
        requireWhenVisible(request.interviewVisible(), "면접 시작", request.interviewStartDate());
        requireWhenVisible(request.interviewVisible(), "면접 종료", request.interviewDeadLine());
        requireWhenVisible(request.finalResultVisible(), "최종 결과발표", request.finalResultAnnounceDate());
        requireWhenVisible(request.otVisible(), "OT", request.otDate());

        List<ScheduleItem> entered = Stream.of(
                        new ScheduleItem("서류접수 시작", request.startDate()),
                        new ScheduleItem("서류접수 마감", request.deadLine()),
                        new ScheduleItem("서류 결과발표", request.documentResultDate()),
                        new ScheduleItem("면접 시작", request.interviewStartDate()),
                        new ScheduleItem("면접 종료", request.interviewDeadLine()),
                        new ScheduleItem("최종 결과발표", request.finalResultAnnounceDate()),
                        new ScheduleItem("OT", request.otDate()))
                .filter(item -> item.at() != null)
                .toList();
        for (int i = 1; i < entered.size(); i++) {
            ScheduleItem previous = entered.get(i - 1);
            ScheduleItem current = entered.get(i);
            if (!previous.at().isBefore(current.at())) {
                throw new CustomException(ErrorCode.RECRUITMENT_INVALID_ROUND_SCHEDULE,
                        current.label() + " 일시는 " + previous.label() + " 일시 이후여야 합니다.");
            }
        }
    }

    private void requireWhenVisible(boolean visible, String label, LocalDateTime at) {
        if (visible && at == null) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_ROUND_SCHEDULE,
                    label + " 일정을 노출하려면 " + label + " 일시를 입력해야 합니다.");
        }
    }

    /** 순서 검사용 일정 항목 (이름, 일시) */
    private record ScheduleItem(String label, LocalDateTime at) {
    }
}

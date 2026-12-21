package com.example.cau_likelion_spring.notification.service;

import com.example.cau_likelion_spring.notification.domain.RecruitmentSubscriber;
import com.example.cau_likelion_spring.notification.dto.AvailablePartResponse;
import com.example.cau_likelion_spring.notification.dto.RecruitmentSubscribeRequest;
import com.example.cau_likelion_spring.notification.dto.RecruitmentSubscriberResponse;
import com.example.cau_likelion_spring.global.dto.PageResponse;
import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.notification.repository.RecruitmentSubscriberRepository;
import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.Part;
import com.example.cau_likelion_spring.organization.repository.GenerationRepository;
import com.example.cau_likelion_spring.organization.repository.PartRepository;
import com.example.cau_likelion_spring.recruitment.repository.RoundRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecruitmentSubscriberService {

    private final RecruitmentSubscriberRepository recruitmentSubscriberRepository;
    private final GenerationRepository generationRepository;
    private final PartRepository partRepository;
    private final RoundRepository roundRepository;

    @Transactional
    public RecruitmentSubscriberResponse subscribe(RecruitmentSubscribeRequest request) {
        List<Part> interestParts = findPartsOrThrow(request.interestPartIds());

        RecruitmentSubscriber subscriber = recruitmentSubscriberRepository.save(
                RecruitmentSubscriber.builder()
                        .email(request.email())
                        .name(request.name())
                        .interestParts(interestParts)
                        .build());

        return RecruitmentSubscriberResponse.of(subscriber);
    }

    /**
     * interestPartName으로 필터링한다 (id 아님). Part는 기수마다 새로 생성되는 row라 12기 "Backend"와
     * 13기 "Backend"는 id가 다른데, "백엔드 지원자 전체"를 보고 싶은 게 실제 니즈라 이름 기준으로 묶는다.
     */
    public PageResponse<RecruitmentSubscriberResponse> getAll(String interestPartName, Pageable pageable) {
        Page<RecruitmentSubscriber> subscribers = (interestPartName != null)
                ? recruitmentSubscriberRepository.findAllByInterestParts_NameOrderByRegisteredAtDesc(interestPartName, pageable)
                : recruitmentSubscriberRepository.findAll(PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "registeredAt")));

        return PageResponse.from(subscribers, RecruitmentSubscriberResponse::of);
    }

    /**
     * 신청 폼에 노출할 관심 파트 목록. 가장 최근 기수(number 최댓값)의 파트를 기준으로 삼는다.
     * (모집 알림은 다음 기수가 생성되기 전에 미리 받기 때문에, 다음 기수가 아닌 직전 기수의 파트를 기준으로 함)
     */
    public List<AvailablePartResponse> getAvailableParts() {
        Generation latestGeneration = generationRepository.findTopByOrderByNumberDesc()
                .orElseThrow(() -> new CustomException(ErrorCode.GENERATION_NOT_FOUND, "등록된 기수가 없습니다."));

        return partRepository.findAllByGeneration_Id(latestGeneration.getId()).stream()
                .map(AvailablePartResponse::of)
                .toList();
    }

    /**
     * 필터 드롭다운용. available-parts(신청 폼용, 최신 기수 고정 목록)와 달리, 실제 신청자들이 지금 고른
     * 관심 파트 이름만 뽑는다. 신청자 명단이 바뀌면 결과도 그때그때 달라진다.
     */
    public List<String> getInterestPartNames() {
        return recruitmentSubscriberRepository.findDistinctInterestPartNames();
    }

    private List<Part> findPartsOrThrow(List<Long> partIds) {
        Set<Long> uniqueIds = new LinkedHashSet<>(partIds);
        List<Part> parts = partRepository.findAllById(uniqueIds);

        if (parts.size() != uniqueIds.size()) {
            Set<Long> foundIds = parts.stream().map(Part::getId).collect(Collectors.toSet());
            List<Long> missingIds = uniqueIds.stream().filter(id -> !foundIds.contains(id)).toList();
            throw new CustomException(ErrorCode.PART_NOT_FOUND, "존재하지 않는 파트입니다. interestPartIds=" + missingIds);
        }

        return parts;
    }

    /**
     * 현재 회차 모집공고의 최종 결과 발표 예정 일시(notice_final_result_at)가 지나면 그 전에 신청한 구독자를 삭제한다.
     * 매일 04:00(KST)에 확인한다. 발표일 이후에 신청한 사람은 다음 모집 알림 대상이라 남긴다.
     * 발표일이 비어 있으면(모집공고 등록 전) 아무것도 지우지 않는다. 이미 지운 뒤 다시 돌아도 지울 대상이 없어 결과가 같다.
     * 기존 EmailSentLog는 남고 subscriber_id만 null로 바뀜 (EmailSentLog.subscriber에 ON DELETE SET NULL 설정됨).
     */
    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    @Transactional
    public void resetAfterFinalResult() {
        resetAfterFinalResult(LocalDateTime.now());
    }

    @Transactional
    public int resetAfterFinalResult(LocalDateTime now) {
        LocalDateTime finalResultAt = roundRepository.findTopByOrderByIdDesc()
                .map(round -> round.getNoticeSchedule().getFinalResultAt())
                .orElse(null);
        if (finalResultAt == null || now.isBefore(finalResultAt)) {
            return 0;
        }
        int deleted = recruitmentSubscriberRepository.deleteAllRegisteredBefore(finalResultAt);
        if (deleted > 0) {
            log.info("모집 알림 구독자 초기화 완료 (최종 결과 발표일 {} 이전 신청자). 삭제된 구독자 수: {}", finalResultAt, deleted);
        }
        return deleted;
    }
}

package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.InterviewTime;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimeSettingRequest;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimeSettingResponse;
import com.example.cau_likelion_spring.recruitment.dto.InterviewTimesByDateResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewTimeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 면접 가능 시간 설정 (운영자용, 7.6.3).
 * 운영자가 면접 가능 기간·하루 시간 범위·선택 단위를 정하면, 기간의 날짜마다 단위 칸(InterviewTime)을 만든다.
 * 앞 시간대부터 단위만큼 자르고, 끝에 단위보다 짧게 남는 시간도 그대로 마지막 칸으로 만든다.
 * 예) 10:00~18:00, 2시간 → 10-12, 12-14, 14-16, 16-18 / 3시간 → 10-13, 13-16, 16-18
 * 지원자는 이 칸을 면접 가능 시간 조회 API(InterviewTimeService)로 받아 가능한 칸을 골라 제출한다.
 *
 * 저장할 때마다 회차의 기존 칸을 모두 지우고 다시 만든다. 그래서 지원자가 칸을 고를 수 있게 된 뒤
 * (서류 접수 시작 후 또는 이미 고른 지원자가 있으면)에는 수정을 막는다 (문항 수정 잠금과 같은 기준).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InterviewTimeSettingService {

    /** 한 번에 만들 수 있는 최대 기간 (실수로 몇 년치 칸이 생기는 것 방지) */
    private static final int MAX_PERIOD_DAYS = 31;

    private final InterviewTimeRepository interviewTimeRepository;
    private final ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    private final CurrentRoundFinder currentRoundFinder;

    /** 현재 회차의 설정값과 저장된 칸 (설정 전이면 설정값 null, 칸 빈 배열) */
    public InterviewTimeSettingResponse getSetting() {
        Round round = currentRoundFinder.find();
        return buildSavedResponse(round);
    }

    /** 설정값으로 만들어질 격자를 계산만 한다 (저장하지 않음) */
    public InterviewTimeSettingResponse preview(InterviewTimeSettingRequest request) {
        Round round = currentRoundFinder.find();
        List<LocalDateTime> slots = generateSlots(request);

        Map<LocalDate, List<LocalTime>> startTimesByDate = slots.stream()
                .collect(Collectors.groupingBy(LocalDateTime::toLocalDate, LinkedHashMap::new,
                        Collectors.mapping(LocalDateTime::toLocalTime, Collectors.toList())));

        return InterviewTimeSettingResponse.builder()
                .startDate(request.startDate())
                .endDate(request.endDate())
                .dailyStartTime(request.dailyStartTime())
                .dailyEndTime(request.dailyEndTime())
                .slotHours(request.slotHours())
                .editable(isEditable(round))
                .slots(startTimesByDate.entrySet().stream()
                        .map(entry -> InterviewTimesByDateResponse.ofPreview(
                                entry.getKey(), entry.getValue(), request.slotHours(), request.dailyEndTime()))
                        .toList())
                .build();
    }

    /** 설정을 저장하고 칸을 새로 만든다 (기존 칸은 모두 삭제) */
    @Transactional
    public InterviewTimeSettingResponse saveSetting(InterviewTimeSettingRequest request) {
        Round round = currentRoundFinder.find();
        validateEditable(round);
        List<LocalDateTime> slots = generateSlots(request);

        round.updateInterviewTimeSetting(request.startDate(), request.endDate(),
                request.dailyStartTime(), request.dailyEndTime(), request.slotHours());
        // deleteAllByRound가 flush + clear하므로, 위 설정 변경이 먼저 반영된 뒤 칸을 교체한다
        interviewTimeRepository.deleteAllByRound(round);
        interviewTimeRepository.saveAll(slots.stream()
                .map(slot -> InterviewTime.builder()
                        .round(round)
                        .interviewDate(slot)
                        .build())
                .toList());

        return buildSavedResponse(round);
    }

    /**
     * 기간의 매일 시작 시각부터 단위 간격으로 칸 시작 일시를 만든다.
     * 앞에서부터 자르고, 끝에 단위보다 짧게 남는 시간도 마지막 칸으로 만든다 (10~18시, 3시간 → 10-13, 13-16, 16-18).
     * 칸의 끝 시각은 저장하지 않고 응답에서 min(시작 + 단위, 하루 종료 시각)으로 계산한다.
     */
    private List<LocalDateTime> generateSlots(InterviewTimeSettingRequest request) {
        if (request.endDate().isBefore(request.startDate())) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_INTERVIEW_TIME_SETTING,
                    "면접 가능 종료일은 시작일과 같거나 이후여야 합니다.");
        }
        if (ChronoUnit.DAYS.between(request.startDate(), request.endDate()) + 1 > MAX_PERIOD_DAYS) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_INTERVIEW_TIME_SETTING,
                    "면접 가능 기간은 최대 " + MAX_PERIOD_DAYS + "일까지 설정할 수 있습니다.");
        }
        if (!request.dailyStartTime().isBefore(request.dailyEndTime())) {
            throw new CustomException(ErrorCode.RECRUITMENT_INVALID_INTERVIEW_TIME_SETTING,
                    "면접 가능 종료 시각은 시작 시각 이후여야 합니다.");
        }

        // 하루 안에서만 계산하도록 분 단위로 다룬다 (LocalTime.plusMinutes는 자정을 넘으면 0시로 돌아감)
        int dayStart = request.dailyStartTime().toSecondOfDay() / 60;
        int dayEnd = request.dailyEndTime().toSecondOfDay() / 60;
        int unit = request.slotHours() * 60;

        List<LocalDateTime> slots = new ArrayList<>();
        for (LocalDate date = request.startDate(); !date.isAfter(request.endDate()); date = date.plusDays(1)) {
            for (int minute = dayStart; minute < dayEnd; minute += unit) {
                slots.add(date.atTime(LocalTime.ofSecondOfDay(minute * 60L)));
            }
        }
        return slots;
    }

    private boolean isEditable(Round round) {
        return !round.isApplyStarted(LocalDateTime.now())
                && !applicantInterviewTimeRepository.existsByInterviewTime_Round(round);
    }

    /**
     * 서류 접수가 시작되면 칸을 바꿀 수 없다 (지원자가 옛 칸 id로 제출하게 되므로).
     * 접수 시작 후 일정을 뒤로 미뤄 다시 '시작 전'이 되더라도, 이미 고른 지원자가 있으면 막는다.
     */
    private void validateEditable(Round round) {
        if (round.isApplyStarted(LocalDateTime.now())) {
            throw new CustomException(ErrorCode.RECRUITMENT_INTERVIEW_TIME_LOCKED,
                    "서류 접수가 시작된 후에는 면접 가능 시간을 수정할 수 없습니다. applyStartAt=" + round.getApplyPeriod().getStartAt());
        }
        if (applicantInterviewTimeRepository.existsByInterviewTime_Round(round)) {
            throw new CustomException(ErrorCode.RECRUITMENT_INTERVIEW_TIME_LOCKED,
                    "면접 가능 시간을 고른 지원자가 있어 수정할 수 없습니다. roundId=" + round.getId());
        }
    }

    private InterviewTimeSettingResponse buildSavedResponse(Round round) {
        Map<LocalDate, List<InterviewTime>> timesByDate = interviewTimeRepository
                .findAllByRoundOrderByInterviewDateAsc(round).stream()
                .collect(Collectors.groupingBy(time -> time.getInterviewDate().toLocalDate(),
                        LinkedHashMap::new, Collectors.toList()));

        return InterviewTimeSettingResponse.builder()
                .startDate(round.getInterviewTimeSetting().getStartDate())
                .endDate(round.getInterviewTimeSetting().getEndDate())
                .dailyStartTime(round.getInterviewTimeSetting().getDailyStartTime())
                .dailyEndTime(round.getInterviewTimeSetting().getDailyEndTime())
                .slotHours(round.getInterviewTimeSetting().getSlotHours())
                .editable(isEditable(round))
                .slots(timesByDate.entrySet().stream()
                        .map(entry -> InterviewTimesByDateResponse.of(entry.getKey(), entry.getValue(),
                                round.getInterviewTimeSetting().getSlotHours(), round.getInterviewTimeSetting().getDailyEndTime()))
                        .toList())
                .build();
    }
}

package com.example.cau_likelion_spring.recruitment.dto;

import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 면접 가능 시간 설정 조회·저장·미리보기 응답.
 * 설정 전이면 설정값이 모두 null, slots는 빈 배열이다.
 * 미리보기는 저장하지 않으므로 slots의 id가 null이다.
 */
@Getter
@Builder
public class InterviewTimeSettingResponse {

    private LocalDate ableStartDate;
    private LocalDate ableEndDate;
    private LocalTime ableStartTime;
    private LocalTime ableEndTime;

    /** 선택 단위 (시간, 1~3) */
    private Integer timeUnit;

    /** 지금 수정할 수 있는지 (서류 접수 시작 후이거나 지원자가 시간을 고른 뒤면 false) */
    private boolean editable;

    /** 지원자에게 보일 날짜×시간 격자 */
    private List<InterviewTimesByDateResponse> slots;
}

package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantProfileResponse;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantProfileUpdateRequest;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** ApplicantAdminService 지원자 정보 수정 */
@ExtendWith(MockitoExtension.class)
class ApplicantProfileUpdateTest {

    @Mock
    private ApplicantRepository applicantRepository;

    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @InjectMocks
    private ApplicantAdminService service;

    private Round round;
    private Applicant applicant;

    @BeforeEach
    void setUp() {
        round = Round.builder().build();
        ReflectionTestUtils.setField(round, "id", 1L);
        applicant = Applicant.builder()
                .round(round).name("홍길동").phone("01011112222").email("old@cau.ac.kr").password("encoded")
                .build();
        ReflectionTestUtils.setField(applicant, "id", 7L);
        given(currentRoundFinder.find()).willReturn(round);
    }

    private void givenApplicant() {
        given(applicantRepository.findById(7L)).willReturn(Optional.of(applicant));
    }

    @Test
    void 이름_전화번호_이메일을_바꾸고_이메일은_소문자로_저장한다() {
        givenApplicant();
        given(applicantRepository.findByRoundAndEmail(round, "new@cau.ac.kr")).willReturn(Optional.empty());

        ApplicantProfileResponse response = service.updateApplicantProfile(7L,
                new ApplicantProfileUpdateRequest(" 홍길순 ", "01033334444", " New@CAU.ac.kr "));

        assertThat(response.name()).isEqualTo("홍길순");
        assertThat(response.phone()).isEqualTo("01033334444");
        assertThat(response.email()).isEqualTo("new@cau.ac.kr");
        assertThat(applicant.getEmail()).isEqualTo("new@cau.ac.kr"); // 로그인은 이 값으로 계정을 찾는다
        assertThat(applicant.getPassword()).isEqualTo("encoded");   // 비밀번호는 그대로
        verify(applicantRepository).saveAndFlush(applicant);
    }

    @Test
    void 이메일을_그대로_두면_중복_검사를_하지_않는다() {
        givenApplicant();
        service.updateApplicantProfile(7L, new ApplicantProfileUpdateRequest("홍길순", "01033334444", "OLD@cau.ac.kr"));

        verify(applicantRepository, never()).findByRoundAndEmail(any(), any());
        assertThat(applicant.getName()).isEqualTo("홍길순");
    }

    @Test
    void 같은_회차의_다른_지원자가_쓰는_이메일이면_409() {
        givenApplicant();
        Applicant other = Applicant.builder().round(round).email("taken@cau.ac.kr").build();
        given(applicantRepository.findByRoundAndEmail(round, "taken@cau.ac.kr")).willReturn(Optional.of(other));

        assertThatThrownBy(() -> service.updateApplicantProfile(7L,
                new ApplicantProfileUpdateRequest("홍길동", "01011112222", "taken@cau.ac.kr")))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_DUPLICATE_APPLICANT_EMAIL);
        assertThat(applicant.getEmail()).isEqualTo("old@cau.ac.kr");
    }

    @Test
    void 동시에_같은_이메일이_저장돼_유니크에_걸리면_409() {
        givenApplicant();
        given(applicantRepository.findByRoundAndEmail(round, "race@cau.ac.kr")).willReturn(Optional.empty());
        given(applicantRepository.saveAndFlush(applicant)).willThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.updateApplicantProfile(7L,
                new ApplicantProfileUpdateRequest("홍길동", "01011112222", "race@cau.ac.kr")))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_DUPLICATE_APPLICANT_EMAIL);
    }

    @Test
    void 다른_회차_지원자면_404() {
        Round otherRound = Round.builder().build();
        ReflectionTestUtils.setField(otherRound, "id", 2L);
        Applicant other = Applicant.builder().round(otherRound).build();
        given(applicantRepository.findById(8L)).willReturn(Optional.of(other));

        assertThatThrownBy(() -> service.updateApplicantProfile(8L,
                new ApplicantProfileUpdateRequest("홍길동", "01011112222", "a@cau.ac.kr")))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND);
    }
}

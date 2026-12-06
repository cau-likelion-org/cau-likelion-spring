package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.global.jwt.JwtTokenProvider;
import com.example.cau_likelion_spring.global.jwt.JwtValidationType;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Round;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantLoginRequest;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantPasswordResetRequest;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantSignupRequest;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantStatusRequest;
import com.example.cau_likelion_spring.recruitment.dto.ApplicantStatusResponse;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ApplicantServiceTest {

    private static final String EMAIL = "applicant@cau.ac.kr";
    private static final String TOKEN = "verification-token";

    @Mock
    private ApplicantRepository applicantRepository;

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private CurrentRoundFinder currentRoundFinder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private ApplicantService applicantService;

    @Test
    void 접수_기간에_인증된_이메일로_가입하면_현재_회차의_계정을_만들고_지원자_토큰을_발급한다() {
        givenVerificationToken("SIGNUP", EMAIL);
        Round round = openRound();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findByRoundAndEmail(round, EMAIL)).willReturn(Optional.empty());
        given(passwordEncoder.encode("password1!")).willReturn("encoded");
        given(applicantRepository.saveAndFlush(any(Applicant.class))).willAnswer(invocation -> {
            Applicant saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 7L);
            return saved;
        });
        given(jwtTokenProvider.createApplicantToken(7L)).willReturn("applicant-token");

        String accessToken = applicantService.signup(signupRequest("Applicant@CAU.ac.kr")).getAccessToken();

        ArgumentCaptor<Applicant> saved = ArgumentCaptor.forClass(Applicant.class);
        verify(applicantRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getRound()).isSameAs(round);
        assertThat(saved.getValue().getEmail()).isEqualTo(EMAIL);
        assertThat(saved.getValue().getPassword()).isEqualTo("encoded");
        assertThat(saved.getValue().getFormEnteredAt()).isNotNull();
        assertThat(accessToken).isEqualTo("applicant-token");
    }

    @Test
    void 인증_완료_토큰의_이메일이_요청과_다르면_거절한다() {
        givenVerificationToken("SIGNUP", "other@cau.ac.kr");

        assertSignupFails(ErrorCode.RECRUITMENT_INVALID_VERIFICATION_TOKEN);
    }

    @Test
    void 비밀번호_재설정_용도의_인증_완료_토큰으로는_가입할_수_없다() {
        givenVerificationToken("PASSWORD_RESET", EMAIL);

        assertSignupFails(ErrorCode.RECRUITMENT_INVALID_VERIFICATION_TOKEN);
    }

    @Test
    void 만료된_인증_완료_토큰이면_거절한다() {
        given(jwtTokenProvider.validateToken(TOKEN)).willReturn(JwtValidationType.EXPIRED_JWT_TOKEN);

        assertSignupFails(ErrorCode.RECRUITMENT_INVALID_VERIFICATION_TOKEN);
    }

    @Test
    void 접수_마감_후에는_가입할_수_없다() {
        givenVerificationToken("SIGNUP", EMAIL);
        LocalDateTime now = LocalDateTime.now();
        given(currentRoundFinder.find()).willReturn(
                Round.builder().applyStartAt(now.minusDays(7)).applyEndAt(now.minusMinutes(1)).build());

        assertSignupFails(ErrorCode.RECRUITMENT_NOT_IN_APPLY_PERIOD);
    }

    @Test
    void 이번_회차에_미제출_계정이_있는_이메일이면_작성_중으로_거절한다() {
        givenVerificationToken("SIGNUP", EMAIL);
        Round round = openRound();
        Applicant existing = Applicant.builder().round(round).email(EMAIL).build();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findByRoundAndEmail(round, EMAIL)).willReturn(Optional.of(existing));
        given(applicationRepository.existsByApplicantAndRoundPart_Round(existing, round)).willReturn(false);

        assertSignupFails(ErrorCode.RECRUITMENT_APPLICATION_IN_PROGRESS);
    }

    @Test
    void 이번_회차에_제출_이력이_있는_이메일이면_지원_내역_있음으로_거절한다() {
        givenVerificationToken("SIGNUP", EMAIL);
        Round round = openRound();
        Applicant existing = Applicant.builder().round(round).email(EMAIL).build();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findByRoundAndEmail(round, EMAIL)).willReturn(Optional.of(existing));
        given(applicationRepository.existsByApplicantAndRoundPart_Round(existing, round)).willReturn(true);

        assertSignupFails(ErrorCode.RECRUITMENT_ALREADY_APPLIED);
    }

    @Test
    void 접수_기간에_로그인하면_지원자_토큰을_발급하고_폼_진입_시각을_갱신한다() {
        Round round = openRound();
        LocalDateTime enteredAt = LocalDateTime.now().minusHours(3);
        Applicant applicant = givenApplicant(round, enteredAt);
        given(passwordEncoder.matches("password1!", "encoded")).willReturn(true);
        given(jwtTokenProvider.createApplicantToken(7L)).willReturn("applicant-token");

        String accessToken = applicantService.login(loginRequest("Applicant@CAU.ac.kr", "password1!")).getAccessToken();

        assertThat(accessToken).isEqualTo("applicant-token");
        assertThat(applicant.getFormEnteredAt()).isAfter(enteredAt);
    }

    @Test
    void 접수_마감_후_로그인하면_토큰은_발급하지만_폼_진입_시각은_갱신하지_않는다() {
        LocalDateTime now = LocalDateTime.now();
        Round round = Round.builder().applyStartAt(now.minusDays(7)).applyEndAt(now.minusMinutes(1)).build();
        LocalDateTime enteredAt = now.minusDays(1);
        Applicant applicant = givenApplicant(round, enteredAt);
        given(passwordEncoder.matches("password1!", "encoded")).willReturn(true);
        given(jwtTokenProvider.createApplicantToken(7L)).willReturn("applicant-token");

        String accessToken = applicantService.login(loginRequest(EMAIL, "password1!")).getAccessToken();

        assertThat(accessToken).isEqualTo("applicant-token");
        assertThat(applicant.getFormEnteredAt()).isEqualTo(enteredAt);
    }

    @Test
    void 이번_회차에_없는_이메일로_로그인하면_계정_없음으로_거절한다() {
        Round round = openRound();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findByRoundAndEmail(round, EMAIL)).willReturn(Optional.empty());

        assertLoginFails(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND);
    }

    @Test
    void 비밀번호가_틀리면_로그인_실패로_거절하고_폼_진입_시각을_갱신하지_않는다() {
        LocalDateTime enteredAt = LocalDateTime.now().minusHours(3);
        Applicant applicant = givenApplicant(openRound(), enteredAt);
        given(passwordEncoder.matches("password1!", "encoded")).willReturn(false);

        assertLoginFails(ErrorCode.RECRUITMENT_LOGIN_FAILED);
        assertThat(applicant.getFormEnteredAt()).isEqualTo(enteredAt);
    }

    @Test
    void 재설정_용도로_인증된_이메일의_계정_비밀번호를_암호화해_바꾼다() {
        givenVerificationToken("PASSWORD_RESET", EMAIL);
        given(jwtTokenProvider.getEmail(TOKEN)).willReturn(EMAIL);
        Applicant applicant = givenApplicant(openRound(), LocalDateTime.now());
        given(passwordEncoder.encode("newPassword1!")).willReturn("new-encoded");

        applicantService.resetPassword(passwordResetRequest());

        assertThat(applicant.getPassword()).isEqualTo("new-encoded");
    }

    @Test
    void 계정이_없는_이메일이면_계정_없음으로_거절한다() {
        givenVerificationToken("PASSWORD_RESET", EMAIL);
        given(jwtTokenProvider.getEmail(TOKEN)).willReturn(EMAIL);
        Round round = openRound();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findByRoundAndEmail(round, EMAIL)).willReturn(Optional.empty());

        assertThatThrownBy(() -> applicantService.resetPassword(passwordResetRequest()))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_APPLICANT_NOT_FOUND);
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void 가입_용도의_인증_완료_토큰으로는_비밀번호를_재설정할_수_없다() {
        given(jwtTokenProvider.validateToken(TOKEN)).willReturn(JwtValidationType.VALID_JWT);
        given(jwtTokenProvider.isEmailVerificationToken(TOKEN)).willReturn(true);
        given(jwtTokenProvider.getPurpose(TOKEN)).willReturn("SIGNUP");

        assertPasswordResetFails();
    }

    @Test
    void 만료된_인증_완료_토큰으로는_비밀번호를_재설정할_수_없다() {
        given(jwtTokenProvider.validateToken(TOKEN)).willReturn(JwtValidationType.EXPIRED_JWT_TOKEN);

        assertPasswordResetFails();
    }

    @Test
    void 이번_회차에_계정이_없으면_지원_상태는_NEW() {
        givenVerificationToken("SIGNUP", EMAIL);
        Round round = openRound();
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findByRoundAndEmail(round, EMAIL)).willReturn(Optional.empty());

        assertThat(applicantService.getStatus(statusRequest()).getStatus())
                .isEqualTo(ApplicantStatusResponse.Status.NEW);
    }

    @Test
    void 계정은_있고_제출_전이면_지원_상태는_IN_PROGRESS() {
        givenVerificationToken("SIGNUP", EMAIL);
        Round round = openRound();
        Applicant applicant = givenApplicant(round, LocalDateTime.now());
        given(applicationRepository.existsByApplicantAndRoundPart_Round(applicant, round)).willReturn(false);

        assertThat(applicantService.getStatus(statusRequest()).getStatus())
                .isEqualTo(ApplicantStatusResponse.Status.IN_PROGRESS);
    }

    @Test
    void 제출_이력이_있으면_지원_상태는_APPLIED() {
        givenVerificationToken("SIGNUP", EMAIL);
        Round round = openRound();
        Applicant applicant = givenApplicant(round, LocalDateTime.now());
        given(applicationRepository.existsByApplicantAndRoundPart_Round(applicant, round)).willReturn(true);

        assertThat(applicantService.getStatus(statusRequest()).getStatus())
                .isEqualTo(ApplicantStatusResponse.Status.APPLIED);
    }

    @Test
    void 비밀번호_재설정_용도의_인증_완료_토큰으로는_지원_상태를_조회할_수_없다() {
        givenVerificationToken("PASSWORD_RESET", EMAIL);

        assertThatThrownBy(() -> applicantService.getStatus(statusRequest()))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INVALID_VERIFICATION_TOKEN);
        verify(applicantRepository, never()).findByRoundAndEmail(any(), any());
    }

    private ApplicantStatusRequest statusRequest() {
        ApplicantStatusRequest request = new ApplicantStatusRequest();
        ReflectionTestUtils.setField(request, "verificationToken", TOKEN);
        return request;
    }

    private void assertPasswordResetFails() {
        assertThatThrownBy(() -> applicantService.resetPassword(passwordResetRequest()))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RECRUITMENT_INVALID_VERIFICATION_TOKEN);
        verify(applicantRepository, never()).findByRoundAndEmail(any(), any());
    }

    private ApplicantPasswordResetRequest passwordResetRequest() {
        ApplicantPasswordResetRequest request = new ApplicantPasswordResetRequest();
        ReflectionTestUtils.setField(request, "verificationToken", TOKEN);
        ReflectionTestUtils.setField(request, "newPassword", "newPassword1!");
        return request;
    }

    private Applicant givenApplicant(Round round, LocalDateTime formEnteredAt) {
        Applicant applicant = Applicant.builder()
                .round(round).email(EMAIL).password("encoded").formEnteredAt(formEnteredAt).build();
        ReflectionTestUtils.setField(applicant, "id", 7L);
        given(currentRoundFinder.find()).willReturn(round);
        given(applicantRepository.findByRoundAndEmail(round, EMAIL)).willReturn(Optional.of(applicant));
        return applicant;
    }

    private void assertLoginFails(ErrorCode expected) {
        assertThatThrownBy(() -> applicantService.login(loginRequest(EMAIL, "password1!")))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(expected);
        verify(jwtTokenProvider, never()).createApplicantToken(any());
    }

    private ApplicantLoginRequest loginRequest(String email, String password) {
        ApplicantLoginRequest request = new ApplicantLoginRequest();
        ReflectionTestUtils.setField(request, "email", email);
        ReflectionTestUtils.setField(request, "password", password);
        return request;
    }

    private void givenVerificationToken(String purpose, String email) {
        given(jwtTokenProvider.validateToken(TOKEN)).willReturn(JwtValidationType.VALID_JWT);
        given(jwtTokenProvider.isEmailVerificationToken(TOKEN)).willReturn(true);
        given(jwtTokenProvider.getPurpose(TOKEN)).willReturn(purpose);
        if ("SIGNUP".equals(purpose)) {
            given(jwtTokenProvider.getEmail(TOKEN)).willReturn(email);
        }
    }

    private Round openRound() {
        LocalDateTime now = LocalDateTime.now();
        return Round.builder().applyStartAt(now.minusDays(1)).applyEndAt(now.plusDays(1)).build();
    }

    private void assertSignupFails(ErrorCode expected) {
        assertThatThrownBy(() -> applicantService.signup(signupRequest(EMAIL)))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(expected);
        verify(applicantRepository, never()).saveAndFlush(any());
    }

    private ApplicantSignupRequest signupRequest(String email) {
        ApplicantSignupRequest request = new ApplicantSignupRequest();
        ReflectionTestUtils.setField(request, "name", "김멋사");
        ReflectionTestUtils.setField(request, "phone", "01012345678");
        ReflectionTestUtils.setField(request, "email", email);
        ReflectionTestUtils.setField(request, "password", "password1!");
        ReflectionTestUtils.setField(request, "privacyAgreed", true);
        ReflectionTestUtils.setField(request, "verificationToken", TOKEN);
        return request;
    }
}

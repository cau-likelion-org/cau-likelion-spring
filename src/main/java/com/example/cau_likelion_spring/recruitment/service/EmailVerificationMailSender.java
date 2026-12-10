package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;
import java.time.Duration;

/** 인증번호 메일을 작성해 발송한다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailVerificationMailSender {

    private static final String SENDER_NAME = "LIKELION CAU";
    private static final String SUBJECT = "[멋쟁이사자처럼 중앙대학교] 지원서 작성 인증번호 안내";

    private final JavaMailSender javaMailSender;

    @Value("${spring.mail.username}")
    private String fromAddress;

    public void send(String to, String code, Duration codeTtl) {
        try {
            MimeMessage mimeMessage = javaMailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, false, "UTF-8");
            helper.setFrom(fromAddress, SENDER_NAME);
            helper.setTo(to);
            helper.setSubject(SUBJECT);
            helper.setText("안녕하세요, 멋쟁이사자처럼 중앙대학교입니다.\n" +
                    "지원서 작성을 위해 요청하신 이메일 인증번호를 안내드립니다.\n\n"
                    + "인증번호: " + code + "\n"
                    + "지원서 화면에 위 6자리 번호를 입력해 주시기 바랍니다.\n\n"
                    + "인증번호는 메일 수신 후 " + codeTtl.toMinutes() + "분 유효합니다.\n"
                    + "유효시간이 지난 경우 화면의 [재발송] 버튼을 눌러 새 인증번호를 받아 주십시오.\n" +
                    "본인이 요청하지 않은 메일이라면 무시하셔도 됩니다. 인증번호를 입력하지 않으면 어떠한 변경도 이루어지지 않습니다.\n" +
                    "\n" +
                    "감사합니다.\n" +
                    "\n" +
                    "멋쟁이사자처럼 중앙대학교 드림");
            javaMailSender.send(mimeMessage);
        } catch (MailException | MessagingException | UnsupportedEncodingException e) {
            log.error("인증번호 이메일 발송 실패. recipientEmail={}", to, e);
            throw new CustomException(ErrorCode.RECRUITMENT_EMAIL_SEND_FAILED);
        }
    }
}

package com.example.cau_likelion_spring.global.mail;

import jakarta.mail.MessagingException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;

/**
 * 발신자(LIKELION CAU <spring.mail.username>)가 채워진 메일 작성 도구를 만든다.
 * 발신 주소·표시 이름은 여기서만 관리하고, 메일을 보내는 쪽은 수신자·제목·본문만 채워 helper.getMimeMessage()를 발송한다.
 */
@Component
@RequiredArgsConstructor
public class MailMessageFactory {

    private static final String SENDER_NAME = "LIKELION CAU";

    private final JavaMailSender javaMailSender;

    @Value("${spring.mail.username}")
    private String fromAddress;

    /**
     * @param multipart 텍스트·HTML 본문을 함께 담으려면 true (setText(plain, html))
     */
    public MimeMessageHelper create(boolean multipart) throws MessagingException {
        MimeMessageHelper helper = new MimeMessageHelper(javaMailSender.createMimeMessage(), multipart, "UTF-8");
        try {
            helper.setFrom(fromAddress, SENDER_NAME);
        } catch (UnsupportedEncodingException e) {
            // UTF-8은 항상 지원되므로 발생하지 않는다
            throw new IllegalStateException(e);
        }
        return helper;
    }
}

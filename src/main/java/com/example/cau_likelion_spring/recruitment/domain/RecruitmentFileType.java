package com.example.cau_likelion_spring.recruitment.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Set;

/**
 * 지원자가 올리는 파일 종류 (S3 presigned 업로드).
 * - CAPTURE: 1단계 포탈 내정보수정 캡처 (Application.capInfo)
 * - PORTFOLIO: 2단계 파일 문항 답변 (InterviewAnswer.answer, QuestionType.FILE)
 * 발급 때 요청값을, 제출 때 S3에 실제로 올라간 파일을 이 규칙으로 검사한다.
 * DB에는 enum 이름이 저장되고, label은 화면 표시용이다.
 */
@Getter
@RequiredArgsConstructor
public enum RecruitmentFileType {
    CAPTURE("포탈 캡처",
            Set.of("jpg", "jpeg", "png"),
            Set.of("image/jpeg", "image/png"),
            5 * 1024 * 1024L),                  // 5MB
    PORTFOLIO("포트폴리오",
            Set.of("pdf"),
            Set.of("application/pdf"),
            30 * 1024 * 1024L);                 // 30MB

    private final String label;

    /** 허용 확장자 (소문자) */
    private final Set<String> extensions;

    /** 허용 형식 (Content-Type, 소문자) */
    private final Set<String> contentTypes;

    /** 최대 크기 (byte) */
    private final long maxSize;

    /** 파일명의 확장자 (소문자). 확장자가 없으면 null */
    public static String extensionOf(String fileName) {
        if (!StringUtils.hasText(fileName) || !fileName.contains(".")) {
            return null;
        }
        String extension = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return extension.isBlank() ? null : extension;
    }

    public boolean isAllowedExtension(String extension) {
        return extension != null && extensions.contains(extension.toLowerCase(Locale.ROOT));
    }

    /** "image/png; charset=..." 처럼 부가 정보가 붙어도 앞부분만 비교한다 */
    public boolean isAllowedContentType(String contentType) {
        if (!StringUtils.hasText(contentType)) {
            return false;
        }
        String mediaType = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        return contentTypes.contains(mediaType);
    }

    public boolean isAllowedSize(long size) {
        return size > 0 && size <= maxSize;
    }
}

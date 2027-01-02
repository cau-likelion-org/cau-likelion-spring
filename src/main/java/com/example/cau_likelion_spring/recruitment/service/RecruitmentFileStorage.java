package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import io.awspring.cloud.s3.S3Template;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 리크루팅 지원자 파일의 S3 작업 모음 (presigned 업로드).
 * 서버는 파일을 직접 받지 않고, 브라우저가 S3에 바로 올릴 수 있는 출입증(presigned URL)만 발급한다.
 *
 * 경로 (기존 버킷 그대로, 폴더만 나눔)
 * - recruitment/tmp/{회차}/{지원자}/{랜덤}/{원본 파일명} : 출입증으로 처음 올라가는 임시 폴더.
 *   S3 수명 주기 규칙으로 1일 뒤 자동 삭제된다 (제출 안 한 파일 정리).
 * - recruitment/{회차}/{지원자}/{랜덤}/{원본 파일명}     : 제출할 때 임시 폴더에서 복사해 두는 정식 폴더.
 * 원본 파일명을 키 끝에 넣어 두어, 상세 화면 표시와 다운로드 이름에 그대로 쓴다 (랜덤 폴더가 있어 같은 이름이어도 겹치지 않음).
 * recruitment/ 경로는 공개 읽기에서 제외하고, 운영진은 열람 출입증으로 본다.
 *
 * 기존 S3Uploader는 다른 도메인도 쓰므로 건드리지 않고 리크루팅 전용으로 분리했다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecruitmentFileStorage {

    private static final String TMP_PREFIX = "recruitment/tmp/";
    private static final String FINAL_PREFIX = "recruitment/";

    /** 정식 키: recruitment/{회차}/{지원자}/{랜덤 UUID}/{원본 파일명} */
    private static final Pattern FINAL_KEY_WITH_NAME =
            Pattern.compile("^recruitment/\\d+/\\d+/[0-9a-fA-F-]{36}/[^/]+$");

    /** 원본 파일명 최대 길이 (확장자 포함, 넘으면 확장자를 남기고 앞부분을 자름) */
    private static final int MAX_FILE_NAME_LENGTH = 100;

    /** 업로드 출입증 유효 시간 */
    public static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(5);

    /** 열람 출입증 유효 시간 (운영진용) */
    public static final Duration VIEW_URL_TTL = Duration.ofMinutes(10);

    /**
     * 지원자 CSV에 넣는 열람 주소 유효 시간 (S3 서명 주소의 최대치 7일).
     * CSV는 내려받은 뒤 한참 있다가 열기도 해서 길게 둔다. 이 기간에는 링크만 있으면 로그인 없이 열리고, 지나면 열리지 않는다.
     * 장기 액세스 키(IAM 사용자)로 서명할 때만 7일이 보장된다 (임시 자격 증명이면 그 만료 시각에 먼저 끊긴다).
     */
    public static final Duration CSV_VIEW_URL_TTL = Duration.ofDays(7);

    private final S3Template s3Template;
    private final S3Client s3Client;
    private final S3Presigner s3Presigner;

    @Value("${app.s3.bucket}")
    private String bucket;

    // ===== 키 =====

    /** 이 지원자가 이번 회차에 올린 임시 파일의 경로 앞부분 (제출 때 본인 파일인지 확인용) */
    public String tmpDirectory(Long roundId, Long applicantId) {
        return TMP_PREFIX + roundId + "/" + applicantId + "/";
    }

    /**
     * 새 임시 파일 키: recruitment/tmp/{회차}/{지원자}/{랜덤}/{원본 파일명}.
     * 파일명은 sanitizeFileName으로 정리된 값을 넘겨야 한다.
     */
    public String newTmpKey(Long roundId, Long applicantId, String safeFileName) {
        return tmpDirectory(roundId, applicantId) + UUID.randomUUID() + "/" + safeFileName;
    }

    /**
     * 리크루팅 파일의 정식 키인지 (DB의 capInfo·파일 문항 답변 값 검사용).
     * 예전 데이터(공개 URL)나 빈 값은 false라서, 열람 주소 발급·삭제 대상에서 빠진다.
     */
    public boolean isRecruitmentKey(String value) {
        return value != null
                && value.startsWith(FINAL_PREFIX)
                && !value.startsWith(TMP_PREFIX)
                && !value.contains("..");
    }

    /**
     * 정식 키에 들어 있는 원본 파일명 (상세 화면 표시용).
     * 원본 파일명을 넣기 전 형식(recruitment/{회차}/{지원자}/{랜덤}.{확장자})이거나 리크루팅 키가 아니면 null.
     */
    public String fileNameOf(String key) {
        if (key == null || !FINAL_KEY_WITH_NAME.matcher(key).matches()) {
            return null;
        }
        return key.substring(key.lastIndexOf('/') + 1);
    }

    /** 임시 키 → 정식 키: recruitment/tmp/14/123/{랜덤}/a.pdf → recruitment/14/123/{랜덤}/a.pdf */
    public String toFinalKey(String tmpKey) {
        if (!tmpKey.startsWith(TMP_PREFIX)) {
            throw new IllegalArgumentException("임시 파일 키가 아닙니다. key=" + tmpKey);
        }
        return FINAL_PREFIX + tmpKey.substring(TMP_PREFIX.length());
    }

    /**
     * 지원자가 보낸 원본 파일명을 키에 넣을 수 있게 정리한다.
     * - 경로가 붙어 오면 마지막 부분만 (C:\Users\a\cv.pdf → cv.pdf)
     * - 제어 문자 제거, 큰따옴표는 _로 (다운로드 이름 헤더가 깨지지 않게)
     * - 너무 길면 확장자를 남기고 앞부분을 자름
     * - 남는 게 없으면 "file"
     * 한글·공백은 그대로 둔다 (S3 키와 서명 주소가 알아서 인코딩한다).
     */
    public static String sanitizeFileName(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "file";
        }
        String name = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1)
                .replaceAll("\\p{Cntrl}", "")
                .replace('"', '_')
                .strip();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            return "file";
        }
        if (name.codePointCount(0, name.length()) <= MAX_FILE_NAME_LENGTH) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 ? name.substring(dot) : "";
        String base = dot > 0 ? name.substring(0, dot) : name;
        int keep = Math.max(1, MAX_FILE_NAME_LENGTH - extension.length());
        return base.substring(0, base.offsetByCodePoints(0, Math.min(keep, base.codePointCount(0, base.length()))))
                + extension;
    }

    // ===== S3 작업 =====

    /**
     * 업로드 출입증 발급. 형식(Content-Type)을 주소에 묶어서, 브라우저가 다른 형식으로 올리면 S3가 거절한다.
     * 크기는 출입증으로 강제할 수 없으므로 제출 때 getFileInfo로 다시 확인한다.
     */
    public URL createUploadUrl(String key, String contentType) {
        try {
            return s3Template.createSignedPutURL(bucket, key, UPLOAD_URL_TTL, null, contentType);
        } catch (RuntimeException e) {
            log.error("[S3] 업로드 출입증 발급 실패 key={}", key, e);
            throw new CustomException(ErrorCode.FILE_UPLOAD_FAILED, "업로드 주소를 만들지 못했습니다.");
        }
    }

    /** S3에 실제로 올라간 파일의 크기·형식. 파일이 없으면 empty */
    public Optional<FileInfo> getFileInfo(String key) {
        try {
            HeadObjectResponse response = s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .build());
            return Optional.of(new FileInfo(response.contentLength(), response.contentType()));
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            log.error("[S3] 파일 정보 조회 실패 key={} status={}", key, e.statusCode(), e);
            throw new CustomException(ErrorCode.FILE_UPLOAD_FAILED, "업로드된 파일을 확인하지 못했습니다.");
        }
    }

    /** 임시 폴더 → 정식 폴더 복사 (S3 안에서 복사되어 서버 메모리·네트워크를 쓰지 않음) */
    public void copy(String sourceKey, String destinationKey) {
        try {
            s3Client.copyObject(CopyObjectRequest.builder()
                    .sourceBucket(bucket)
                    .sourceKey(sourceKey)
                    .destinationBucket(bucket)
                    .destinationKey(destinationKey)
                    .build());
        } catch (S3Exception e) {
            log.error("[S3] 파일 복사 실패 {} -> {} status={}", sourceKey, destinationKey, e.statusCode(), e);
            throw new CustomException(ErrorCode.FILE_UPLOAD_FAILED, "업로드된 파일을 저장하지 못했습니다.");
        }
    }

    /**
     * 열람 출입증 발급 (운영진이 지원서 상세에서 파일을 볼 때, 7.7.2).
     * recruitment/ 경로는 비공개라 저장된 키로 이 주소를 만들어 보여준다.
     * 키에 원본 파일명이 있으면 다운로드 이름을 원본 파일명으로 지정한다 (Content-Disposition: inline,
     * 브라우저에서 바로 열리고 저장할 때 원본 이름이 쓰인다. 이 값도 서명에 포함되어 바꿀 수 없다).
     */
    public URL createViewUrl(String key) {
        return createViewUrl(key, VIEW_URL_TTL);
    }

    /** 유효 시간을 지정해 열람 주소를 만든다 (지원자 CSV는 CSV_VIEW_URL_TTL) */
    public URL createViewUrl(String key, Duration ttl) {
        try {
            GetObjectRequest.Builder request = GetObjectRequest.builder().bucket(bucket).key(key);
            String fileName = fileNameOf(key);
            if (fileName != null) {
                request.responseContentDisposition(inlineContentDisposition(fileName));
            }
            return s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                            .signatureDuration(ttl)
                            .getObjectRequest(request.build())
                            .build())
                    .url();
        } catch (RuntimeException e) {
            log.error("[S3] 열람 출입증 발급 실패 key={}", key, e);
            throw new CustomException(ErrorCode.FILE_UPLOAD_FAILED, "파일 열람 주소를 만들지 못했습니다.");
        }
    }

    /** 파일 삭제 (지원서 삭제·파기 때 사용, 7.7.4·7.7.5). 이미 없으면 무시된다 */
    public void delete(String key) {
        try {
            s3Template.deleteObject(bucket, key);
        } catch (RuntimeException e) {
            log.error("[S3] 파일 삭제 실패 key={}", key, e);
            throw new CustomException(ErrorCode.FILE_UPLOAD_FAILED, "파일을 삭제하지 못했습니다.");
        }
    }

    /**
     * 파일 삭제, 실패해도 예외 없이 로그만 남긴다 (지원자 삭제·파기용).
     * S3 일시 장애 때문에 이미 커밋된 DB 삭제 흐름이 실패하면 안 되므로 best-effort로 처리한다.
     */
    public void deleteQuietly(String key) {
        try {
            s3Template.deleteObject(bucket, key);
        } catch (RuntimeException e) {
            log.warn("[S3] 리크루팅 파일 삭제 실패 (무시하고 진행) key={}", key, e);
        }
    }

    /**
     * 브라우저에서 바로 열되, 저장할 때는 원본 파일명을 쓰도록 하는 Content-Disposition.
     * filename*은 한글 등 UTF-8 이름용, filename은 이를 지원하지 않는 브라우저용 ASCII 대체 이름.
     */
    static String inlineContentDisposition(String fileName) {
        String asciiFallback = fileName.replaceAll("[^\\x20-\\x7E]", "_").replace('"', '_');
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return "inline; filename=\"" + asciiFallback + "\"; filename*=UTF-8''" + encoded;
    }

    /** S3에 올라간 파일의 실제 크기(byte)와 형식 */
    public record FileInfo(long size, String contentType) {
    }
}

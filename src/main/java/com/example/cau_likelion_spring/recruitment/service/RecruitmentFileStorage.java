package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import io.awspring.cloud.s3.S3Template;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.net.URL;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * 리크루팅 지원자 파일의 S3 작업 모음 (presigned 업로드).
 * 서버는 파일을 직접 받지 않고, 브라우저가 S3에 바로 올릴 수 있는 출입증(presigned URL)만 발급한다.
 *
 * 경로 (기존 버킷 그대로, 폴더만 나눔)
 * - recruitment/tmp/{회차}/{지원자}/{랜덤}.{확장자} : 출입증으로 처음 올라가는 임시 폴더.
 *   S3 수명 주기 규칙으로 1일 뒤 자동 삭제된다 (제출 안 한 파일 정리).
 * - recruitment/{회차}/{지원자}/{랜덤}.{확장자}     : 제출할 때 임시 폴더에서 복사해 두는 정식 폴더.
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

    /** 업로드 출입증 유효 시간 */
    public static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(5);

    /** 열람 출입증 유효 시간 (운영진용) */
    public static final Duration VIEW_URL_TTL = Duration.ofMinutes(10);

    private final S3Template s3Template;
    private final S3Client s3Client;

    @Value("${app.s3.bucket}")
    private String bucket;

    // ===== 키 =====

    /** 이 지원자가 이번 회차에 올린 임시 파일의 경로 앞부분 (제출 때 본인 파일인지 확인용) */
    public String tmpDirectory(Long roundId, Long applicantId) {
        return TMP_PREFIX + roundId + "/" + applicantId + "/";
    }

    /** 새 임시 파일 키: recruitment/tmp/{회차}/{지원자}/{랜덤}.{확장자} */
    public String newTmpKey(Long roundId, Long applicantId, String extension) {
        return tmpDirectory(roundId, applicantId) + UUID.randomUUID() + "." + extension;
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

    /** 임시 키 → 정식 키: recruitment/tmp/14/123/a.pdf → recruitment/14/123/a.pdf */
    public String toFinalKey(String tmpKey) {
        if (!tmpKey.startsWith(TMP_PREFIX)) {
            throw new IllegalArgumentException("임시 파일 키가 아닙니다. key=" + tmpKey);
        }
        return FINAL_PREFIX + tmpKey.substring(TMP_PREFIX.length());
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
     */
    public URL createViewUrl(String key) {
        try {
            return s3Template.createSignedGetURL(bucket, key, VIEW_URL_TTL);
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

    /** S3에 올라간 파일의 실제 크기(byte)와 형식 */
    public record FileInfo(long size, String contentType) {
    }
}

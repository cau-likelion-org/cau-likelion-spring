package com.example.cau_likelion_spring.recruitment.service;

import com.example.cau_likelion_spring.global.util.S3Uploader;
import com.example.cau_likelion_spring.recruitment.domain.Applicant;
import com.example.cau_likelion_spring.recruitment.domain.Application;
import com.example.cau_likelion_spring.recruitment.domain.QuestionType;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantInterviewTimeRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicantRepository;
import com.example.cau_likelion_spring.recruitment.repository.ApplicationRepository;
import com.example.cau_likelion_spring.recruitment.repository.InterviewAnswerRepository;
import com.example.cau_likelion_spring.recruitment.repository.ResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 지원자 데이터를 계정까지 모두 지운다 (백오피스 지원자 삭제, 보관 기간이 지난 지원자 파기에서 공통으로 사용).
 *
 * 지우는 것: 결과 → 2단계 답변 → 고른 면접 가능 시간 → 지원서 → 계정 (FK 순서), 그리고 업로드 파일(포탈 캡처·파일 문항 답변).
 * 남기는 것: 회차·파트·문항·면접 시간 칸 (지원자 데이터가 아님), 통계 스냅샷 (개인을 식별할 수 없는 집계).
 *
 * 통계 스냅샷은 여기서 만들지 않는다. 회차가 끝난 뒤 지울 때는 호출하는 쪽이 같은 트랜잭션에서
 * 지우기 전에 StatsSnapshotService.createSnapshotIfAbsent를 먼저 불러야 한다.
 */
@Component
@RequiredArgsConstructor
public class ApplicantDataEraser {

    private final ApplicantRepository applicantRepository;
    private final ApplicationRepository applicationRepository;
    private final ResultRepository resultRepository;
    private final ApplicantInterviewTimeRepository applicantInterviewTimeRepository;
    private final InterviewAnswerRepository interviewAnswerRepository;
    private final S3Uploader s3Uploader;

    /**
     * 지원자들의 데이터를 모두 지운다 (호출한 쪽 트랜잭션에 참여).
     * S3 파일은 트랜잭션이 커밋된 뒤에 지운다 → DB 삭제가 롤백되면 파일도 남는다.
     * 파일 삭제 실패는 다른 도메인과 같이 로그만 남기고 진행한다 (S3Uploader.deleteByUrl).
     */
    @Transactional
    public void erase(Collection<Applicant> applicants) {
        if (applicants.isEmpty()) {
            return;
        }
        List<String> uploadedFileUrls = findUploadedFileUrls(applicants);

        resultRepository.deleteAllByApplicantIn(applicants);
        interviewAnswerRepository.deleteAllByApplicantIn(applicants);
        applicantInterviewTimeRepository.deleteAllByApplicantIn(applicants);
        applicationRepository.deleteAllByApplicantIn(applicants);
        applicantRepository.deleteAllByIdInBatch(applicants.stream().map(Applicant::getId).toList());

        deleteFilesAfterCommit(uploadedFileUrls);
    }

    /**
     * 지원자들이 올린 파일 URL (포탈 캡처 + 파일 문항 답변).
     * S3Uploader.deleteByUrl은 URL의 경로를 그대로 키로 써서 지우므로 우리 버킷 URL만 남긴다
     * (제출 때도 버킷 URL만 받지만, 외부 URL이 섞이면 같은 경로의 다른 파일을 지울 수 있어 한 번 더 거른다).
     */
    private List<String> findUploadedFileUrls(Collection<Applicant> applicants) {
        List<Application> applications = applicationRepository.findAllByApplicantIn(applicants);
        if (applications.isEmpty()) {
            return List.of();
        }
        List<String> urls = new ArrayList<>();
        applications.forEach(application -> urls.add(application.getCapInfo()));
        urls.addAll(interviewAnswerRepository.findAnswersByApplicationInAndQuestionType(applications, QuestionType.FILE));
        return urls.stream().filter(s3Uploader::isBucketUrl).toList();
    }

    private void deleteFilesAfterCommit(List<String> urls) {
        if (urls.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            urls.forEach(s3Uploader::deleteByUrl);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                urls.forEach(s3Uploader::deleteByUrl);
            }
        });
    }
}

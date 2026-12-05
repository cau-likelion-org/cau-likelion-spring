package com.example.cau_likelion_spring.recruitment.service;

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
    private final RecruitmentFileStorage recruitmentFileStorage;

    /**
     * 지원자들의 데이터를 모두 지운다 (호출한 쪽 트랜잭션에 참여).
     * S3 파일은 트랜잭션이 커밋된 뒤에 지운다 → DB 삭제가 롤백되면 파일도 남는다.
     * 파일 삭제 실패는 로그만 남기고 진행한다 (RecruitmentFileStorage.deleteQuietly).
     */
    @Transactional
    public void erase(Collection<Applicant> applicants) {
        if (applicants.isEmpty()) {
            return;
        }
        List<String> uploadedFileKeys = findUploadedFileKeys(applicants);

        resultRepository.deleteAllByApplicantIn(applicants);
        interviewAnswerRepository.deleteAllByApplicantIn(applicants);
        applicantInterviewTimeRepository.deleteAllByApplicantIn(applicants);
        applicationRepository.deleteAllByApplicantIn(applicants);
        applicantRepository.deleteAllByIdInBatch(applicants.stream().map(Applicant::getId).toList());

        deleteFilesAfterCommit(uploadedFileKeys);
    }

    /**
     * 지원자들이 올린 파일의 S3 키 (포탈 캡처 + 파일 문항 답변).
     * 제출 때 정식 폴더(recruitment/{회차}/{지원자}/...)로 옮긴 키가 저장되므로, 그 형식인 값만 남긴다
     * (예전 데이터의 공개 URL이나 빈 값은 건너뛴다).
     */
    private List<String> findUploadedFileKeys(Collection<Applicant> applicants) {
        List<Application> applications = applicationRepository.findAllByApplicantIn(applicants);
        if (applications.isEmpty()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        applications.forEach(application -> values.add(application.getCapInfo()));
        values.addAll(interviewAnswerRepository.findAnswersByApplicationInAndQuestionType(applications, QuestionType.FILE));
        return values.stream().filter(recruitmentFileStorage::isRecruitmentKey).toList();
    }

    private void deleteFilesAfterCommit(List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            keys.forEach(recruitmentFileStorage::deleteQuietly);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(recruitmentFileStorage::deleteQuietly);
            }
        });
    }
}

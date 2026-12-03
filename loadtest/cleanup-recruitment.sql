-- seed-recruitment.sql로 넣은 데이터와, 테스트 중 생긴 지원서·답변·면접 시간 선택만 삭제한다.
-- 표시: 기수 906의 회차 (지원자 이메일 lt-r{번호}@test.com)
-- S3에 올라간 테스트 파일은 README의 정리 명령으로 따로 지운다.

SET @round_id = (SELECT r.id FROM recruitment_round r JOIN generation g ON r.generation_id = g.id WHERE g.number = 906);

DELETE ia FROM recruitment_interview_answer ia
    JOIN recruitment_applicant a ON ia.applicant_id = a.id WHERE a.round_id = @round_id;
DELETE ait FROM recruitment_applicant_interview_time ait
    JOIN recruitment_applicant a ON ait.applicant_id = a.id WHERE a.round_id = @round_id;
DELETE rs FROM recruitment_result rs
    JOIN recruitment_applicant a ON rs.applicant_id = a.id WHERE a.round_id = @round_id;
DELETE ap FROM recruitment_application ap
    JOIN recruitment_applicant a ON ap.applicant_id = a.id WHERE a.round_id = @round_id;
DELETE FROM recruitment_applicant WHERE round_id = @round_id;

DELETE FROM recruitment_interview_script WHERE round_id = @round_id;
DELETE FROM recruitment_interview_question WHERE round_id = @round_id;
DELETE FROM recruitment_interview_time WHERE round_id = @round_id;
DELETE FROM recruitment_faq WHERE round_id = @round_id;
DELETE FROM recruitment_stats_snapshot WHERE round_id = @round_id;
DELETE FROM recruitment_round_part WHERE round_id = @round_id;
DELETE FROM recruitment_round WHERE id = @round_id;

DELETE FROM generation WHERE number = 906;

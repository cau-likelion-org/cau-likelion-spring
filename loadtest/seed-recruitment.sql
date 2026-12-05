-- 리크루팅 부하 테스트용 데이터 (로컬 DB 전용, 운영 DB에서 실행 금지)
-- 개선 전/후 테스트에 똑같이 사용해서 조건을 맞춘다. 시나리오 2(제출)를 돌린 뒤에는 cleanup → seed로 다시 넣는다.
--
-- 테스트 데이터 표시 (cleanup-recruitment.sql이 이 표시로만 삭제함)
--   - 기수 번호 906 (대철의 공개 API 데이터 901~905와 겹치지 않게)
--   - 지원자 이메일 lt-r{번호}@test.com
--
-- 데이터
--   - 회차 1개: 접수 중(시작 어제 ~ 마감 내일) + 서류 결과 공개됨 (시나리오 2·3을 한 데이터로 돌리기 위함)
--     이 회차가 가장 최근에 만든 회차라 "현재 회차"가 된다 (로그인·제출이 현재 회차 기준)
--   - 파트 2개 (백엔드, 기획·디자인), 면접 시간 3칸, 파트마다 문항 2개 (장문 + 파일)
--   - 지원자 300명 (비밀번호 모두 test1234)
--       1~200번: 지원서 + 서류 결과 있음 → 시나리오 3 (결과 공개)
--       201~300번: 지원서 없음 → 시나리오 2 (마감 직전 제출)
--
-- 실행: loadtest/README.md의 "리크루팅 시나리오" 참고

SET SESSION cte_max_recursion_depth = 1000;

-- 1) 기수 906 + 회차
INSERT INTO generation (number, status, year, created_at, updated_at)
VALUES (906, 'BEFORE_ACTIVITY', 2027, NOW(6), NOW(6));

INSERT INTO recruitment_round (generation_id, start_date, dead_line, document_result_date, document_result_publish_at,
                               interview_start_date, interview_dead_line, final_result_date, result_check_dead_line, ot_date,
                               able_start_date, able_end_date, able_start_time, able_end_time, time_unit,
                               created_at, updated_at)
SELECT g.id,
       NOW() - INTERVAL 1 DAY, NOW() + INTERVAL 1 DAY,
       NOW() - INTERVAL 1 HOUR, NOW() - INTERVAL 1 MINUTE,
       NOW() + INTERVAL 7 DAY, NOW() + INTERVAL 8 DAY,
       NULL, NULL, NOW() + INTERVAL 14 DAY,
       DATE(NOW() + INTERVAL 7 DAY), DATE(NOW() + INTERVAL 8 DAY), '10:00:00', '18:00:00', 30,
       NOW(6), NOW(6)
FROM generation g
WHERE g.number = 906;

SET @round_id = (SELECT r.id FROM recruitment_round r JOIN generation g ON r.generation_id = g.id WHERE g.number = 906);

-- 2) 파트 2개
INSERT INTO recruitment_round_part (round_id, part, head_count, generation, created_at, updated_at)
VALUES (@round_id, '백엔드', 15, 906, NOW(6), NOW(6)),
       (@round_id, '기획·디자인', 15, 906, NOW(6), NOW(6));

SET @backend_id = (SELECT id FROM recruitment_round_part WHERE round_id = @round_id AND part = '백엔드');
SET @design_id = (SELECT id FROM recruitment_round_part WHERE round_id = @round_id AND part = '기획·디자인');

-- 3) 면접 시간 3칸
INSERT INTO recruitment_interview_time (round_id, interview_date, created_at, updated_at)
VALUES (@round_id, TIMESTAMP(DATE(NOW() + INTERVAL 7 DAY), '10:00:00'), NOW(6), NOW(6)),
       (@round_id, TIMESTAMP(DATE(NOW() + INTERVAL 7 DAY), '10:30:00'), NOW(6), NOW(6)),
       (@round_id, TIMESTAMP(DATE(NOW() + INTERVAL 7 DAY), '11:00:00'), NOW(6), NOW(6));

-- 4) 파트마다 문항 2개: 장문(필수, 500자) + 파일(필수)
INSERT INTO recruitment_interview_question (round_part_id, round_id, type, required, sequence, created_at, updated_at)
SELECT p.id, @round_id, q.type, 1, q.seq, NOW(6), NOW(6)
FROM recruitment_round_part p
CROSS JOIN (SELECT 'LONG_TEXT' AS type, 1 AS seq UNION ALL SELECT 'FILE', 2) q
WHERE p.round_id = @round_id;

INSERT INTO recruitment_interview_script (interview_question_id, round_part_id, round_id, question, detail, char_limit,
                                          created_at, updated_at)
SELECT q.id, q.round_part_id, @round_id,
       IF(q.type = 'LONG_TEXT', '[LT] 지원 동기', '[LT] 포트폴리오'),
       IF(q.type = 'LONG_TEXT', '500자 이내', 'PDF 1개, 30MB 이하'),
       IF(q.type = 'LONG_TEXT', 500, NULL),
       NOW(6), NOW(6)
FROM recruitment_interview_question q
WHERE q.round_id = @round_id;

-- 5) 지원자 300명 (비밀번호 test1234의 BCrypt 값)
INSERT INTO recruitment_applicant (round_id, name, phone, email, password, form_entered_at, created_at, updated_at)
WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 300)
SELECT @round_id,
       CONCAT('부하테스트', n),
       CONCAT('010-9', LPAD(n, 3, '0'), '-', LPAD(n, 4, '0')),
       CONCAT('lt-r', n, '@test.com'),
       '$2a$10$dpOAzpPZmFpMvPyMdbyUYu6kJe58NWcNkgzKXkkt.HV.Qb1a3W5ma',
       NOW() - INTERVAL 1 HOUR,
       NOW(6), NOW(6)
FROM seq;

-- 6) 1~200번: 지원서 (홀수 백엔드, 짝수 기획·디자인)
INSERT INTO recruitment_application (applicant_id, round_part_id, student_number, department, grade, semester, enrollment,
                                     cap_info, source, submit_at, created_at, updated_at)
SELECT a.id,
       IF(n % 2 = 1, @backend_id, @design_id),
       CONCAT('2026', LPAD(n, 4, '0')),
       ELT(n % 4 + 1, '소프트웨어학부', '경영학부', '교육학과', '경제학부'),
       ELT(n % 4 + 1, 'FIRST', 'SECOND', 'THIRD', 'FOURTH'),
       n % 8 + 1,
       'ENROLLED',
       CONCAT('recruitment/lt/', n, '/cap.png'),
       ELT(n % 3 + 1, 'INSTAGRAM', 'HOMEPAGE', 'EVERYTIME'),
       NOW() - INTERVAL 2 HOUR,
       NOW(6), NOW(6)
FROM (SELECT id, CAST(SUBSTRING_INDEX(SUBSTRING(email, 5), '@', 1) AS UNSIGNED) AS n
      FROM recruitment_applicant
      WHERE round_id = @round_id AND email LIKE 'lt-r%@test.com') a
WHERE a.n <= 200;

-- 7) 1~200번: 서류 결과 (3명 중 1명 불합격)
INSERT INTO recruitment_result (application_id, applicant_id, document_result, final_result, created_at, updated_at)
SELECT ap.id, ap.applicant_id,
       IF(CAST(SUBSTRING(ap.student_number, 5) AS UNSIGNED) % 3 = 0, 'FAIL', 'PASS'),
       NULL, NOW(6), NOW(6)
FROM recruitment_application ap
WHERE ap.round_part_id IN (@backend_id, @design_id);

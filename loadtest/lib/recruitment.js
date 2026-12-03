// 리크루팅 시나리오 공통 동작: 로그인, 회차 정보 조회, 업로드 주소 발급 + S3 업로드, 제출
// 서버 요청은 tags.api = 'server', S3 직접 업로드는 tags.api = 's3'로 구분해서
// 판정 기준(p95, 실패율)은 서버 요청에만 건다.
import http from 'k6/http';
import { check, fail } from 'k6';
import { BASE_URL } from './common.js';

export const PASSWORD = 'test1234';
const JSON_HEADERS = { 'Content-Type': 'application/json' };

/** seed-recruitment.sql의 지원자 이메일 */
export function applicantEmail(n) {
    return `lt-r${n}@test.com`;
}

function serverTags(name) {
    return { api: 'server', name };
}

/** 지원자 로그인 → 액세스 토큰. 실패하면 null */
export function login(n) {
    const res = http.post(`${BASE_URL}/api/recruitment/applicants/login`,
        JSON.stringify({ email: applicantEmail(n), password: PASSWORD }),
        { headers: JSON_HEADERS, tags: serverTags('login') });
    if (!check(res, { 'login 200': (r) => r.status === 200 })) {
        return null;
    }
    return res.json('accessToken');
}

export function authHeaders(token) {
    return { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' };
}

/**
 * 테스트 회차의 파트·면접 시간·문항 id를 공개 API로 알아낸다 (setup에서 1번 호출).
 * id는 seed가 자동 생성하므로 SQL에 하드코딩하지 않는다.
 */
export function discoverRound() {
    const options = http.get(`${BASE_URL}/api/recruitment/applications/form-options`);
    const times = http.get(`${BASE_URL}/api/recruitment/interview-times`);
    if (options.status !== 200 || times.status !== 200) {
        fail(`회차 정보 조회 실패 (form-options ${options.status}, interview-times ${times.status}). seed-recruitment.sql을 넣었는지 확인`);
    }

    const parts = options.json('parts').map((part) => {
        const questions = http.get(`${BASE_URL}/api/recruitment/questions?roundPartId=${part.id}`).json();
        return {
            id: part.id,
            name: part.part,
            longTextId: questions.find((q) => q.type === 'LONG_TEXT').id,
            fileId: questions.find((q) => q.type === 'FILE').id,
        };
    });
    const interviewTimeId = times.json()[0].times[0].id;
    return { parts, interviewTimeId };
}

/** 업로드 주소 발급 → S3에 직접 PUT → 키. 실패하면 null */
export function uploadFile(token, type, fileName, contentType, body) {
    const presign = http.post(`${BASE_URL}/api/recruitment/uploads/presign`,
        JSON.stringify({ type, fileName, contentType, size: body.byteLength }),
        { headers: authHeaders(token), tags: serverTags(`presign-${type}`) });
    if (!check(presign, { [`presign ${type} 200`]: (r) => r.status === 200 })) {
        return null;
    }

    const put = http.put(presign.json('uploadUrl'), body,
        { headers: { 'Content-Type': presign.json('contentType') }, tags: { api: 's3', name: `s3-put-${type}` } });
    if (!check(put, { [`s3 put ${type} 200`]: (r) => r.status === 200 })) {
        return null;
    }
    return presign.json('key');
}

/** 지원서 제출 (n번 지원자, 파트는 n의 홀짝으로) */
export function submit(token, n, round, captureKey, portfolioKey) {
    const part = round.parts[n % round.parts.length];
    const body = {
        roundPartId: part.id,
        studentNumber: `2026${String(9000 + n).padStart(4, '0')}`,
        department: '소프트웨어학부',
        grade: 'SECOND',
        semester: 3,
        enrollment: 'ENROLLED',
        source: 'INSTAGRAM',
        capInfo: captureKey,
        interviewTimeIds: [round.interviewTimeId],
        answers: [
            { questionId: part.longTextId, answer: '부하 테스트 지원 동기입니다.' },
            { questionId: part.fileId, answer: portfolioKey },
        ],
    };
    const res = http.post(`${BASE_URL}/api/recruitment/applications`, JSON.stringify(body),
        { headers: authHeaders(token), tags: serverTags('submit') });
    check(res, { 'submit 201': (r) => r.status === 201 });
    return res;
}

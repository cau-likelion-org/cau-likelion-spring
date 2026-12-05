// 리크루팅 시나리오 1: 지원하기 페이지 조회 (로그인 없음, DB 변화 없음)
// 최근 공고 → 지원 폼 선택지 → 면접 시간 → 문항을 차례로 조회한다.
// 사용자 수 단계는 common.js 그대로 (기본 10 → 50 → 100 → 200명, 단계마다 1분)
//
// 실행: k6 run loadtest/recruitment-apply-page.js
import http from 'k6/http';
import { check, sleep } from 'k6';
import { BASE_URL, buildOptions, buildSummary } from './lib/common.js';
import { discoverRound } from './lib/recruitment.js';

const THINK_TIME = Number(__ENV.THINK_TIME || 1);

export const options = buildOptions('applyPage');

export function setup() {
    return discoverRound();
}

export function applyPage(round) {
    const part = round.parts[__VU % round.parts.length];
    const responses = http.batch([
        ['GET', `${BASE_URL}/api/recruitment/rounds/latest-notice`, null, { tags: { name: 'latest-notice' } }],
        ['GET', `${BASE_URL}/api/recruitment/applications/form-options`, null, { tags: { name: 'form-options' } }],
        ['GET', `${BASE_URL}/api/recruitment/interview-times`, null, { tags: { name: 'interview-times' } }],
        ['GET', `${BASE_URL}/api/recruitment/questions?roundPartId=${part.id}`, null, { tags: { name: 'questions' } }],
    ]);
    responses.forEach((res) => check(res, { 'status 200': (r) => r.status === 200 }));
    sleep(THINK_TIME);
}

export function handleSummary(data) {
    return buildSummary(data, 'recruitment-apply-page');
}

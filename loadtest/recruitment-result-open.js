// 리크루팅 시나리오 3: 서류 결과 공개 순간 (가장 위험)
// 지원자들이 발표 시각에 동시에 들어와서: 로그인 → 서류 결과 조회 (새로고침 2번 더)
// 로그인의 비밀번호 확인(BCrypt)이 CPU를 많이 써서 CPU·메모리가 제일 튀는 구간.
// 로그인이 접수 기간 중이면 폼 진입 시각을 갱신하므로 DB 쓰기도 일부 생긴다.
//
// 실행: k6 run loadtest/recruitment-result-open.js
// 옵션: -e RESULT_VUS=300 (최대 300), -e RAMP_UP=10s (이 시간 안에 모두 들어옴)
import http from 'k6/http';
import { check, sleep } from 'k6';
import { BASE_URL, buildSummary } from './lib/common.js';
import { authHeaders, login } from './lib/recruitment.js';

const RESULT_VUS = Math.min(Number(__ENV.RESULT_VUS || 300), 300);
const RAMP_UP = __ENV.RAMP_UP || '10s';

export const options = {
    scenarios: {
        resultOpen: {
            executor: 'ramping-vus',
            exec: 'resultOpen',
            startVUs: 0,
            stages: [
                { duration: RAMP_UP, target: RESULT_VUS },   // 발표 직후 몰림
                { duration: '20s', target: RESULT_VUS },     // 유지
            ],
            gracefulRampDown: '30s',
        },
    },
    thresholds: {
        http_req_duration: ['p(95)<1000'],
        http_req_failed: ['rate<0.01'],
        'http_req_duration{name:login}': ['p(95)<1000'],
        'http_req_duration{name:document-result}': ['p(95)<1000'],
    },
    summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'max'],
};

// 가상 사용자마다 한 번만 로그인하고, 결과는 새로고침하듯 여러 번 조회
let token = null;

export function resultOpen() {
    if (!token) {
        token = login(__VU);
        if (!token) {
            sleep(1);
            return;
        }
    }
    const res = http.get(`${BASE_URL}/api/recruitment/results/document`,
        { headers: authHeaders(token), tags: { name: 'document-result' } });
    check(res, { 'document-result 200': (r) => r.status === 200 });
    sleep(3);   // 사람이 결과를 읽고 다시 새로고침하는 간격
}

export function handleSummary(data) {
    return buildSummary(data, 'recruitment-result-open');
}

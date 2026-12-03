// 리크루팅 시나리오 2: 마감 직전 제출 (DB에 지원서가 저장되고 S3에 파일이 올라감)
// 201~300번 지원자(지원서 없음)가 동시에 한 번씩:
//   로그인 → 캡처 주소 발급 → S3 PUT → 포트폴리오 주소 발급 → S3 PUT → 제출
// 판정 기준은 서버 요청(tags.api = server)에만 건다. S3 PUT은 브라우저가 하는 일이라 서버 부하가 아님.
//
// 실행: k6 run loadtest/recruitment-submit.js   (다시 돌리려면 cleanup → seed 후)
// 옵션: -e SUBMITTERS=100 (최대 100, 201번부터)
import { sleep } from 'k6';
import { buildSummary } from './lib/common.js';
import { discoverRound, login, submit, uploadFile } from './lib/recruitment.js';

const SUBMITTERS = Math.min(Number(__ENV.SUBMITTERS || 100), 100);
const FIRST_APPLICANT = 201;

// 업로드할 작은 파일 (init 단계에서만 open 가능)
const CAPTURE = open('./files/cap.png', 'b');
const PORTFOLIO = open('./files/pf.pdf', 'b');

export const options = {
    scenarios: {
        submitRush: {
            executor: 'per-vu-iterations',   // 지원자마다 딱 한 번, 모두 동시에 시작
            exec: 'submitRush',
            vus: SUBMITTERS,
            iterations: 1,
            maxDuration: '3m',
        },
    },
    thresholds: {
        'http_req_duration{api:server}': ['p(95)<1000'],
        'http_req_failed{api:server}': ['rate<0.01'],
        'http_req_duration{name:submit}': ['p(95)<1000'],
        'http_req_duration{name:login}': ['p(95)<1000'],
    },
    summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'max'],
};

export function setup() {
    return discoverRound();
}

export function submitRush(round) {
    const n = FIRST_APPLICANT + __VU - 1;
    const token = login(n);
    if (!token) return;

    const captureKey = uploadFile(token, 'CAPTURE', 'cap.png', 'image/png', CAPTURE);
    sleep(Math.random());   // 사람이 다음 파일을 고르는 시간 (0~1초)
    const portfolioKey = uploadFile(token, 'PORTFOLIO', 'portfolio.pdf', 'application/pdf', PORTFOLIO);
    if (!captureKey || !portfolioKey) return;

    submit(token, n, round, captureKey, portfolioKey);
}

export function handleSummary(data) {
    return buildSummary(data, 'recruitment-submit');
}

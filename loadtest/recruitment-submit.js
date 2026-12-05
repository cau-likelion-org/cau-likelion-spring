// 리크루팅 시나리오 2: 마감 직전 제출 (DB에 지원서가 저장되고 S3에 파일이 올라감)
// 201~300번 지원자(지원서 없음)가 동시에 한 번씩:
//   로그인 → 캡처 주소 발급 → S3 PUT → 포트폴리오 주소 발급 → S3 PUT → 제출
// 판정 기준은 서버 요청(tags.api = server)에만 건다. S3 PUT은 브라우저가 하는 일이라 서버 부하가 아님.
//
// 실행: k6 run loadtest/recruitment-submit.js   (다시 돌리려면 cleanup → seed 후)
// 옵션: -e SUBMITTERS=100 (최대 100, 201번부터)
//       -e PRELOGIN=1   로그인을 측정 전(setup)에 미리 끝내고, 업로드·제출만 동시에 몰리게 한다.
//                       실제 마감 직전에는 지원자가 이미 로그인(0단계 계정 생성)한 상태라 이 값이 실제 상황에 가깝다.
//                       미리 한 로그인은 tags.api = setup이라 판정·서버 지표에서 빠진다.
import http from 'k6/http';
import { sleep } from 'k6';
import { BASE_URL, buildSummary } from './lib/common.js';
import { applicantEmail, discoverRound, login, PASSWORD, submit, uploadFile } from './lib/recruitment.js';

const SUBMITTERS = Math.min(Number(__ENV.SUBMITTERS || 100), 100);
const FIRST_APPLICANT = 201;
const PRELOGIN = __ENV.PRELOGIN === '1';

// 업로드할 작은 파일 (init 단계에서만 open 가능)
const CAPTURE = open('./files/cap.png', 'b');
const PORTFOLIO = open('./files/pf.pdf', 'b');

const thresholds = {
    'http_req_duration{api:server}': ['p(95)<1000'],
    'http_req_failed{api:server}': ['rate<0.01'],
    'http_req_duration{name:submit}': ['p(95)<1000'],
    'http_req_duration{name:presign-CAPTURE}': ['p(95)<1000'],
    'http_req_duration{name:presign-PORTFOLIO}': ['p(95)<1000'],
};
if (!PRELOGIN) {
    thresholds['http_req_duration{name:login}'] = ['p(95)<1000'];
}

export const options = {
    setupTimeout: '3m',
    scenarios: {
        submitRush: {
            executor: 'per-vu-iterations',   // 지원자마다 딱 한 번, 모두 동시에 시작
            exec: 'submitRush',
            vus: SUBMITTERS,
            iterations: 1,
            maxDuration: '3m',
        },
    },
    thresholds,
    summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'max'],
};

/** PRELOGIN이면 제출할 지원자 전원의 토큰을 미리 받아 둔다 (순서대로, 측정에서 제외) */
function preLogin() {
    const tokens = {};
    for (let i = 0; i < SUBMITTERS; i++) {
        const n = FIRST_APPLICANT + i;
        const res = http.post(`${BASE_URL}/api/recruitment/applicants/login`,
            JSON.stringify({ email: applicantEmail(n), password: PASSWORD }),
            { headers: { 'Content-Type': 'application/json' }, tags: { api: 'setup', name: 'prelogin' } });
        if (res.status === 200) {
            tokens[n] = res.json('accessToken');
        }
    }
    return tokens;
}

export function setup() {
    return { round: discoverRound(), tokens: PRELOGIN ? preLogin() : {} };
}

export function submitRush(data) {
    const n = FIRST_APPLICANT + __VU - 1;
    const token = PRELOGIN ? data.tokens[n] : login(n);
    if (!token) return;

    const captureKey = uploadFile(token, 'CAPTURE', 'cap.png', 'image/png', CAPTURE);
    sleep(Math.random());   // 사람이 다음 파일을 고르는 시간 (0~1초)
    const portfolioKey = uploadFile(token, 'PORTFOLIO', 'portfolio.pdf', 'application/pdf', PORTFOLIO);
    if (!captureKey || !portfolioKey) return;

    submit(token, n, data.round, captureKey, portfolioKey);
}

export function handleSummary(data) {
    return buildSummary(data, PRELOGIN ? 'recruitment-submit-prelogin' : 'recruitment-submit');
}

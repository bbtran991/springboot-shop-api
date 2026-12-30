
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

// ========================================
// CONFIGURATION
// ========================================

const CUSTOMERS = Number(__ENV.CUSTOMERS || 250);

const BASE_URL =
    __ENV.BASE_URL || 'http://127.0.0.1:8080';

const ENDPOINT =
    __ENV.ENDPOINT || '/diagnostic.txt';

const networkErrors =
    new Counter('network_errors');

const connectionRefused =
    new Counter('connection_refused');

const successfulResponses =
    new Counter('successful_responses');

const successfulLatency =
    new Trend('successful_response_latency', true);

const STAGGER_MS = Number(__ENV.STAGGER_MS || 0);

    if (!Number.isFinite(STAGGER_MS) || STAGGER_MS < 0) {
        throw new Error('STAGGER_MS must be non-negative');
    }

// ========================================
// OPTIONS
// ========================================

export const options = {

    scenarios: {

        connection_test: {

            executor: 'per-vu-iterations',

            vus: CUSTOMERS,

            iterations: 1,

            maxDuration: '2m'
        }
    },

    summaryTrendStats: [
        'avg',
        'min',
        'med',
        'max',
        'p(95)',
        'p(99)'
    ],

    thresholds: {

        http_req_failed: ['rate==0'],

        checks: ['rate==1'],

        http_reqs: [
            `count==${CUSTOMERS}`
        ],

        successful_responses: [
            `count==${CUSTOMERS}`
        ],

        network_errors: ['count==0'],

        connection_refused: ['count==0']
    }
};

// ========================================
// EXECUTE REQUEST
// ========================================

export default function () {


    if (STAGGER_MS > 0) {
        const delayMs =
            ((__VU - 1) / CUSTOMERS) * STAGGER_MS;

        sleep(delayMs / 1000);
    }

    const response = http.get(
        `${BASE_URL}${ENDPOINT}`,
        {
            timeout: '30s',
            redirects: 0
        }
    );

    const success = response.status === 200;

    networkErrors.add(
        response.status === 0 ? 1 : 0
    );

    connectionRefused.add(
        response.error_code === 1212 ? 1 : 0
    );

    successfulResponses.add(
        success ? 1 : 0
    );

    if (success) {

        successfulLatency.add(
            response.timings.duration
        );
    }

    check(response, {

        'HTTP status is 200': (r) =>
            r.status === 200
    });
}


import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

// ========================================
// TEST CONFIGURATION
// ========================================

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

const PRODUCT_ID = Number(__ENV.PRODUCT_ID);
const CUSTOMERS = Number(__ENV.CUSTOMERS || 100);
const INITIAL_STOCK = Number(__ENV.INITIAL_STOCK || 3);

const STAGGER_MS = Number(__ENV.STAGGER_MS || 0);

if (!Number.isFinite(STAGGER_MS) || STAGGER_MS < 0) {
    throw new Error('STAGGER_MS must be non-negative');
}

if (!Number.isInteger(PRODUCT_ID) || PRODUCT_ID <= 0) {
    throw new Error('A valid PRODUCT_ID is required');
}

if (!Number.isInteger(CUSTOMERS) || CUSTOMERS <= 0) {
    throw new Error('CUSTOMERS must be positive');
}

if (!Number.isInteger(INITIAL_STOCK) || INITIAL_STOCK < 0) {
    throw new Error('INITIAL_STOCK must be non-negative');
}

const EXPECTED_SUCCESS = Math.min(
    CUSTOMERS,
    INITIAL_STOCK
);

const EXPECTED_REJECTIONS =
    CUSTOMERS - EXPECTED_SUCCESS;

// ========================================
// CUSTOM METRICS
// ========================================

const successfulPurchases =
    new Counter('successful_purchases');

const stockRejections =
    new Counter('stock_rejections');

const serverErrors =
    new Counter('server_errors');

const unexpectedResponses =
    new Counter('unexpected_responses');

const successfulLatency =
    new Trend('successful_checkout_latency', true);

const rejectionLatency =
    new Trend('stock_rejection_latency', true);

const networkErrors =
    new Counter('network_errors');

const connectionRefused =
    new Counter('connection_refused');

const requestTimeouts =
    new Counter('request_timeouts');

// HTTP 409 is an expected business outcome.
http.setResponseCallback(
    http.expectedStatuses(201, 409)
);

// ========================================
// K6 OPTIONS
// ========================================

export const options = {

    scenarios: {

        flash_sale: {

            executor: 'per-vu-iterations',

            vus: CUSTOMERS,

            iterations: 1,

            maxDuration: '2m',

            gracefulStop: '30s'
        }
    },

    summaryTrendStats: [
        'avg',
        'min',
        'med',
        'max',
        'p(90)',
        'p(95)',
        'p(99)'
    ],

    thresholds: {

        network_errors: ['count==0'],

        connection_refused: ['count==0'],

        request_timeouts: ['count==0'],

        http_req_failed: ['rate==0'],

        checks: ['rate==1'],

        http_reqs: [`count==${CUSTOMERS}`],

        iterations: [`count==${CUSTOMERS}`],

        successful_purchases: [
            `count==${EXPECTED_SUCCESS}`
        ],

        stock_rejections: [
            `count==${EXPECTED_REJECTIONS}`
        ],

        server_errors: ['count==0'],

        unexpected_responses: ['count==0']
        
    }
};

// ========================================
// PURCHASE REQUEST
// ========================================

export default function () {

    if (STAGGER_MS > 0) {
        const delayMs =
            ((__VU - 1) / CUSTOMERS) * STAGGER_MS;

        sleep(delayMs / 1000);
    }

    const payload = JSON.stringify({

        customerId: __VU,

        items: [
            {
                productId: PRODUCT_ID,
                quantity: 1
            }
        ]
    });

    const params = {

        headers: {
            'Content-Type': 'application/json'
        },

        timeout: '30s',

        redirects: 0,

        tags: {
            endpoint: 'checkout'
        }
    };

    const response = http.post(

        `${BASE_URL}/api/orders`,

        payload,

        params
    );

    let body = null;

    try {
        body = response.json();
    } catch (error) {
        // Non-JSON responses are unexpected.
    }

    const validSuccess =

        response.status === 201 &&

        body !== null &&

        body.id > 0 &&

        Array.isArray(body.items) &&

        body.items.length === 1 &&

        body.items[0].productId === PRODUCT_ID &&

        body.items[0].quantity === 1;

    const validRejection =

        response.status === 409 &&

        body !== null &&

        body.code === 'INSUFFICIENT_STOCK';

    const isServerError =
        response.status >= 500 &&
        response.status < 600;

    const isNetworkError =
    response.status === 0;

    const isConnectionRefused =
        response.error_code === 1212;

    const isRequestTimeout =
        response.error_code === 1050;

    networkErrors.add(
        isNetworkError ? 1 : 0
    );

    connectionRefused.add(
        isConnectionRefused ? 1 : 0
    );

    requestTimeouts.add(
        isRequestTimeout ? 1 : 0
    );

    successfulPurchases.add(
        validSuccess ? 1 : 0
    );

    stockRejections.add(
        validRejection ? 1 : 0
    );

    serverErrors.add(
        isServerError ? 1 : 0
    );

    unexpectedResponses.add(
        validSuccess || validRejection ? 0 : 1
    );

    if (validSuccess) {

        successfulLatency.add(
            response.timings.duration
        );
    }

    if (validRejection) {

        rejectionLatency.add(
            response.timings.duration
        );
    }

    check(response, {

        'checkout response is valid': () =>
            validSuccess || validRejection
    });
}


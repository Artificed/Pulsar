import http from 'k6/http';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

if (!__ENV.BASE_URL) {
  throw new Error('Set BASE_URL to the address of the app, such as https://app.pulsar.example.com.');
}

const baseUrl = __ENV.BASE_URL.replace(/\/+$/, '');
const host = baseUrl.replace(/^\w+:\/\//, '').replace(/[:/].*$/, '');
const duration = __ENV.DURATION || '1h';
const requestsPerSecond = Number(__ENV.RATE || 20);
const summaryFile = __ENV.SUMMARY || 'load-test.json';

const ROUTES = [
  'GET /',
  'GET /event',
  'GET /event/<id>',
  'GET /booking',
  'GET /events',
  'GET /events/<id>',
  'GET /bookings',
  'POST /bookings',
  'DELETE /bookings/<id>',
  'POST /auth/refresh',
];
const VISIT = [
  { share: 1, requests: 2, open: openHome },
  { share: 0.6, requests: 2, open: openEvents },
  { share: 0.3, requests: 2, open: openEvent },
  { share: 0.15, requests: 3, open: openBookings },
  { share: 0.03, requests: 3, open: bookAndCancel },
];
const GRACEFUL_STOP_SECONDS = 30;
const WINDOW_SECONDS = 10;

const requestsPerVisit = VISIT.reduce((total, step) => total + step.share * step.requests, 0);
const visitsPerSecond = requestsPerSecond / requestsPerVisit;
const windows = Math.ceil((toSeconds(duration) + GRACEFUL_STOP_SECONDS) / WINDOW_SECONDS);

const failed = new Rate('failed');
const time = new Trend('time', true);
const successTimes = new Trend('success_times');
const failureTimes = new Trend('failure_times');

export const options = {
  scenarios: {
    visitors: {
      executor: 'constant-arrival-rate',
      duration,
      rate: Math.max(1, Math.round(visitsPerSecond * 60)),
      timeUnit: '1m',
      preAllocatedVUs: Math.ceil(visitsPerSecond * 100),
      gracefulStop: `${GRACEFUL_STOP_SECONDS}s`,
    },
  },
  noVUConnectionReuse: true,
  dns: { ttl: '1m', select: 'random' },
  summaryTrendStats: ['min', 'max', 'p(95)', 'p(99)', 'count'],
  thresholds: {
    failed: ['rate<=0.01'],
    ...Object.fromEntries(ROUTES.map((route) => [`failed{route:${route}}`, ['rate>=0']])),
    ...Object.fromEntries(ROUTES.map((route) => [`time{route:${route}}`, ['max>=0']])),
    ...Object.fromEntries(
      Array.from({ length: windows }, (_, window) => [
        [`success_times{window:${window}}`, ['max>=0']],
        [`failure_times{window:${window}}`, ['max>=0']],
      ]).flat(),
    ),
  },
};

let accessToken;

export function setup() {
  const name = `load-test-${Date.now()}`;
  const user = { email: `${name}@example.com`, password: `Aa1!${crypto.randomUUID()}` };
  const created = call('POST', '/auth/register', { body: { username: name, ...user } });
  const login = call('POST', '/auth/login', { body: user });
  const listed = call('GET', '/events');
  for (const [what, response] of Object.entries({ 'register a user': created, 'log in': login, 'list the events': listed })) {
    if (response.status !== 200 && response.status !== 201) {
      exec.test.abort(`Couldn't ${what}: ${describe(response)}`);
    }
  }

  const events = listed.json();
  const end = Date.now() + toSeconds(duration) * 1000;
  const bookable = events.filter((event) => new Date(event.datetime) > end && event.seatsAvailable >= 50);
  if (bookable.length === 0) {
    exec.test.abort("There's no event with free seats that starts after the test.");
  }
  return {
    accessToken: login.json('accessToken'),
    refreshToken: login.json('refreshToken'),
    events: events.map((event) => event.id),
    bookable: bookable.map((event) => event.id),
  };
}

export default function visit(session) {
  for (const step of VISIT) {
    if (Math.random() < step.share) {
      step.open(session);
      sleep(1 + 2 * Math.random());
    }
  }
}

export function teardown(session) {
  const refreshed = call('POST', '/auth/refresh', { body: { refreshToken: session.refreshToken } });
  const token = refreshed.status === 200 ? refreshed.json('accessToken') : session.accessToken;
  const bookings = call('GET', '/bookings', { token });
  const left =
    bookings.status === 200
      ? bookings.json().filter(({ id }) => call('DELETE', `/bookings/${id}`, { token }).status !== 200).length
      : 'some';
  if (left !== 0) {
    console.warn(`Couldn't cancel ${count(left, 'booking')} of the test user.`);
  }
}

export function handleSummary({ metrics, state }) {
  if (numbers(metrics, '').requests === 0) {
    return {};
  }
  const end = Date.now();
  const summary = {
    start: new Date(end - state.testRunDurationMs).toISOString(),
    end: new Date(end).toISOString(),
    ...numbers(metrics, ''),
    longestFailure: longestFailure(metrics),
    skippedVisits: metrics.dropped_iterations ? metrics.dropped_iterations.values.count : 0,
    routes: Object.fromEntries(ROUTES.map((route) => [route, numbers(metrics, `{route:${route}}`)])),
  };
  return {
    stdout: `${report(summary)}\n`,
    [summaryFile]: `${JSON.stringify(summary, null, 2)}\n`,
  };
}

function openHome() {
  send('GET /', '/');
  send('GET /events', '/events');
}

function openEvents() {
  send('GET /event', '/event');
  send('GET /events', '/events');
}

function openEvent({ events }) {
  const id = pick(events);
  send('GET /event/<id>', `/event/${id}`);
  send('GET /events/<id>', `/events/${id}`);
}

function openBookings(session) {
  refresh(session);
  send('GET /booking', '/booking');
  send('GET /bookings', '/bookings', { token: accessToken });
}

function bookAndCancel(session) {
  refresh(session);
  const body = { eventId: pick(session.bookable), quantity: 1 };
  const booking = send('POST /bookings', '/bookings', { body, token: accessToken });
  if (booking.status === 200) {
    send('DELETE /bookings/<id>', `/bookings/${booking.json('id')}`, { token: accessToken });
  }
}

function refresh(session) {
  const body = { refreshToken: session.refreshToken };
  const response = send('POST /auth/refresh', '/auth/refresh', { body });
  accessToken = response.status === 200 ? response.json('accessToken') : accessToken || session.accessToken;
}

function send(route, path, request) {
  const start = Date.now();
  const response = call(route.split(' ')[0], path, { ...request, route });
  const end = Date.now();
  if (response.status === 0 && response.body.includes('context canceled')) {
    return response;
  }
  const worked = response.status === 200;
  const window = String(Math.floor((start - exec.scenario.startTime) / 1000 / WINDOW_SECONDS));
  failed.add(!worked, { route });
  if (worked) {
    time.add(end - start, { route });
    successTimes.add(start, { window });
  } else {
    failureTimes.add(start, { window });
    failureTimes.add(end, { window });
    console.error(`${clock(start)} ${route} failed after ${end - start} ms: ${describe(response)}`);
  }
  return response;
}

function call(method, path, { body, token, route = 'test user' } = {}) {
  const headers = {};
  if (body) {
    headers['Content-Type'] = 'application/json';
  }
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  try {
    return http.request(method, `${baseUrl}${path}`, body ? JSON.stringify(body) : null, {
      headers,
      tags: { name: route },
      timeout: '10s',
      throw: true,
    });
  } catch (error) {
    return { status: 0, body: error.message.replace(/^\w+ "[^"]*": /, '') };
  }
}

function describe({ status, body }) {
  return `status ${status}, ${body}`.replaceAll(host, 'the app').replace(/\s+/g, ' ').slice(0, 200);
}

function numbers(metrics, tag) {
  const { passes: failures, fails: successes } = metrics[`failed${tag}`].values;
  const times = metrics[`time${tag}`] ? metrics[`time${tag}`].values : {};
  const requests = failures + successes;
  return {
    requests,
    failures,
    failedPercent: requests ? Number(((100 * failures) / requests).toPrecision(3)) : 0,
    p95Ms: successes ? round(times['p(95)'], 0) : null,
    p99Ms: successes ? round(times['p(99)'], 0) : null,
  };
}

function longestFailure(metrics) {
  let longest = null;
  let current = null;
  for (let window = 0; window < windows; window++) {
    const { count, min, max } = metrics[`failure_times{window:${window}}`].values;
    if (!count) {
      continue;
    }
    if (current && min - current.end <= WINDOW_SECONDS * 1000) {
      current.end = Math.max(current.end, max);
      current.failures += count / 2;
    } else {
      current = { start: min, end: max, failures: count / 2 };
    }
    if (!longest || current.end - current.start > longest.end - longest.start) {
      longest = current;
    }
  }
  return (
    longest && {
      start: new Date(longest.start).toISOString(),
      end: new Date(longest.end).toISOString(),
      seconds: round((longest.end - longest.start) / 1000, 1),
      requests: longest.failures + successesBetween(metrics, longest.start, longest.end),
      failures: longest.failures,
    }
  );
}

function successesBetween(metrics, start, end) {
  let successes = 0;
  for (let window = 0; window < windows; window++) {
    const { count, min, max } = metrics[`success_times{window:${window}}`].values;
    const overlap = Math.min(end, max) - Math.max(start, min);
    if (overlap > 0) {
      successes += (count * overlap) / (max - min);
    }
  }
  return Math.round(successes);
}

function report(summary) {
  const rows = [
    ['', 'requests', 'failures', 'failure rate', 'p95', 'p99'],
    ...ROUTES.map((route) => row(route, summary.routes[route])),
    row('All', summary),
  ];
  const widths = rows[0].map((_, column) => Math.max(...rows.map((cells) => cells[column].length)));
  const table = rows.map((cells) =>
    cells.map((cell, column) => (column ? cell.padStart(widths[column]) : cell.padEnd(widths[column]))).join('  '),
  );

  const lines = ['', ...table, '', 'p95 and p99 are for the requests that worked and include connecting.'];
  if (summary.longestFailure) {
    const { start, end, seconds, requests, failures } = summary.longestFailure;
    lines.push(
      `The longest stretch of failures took ${seconds} seconds, from ${clock(start)} to ${clock(end)}, and ${failures} of about ${count(requests, 'request')} in it failed.`,
    );
  } else {
    lines.push('No request failed.');
  }
  if (summary.skippedVisits) {
    lines.push(`${count(summary.skippedVisits, 'visit')} couldn't start because k6 ran out of virtual users.`);
  }
  lines.push(`These numbers are also in ${summaryFile}.`);
  return lines.join('\n');
}

function row(name, { requests, failures, failedPercent, p95Ms, p99Ms }) {
  const ms = (value) => (value === null ? '-' : `${value} ms`);
  return [name, String(requests), String(failures), `${failedPercent}%`, ms(p95Ms), ms(p99Ms)];
}

function count(number, noun) {
  return `${number} ${noun}${number === 1 ? '' : 's'}`;
}

function pick(items) {
  return items[Math.floor(Math.random() * items.length)];
}

function clock(moment) {
  return new Date(moment).toTimeString().slice(0, 8);
}

function round(value, digits) {
  return Number(value.toFixed(digits));
}

function toSeconds(text) {
  const units = { d: 86400, h: 3600, m: 60, s: 1, ms: 0.001, '': 0.001 };
  return Array.from(text.matchAll(/([\d.]+)(ms|[dhms]|$)/g)).reduce((total, [, amount, unit]) => total + amount * units[unit], 0);
}

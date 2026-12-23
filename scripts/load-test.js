import http from 'k6/http';
import { check, fail } from 'k6';

const baseUrl = __ENV.BASE_URL;
const duration = __ENV.DURATION || '1h';
const rate = Number(__ENV.RATE || 5);
const timeout = '10s';

export const options = {
  noVUConnectionReuse: true,
  scenarios: {
    browse: {
      executor: 'constant-arrival-rate',
      exec: 'browse',
      rate,
      duration,
      preAllocatedVUs: 50,
      maxVUs: 500,
    },
    book: {
      executor: 'constant-arrival-rate',
      exec: 'book',
      rate: 1,
      duration,
      preAllocatedVUs: 10,
      maxVUs: 50,
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
};

export function setup() {
  const name = `load-test-${Date.now()}`;
  const user = { email: `${name}@example.com`, password: `Aa1!${crypto.randomUUID()}` };
  post('/auth/register', { username: name, ...user });
  const login = post('/auth/login', user);
  if (!ok(login)) fail('The test user could not log in');
  const { refreshToken } = login.json();

  const events = http.get(`${baseUrl}/events`).json();
  events.sort((a, b) => b.seatsAvailable - a.seatsAvailable);
  return { refreshToken, eventId: events[0].id };
}

export function browse({ eventId }) {
  for (const path of ['/', '/events', `/event/${eventId}`, `/events/${eventId}`]) {
    check(http.get(`${baseUrl}${path}`, { timeout }), { [`GET ${path}`]: ok });
  }
}

export function book({ refreshToken, eventId }) {
  const login = post('/auth/refresh', { refreshToken });
  if (!check(login, { 'refresh the login': ok })) return;

  const headers = { Authorization: `Bearer ${login.json('accessToken')}` };
  const booking = post('/bookings', { eventId, quantity: 1 }, headers);
  if (!check(booking, { 'book a seat': ok })) return;

  const url = http.url`${baseUrl}/bookings/${booking.json('id')}`;
  check(http.del(url, null, { headers, timeout }), { 'cancel the booking': ok });
}

function post(path, body, headers = {}) {
  return http.post(`${baseUrl}${path}`, JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json', ...headers },
    timeout,
  });
}

function ok(response) {
  return response.status === 200;
}

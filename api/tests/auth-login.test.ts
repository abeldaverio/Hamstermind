import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { verifyToken } from '../src/auth/token.js';
import { db } from '../src/db.js';

/** Real database, same prefix-cleanup contract as tests/auth-register.test.ts. */
const EMAIL_PREFIX = 'login-test-';
const PSEUDO_PREFIX = 'logintest';

const PASSWORD = 'password1';
const EMAIL = `${EMAIL_PREFIX}ok@example.test`;
const PSEUDO = `${PSEUDO_PREFIX}-ok`;

const app = createApp({ mock: false });

const post = (path: string, body: unknown) =>
  app.request(path, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });

const login = (body: unknown) => post('/auth/login', body);

async function wipe() {
  await db
    .deleteFrom('user')
    .where((eb) =>
      eb.or([
        eb('email', 'like', `${EMAIL_PREFIX}%`),
        eb('pseudo', 'like', `${PSEUDO_PREFIX}%`),
      ]),
    )
    .execute();
}

/** The account every test here logs into. Created through the real 4.1 endpoint. */
let registeredId = '';

beforeAll(async () => {
  await wipe();
  const res = await post('/auth/register', { email: EMAIL, pseudo: PSEUDO, password: PASSWORD });
  expect(res.status).toBe(201);
  registeredId = ((await res.json()) as { user: { id: string } }).user.id;
});

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('POST /auth/login', () => {
  it('returns 200 and the same shape as register for valid credentials', async () => {
    const res = await login({ email: EMAIL, password: PASSWORD });
    expect(res.status).toBe(200);

    const body = (await res.json()) as { token: string; user: Record<string, unknown> };
    expect(Object.keys(body).sort()).toEqual(['token', 'user']);
    expect(Object.keys(body.user).sort()).toEqual(['email', 'id', 'pseudo']);
    expect(body.user).toEqual({ id: registeredId, pseudo: PSEUDO, email: EMAIL });

    const claims = await verifyToken(body.token);
    expect(claims.id).toBe(registeredId);
  });

  it('hands out a token the middleware accepts, with no re-registration', async () => {
    // GET /me is issue 4.3; the check available here is that the token gets
    // past the middleware — 401 without it, the router's 404 with it.
    const { token } = (await (await login({ email: EMAIL, password: PASSWORD })).json()) as {
      token: string;
    };
    expect((await app.request('/me')).status).toBe(401);
    expect(
      (await app.request('/me', { headers: { authorization: `Bearer ${token}` } })).status,
    ).toBe(404);
  });

  it('leaks nothing: no password_hash, no argon2 prefix in the 200', async () => {
    const raw = await (await login({ email: EMAIL, password: PASSWORD })).text();
    expect(raw).not.toContain('password_hash');
    expect(raw).not.toContain('$argon2');
    expect(raw).not.toContain(PASSWORD);
  });

  it('answers 401 INVALID_CREDENTIALS for a wrong password', async () => {
    const res = await login({ email: EMAIL, password: 'not-the-password' });
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });
  });

  it('answers an unknown email with the identical body, byte for byte', async () => {
    const wrongPassword = await login({ email: EMAIL, password: 'not-the-password' });
    const unknownEmail = await login({
      email: `${EMAIL_PREFIX}ghost@example.test`,
      password: PASSWORD,
    });

    expect(unknownEmail.status).toBe(wrongPassword.status);
    // Byte for byte: a different code, a different message or even a different
    // field order would let an attacker enumerate the accounts that exist.
    expect(await unknownEmail.text()).toBe(await wrongPassword.text());
  });

  it('singles out neither field in the message', async () => {
    const body = (await (await login({ email: EMAIL, password: 'nope' })).json()) as {
      message: string;
    };
    const message = body.message.toLowerCase();

    // "Email or password is incorrect" names both fields on purpose — that is
    // the non-disclosing wording. What must never appear is a phrase that
    // points at ONE of them, which is the same oracle as two error codes.
    for (const leak of [
      'no such',
      'not found',
      'unknown email',
      'no account',
      'does not exist',
      'wrong password',
      'incorrect password',
      'invalid password',
    ]) {
      expect(message, leak).not.toContain(leak);
    }
    expect(message).toContain('email');
    expect(message).toContain('password');
  });

  it('spends the same work on an unknown email as on a wrong password', async () => {
    // A timing guard for the DUMMY_HASH path, not a benchmark: the tolerance is
    // deliberately huge. Returning early on an unknown email makes that path a
    // single SELECT (~1 ms) against argon2's ~50 ms, which is measurable from
    // outside and gives away which accounts exist. Both paths must hash.
    const time = async (body: unknown) => {
      const started = performance.now();
      await login(body);
      return performance.now() - started;
    };

    await time({ email: EMAIL, password: 'warmup' });
    const wrongPassword = await time({ email: EMAIL, password: 'nope' });
    const unknownEmail = await time({
      email: `${EMAIL_PREFIX}ghost2@example.test`,
      password: 'nope',
    });

    expect(unknownEmail).toBeGreaterThan(wrongPassword / 4);
  });

  it('rejects a body without a password, and a malformed email, with 422', async () => {
    for (const [label, body] of [
      ['no password', { email: EMAIL }],
      ['empty password', { email: EMAIL, password: '' }],
      ['no email', { password: PASSWORD }],
      ['malformed email', { email: 'nope', password: PASSWORD }],
    ] as [string, unknown][]) {
      const res = await login(body);
      expect(res.status, label).toBe(422);
      expect(await res.json(), label).toMatchObject({ code: 'VALIDATION_ERROR' });
    }
  });

  it('is case-insensitive on the email, matching what register stored', async () => {
    const res = await login({ email: EMAIL.toUpperCase(), password: PASSWORD });
    expect(res.status).toBe(200);
  });

  it('is public: no Authorization header needed', async () => {
    const res = await login({ email: EMAIL, password: PASSWORD });
    expect(res.status).toBe(200);
  });
});

import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { signToken, verifyToken } from '../src/auth/token.js';
import { db } from '../src/db.js';

/**
 * This suite hits the REAL database: registration is an insert, and the whole
 * point of the ticket is that Postgres — not a `select` — decides uniqueness.
 * `docker compose up -d db` has to be running, same as tests/db.test.ts.
 *
 * Every row these tests create carries one of the two prefixes below, and
 * afterAll deletes by prefix. A row that escapes cleanup does not fail this
 * run, it fails the NEXT one with EMAIL_TAKEN in a test that was checking
 * something else entirely — so nothing here may invent an email or a pseudo
 * that the prefixes do not cover.
 */
const EMAIL_PREFIX = 'reg-test-';
const PSEUDO_PREFIX = 'regtest';

const email = (name: string) => `${EMAIL_PREFIX}${name}@example.test`;
const pseudo = (name: string) => `${PSEUDO_PREFIX}-${name}`;

const app = createApp({ mock: false });

const register = (body: unknown) =>
  app.request('/auth/register', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });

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

beforeAll(wipe);

afterAll(async () => {
  await wipe();
  await db.destroy();
});

describe('POST /auth/register', () => {
  it('creates the account and returns 201 with a usable token', async () => {
    const res = await register({
      email: email('ok'),
      pseudo: pseudo('ok'),
      password: 'password1',
    });
    expect(res.status).toBe(201);

    const body = (await res.json()) as { token: string; user: Record<string, unknown> };
    expect(Object.keys(body).sort()).toEqual(['token', 'user']);
    expect(Object.keys(body.user).sort()).toEqual(['email', 'id', 'pseudo']);
    expect(body.user.email).toBe(email('ok'));
    expect(body.user.pseudo).toBe(pseudo('ok'));

    // The token is signed by the real signToken, so the middleware accepts it:
    // `sub` is the id that was just inserted, with no login round trip.
    const claims = await verifyToken(body.token);
    expect(claims.id).toBe(body.user.id);
    expect(claims.pseudo).toBe(pseudo('ok'));

    const row = await db
      .selectFrom('user')
      .selectAll()
      .where('email', '=', email('ok'))
      .executeTakeFirstOrThrow();
    expect(row.id).toBe(body.user.id);
  });

  it('stores an argon2 hash and never the password that was sent', async () => {
    await register({ email: email('hash'), pseudo: pseudo('hash'), password: 'password1' });

    const row = await db
      .selectFrom('user')
      .select('password_hash')
      .where('email', '=', email('hash'))
      .executeTakeFirstOrThrow();

    expect(row.password_hash.startsWith('$argon2')).toBe(true);
    expect(row.password_hash).not.toContain('password1');
    // ~95 characters, and the column is VARCHAR(255).
    expect(row.password_hash.length).toBeLessThanOrEqual(255);
  });

  it('leaves no password nor password_hash key in the response', async () => {
    const res = await register({
      email: email('leak'),
      pseudo: pseudo('leak'),
      password: 'password1',
    });
    const raw = await res.text();
    expect(raw).not.toContain('password_hash');
    expect(raw).not.toContain('"password"');
    expect(raw).not.toContain('password1');
    expect(raw).not.toContain('$argon2');
  });

  it('lets the database apply pack_credit, last_accrual_at and created_at', async () => {
    await register({ email: email('defaults'), pseudo: pseudo('def'), password: 'password1' });

    const row = await db
      .selectFrom('user')
      .select(['pack_credit', 'last_accrual_at', 'created_at', 'showcase_title'])
      .where('email', '=', email('defaults'))
      .executeTakeFirstOrThrow();

    expect(typeof row.pack_credit).toBe('number');
    expect(row.last_accrual_at).toBeInstanceOf(Date);
    expect(row.created_at).toBeInstanceOf(Date);
    expect(row.showcase_title).toBeNull();
  });

  it('answers 409 EMAIL_TAKEN when the same request is replayed', async () => {
    const body = { email: email('dup'), pseudo: pseudo('dup'), password: 'password1' };
    expect((await register(body)).status).toBe(201);

    const res = await register(body);
    expect(res.status).toBe(409);
    expect(Object.keys((await res.clone().json()) as object).sort()).toEqual(['code', 'message']);
    expect(await res.json()).toMatchObject({ code: 'EMAIL_TAKEN' });
  });

  it('answers 409 PSEUDO_TAKEN for a free email and a taken pseudo', async () => {
    await register({ email: email('p1'), pseudo: pseudo('shared'), password: 'password1' });

    const res = await register({
      email: email('p2'),
      pseudo: pseudo('shared'),
      password: 'password1',
    });
    expect(res.status).toBe(409);
    expect(await res.json()).toMatchObject({ code: 'PSEUDO_TAKEN' });
  });

  it('tells the two conflicts apart rather than reporting one for both', async () => {
    // Both fields clash at once. Whichever constraint Postgres reports, the
    // answer must be one of the two specific codes and never a 500: B's form
    // cannot mark a field from INTERNAL_ERROR.
    const body = { email: email('dup'), pseudo: pseudo('dup'), password: 'password1' };
    const res = await register(body);
    expect(res.status).toBe(409);
    const { code } = (await res.json()) as { code: string };
    expect(['EMAIL_TAKEN', 'PSEUDO_TAKEN']).toContain(code);
  });

  it('rejects a short password, a malformed email and an unusable pseudo with 422', async () => {
    const cases: [string, unknown][] = [
      ['short password', { email: email('v1'), pseudo: pseudo('v1'), password: 'abc' }],
      ['malformed email', { email: 'not-an-email', pseudo: pseudo('v2'), password: 'password1' }],
      ['pseudo too short', { email: email('v3'), pseudo: 'ab', password: 'password1' }],
      // A pseudo is a path segment: a space or a slash would make
      // GET /users/{pseudo} unreachable for that account.
      ['pseudo with a space', { email: email('v4'), pseudo: 'a b c', password: 'password1' }],
      ['pseudo with a slash', { email: email('v5'), pseudo: 'a/b/c', password: 'password1' }],
      ['pseudo with a dot', { email: email('v6'), pseudo: 'a.b.c', password: 'password1' }],
      ['pseudo too long', { email: email('v7'), pseudo: 'a'.repeat(25), password: 'password1' }],
      ['missing pseudo', { email: email('v8'), password: 'password1' }],
    ];

    for (const [label, body] of cases) {
      const res = await register(body);
      expect(res.status, label).toBe(422);
      expect(await res.json(), label).toMatchObject({ code: 'VALIDATION_ERROR' });
    }

    // None of them wrote a row.
    const rows = await db
      .selectFrom('user')
      .select('email')
      .where('email', 'like', `${EMAIL_PREFIX}v%`)
      .execute();
    expect(rows).toEqual([]);
  });

  it('stores the email and the pseudo in lowercase, so neither is case-sensitive', async () => {
    const res = await register({
      email: `${EMAIL_PREFIX}CASE@Example.Test`,
      pseudo: `${PSEUDO_PREFIX}-MiXeD`,
      password: 'password1',
    });
    expect(res.status).toBe(201);
    const body = (await res.json()) as { user: { pseudo: string; email: string } };
    expect(body.user.pseudo).toBe(`${PSEUDO_PREFIX}-mixed`);
    expect(body.user.email).toBe(`${EMAIL_PREFIX}case@example.test`);

    // And the differently-cased variant is now taken, which a case-sensitive
    // UNIQUE would have allowed through as a second account.
    const again = await register({
      email: `${EMAIL_PREFIX}case@example.test`,
      pseudo: `${PSEUDO_PREFIX}-mixed`,
      password: 'password1',
    });
    expect(again.status).toBe(409);
  });

  it('is public: it answers without an Authorization header', async () => {
    // The middleware runs on '*', so a route missing from the allowlist would
    // 401 here instead of validating the body.
    const res = await register({ email: 'nope', pseudo: 'nope', password: 'x' });
    expect(res.status).toBe(422);
  });

  it('hands out a token the middleware accepts on a protected path', async () => {
    // GET /me is issue 4.3 and still unimplemented, so the proof available
    // today is that the token gets PAST the middleware: 401 without it, 404
    // from the router with it. The "works on GET /me" criterion of this ticket
    // is finished by 4.3, not here.
    const res = await register({ email: email('mw'), pseudo: pseudo('mw'), password: 'password1' });
    const { token } = (await res.json()) as { token: string };

    expect((await app.request('/me')).status).toBe(401);
    const authed = await app.request('/me', { headers: { authorization: `Bearer ${token}` } });
    expect(authed.status).toBe(404);
  });

  it('does not accept a token as a way to skip validation', async () => {
    const token = await signToken({ id: crypto.randomUUID(), pseudo: 'someone' });
    const res = await app.request('/auth/register', {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
      body: JSON.stringify({ email: 'bad', pseudo: 'x', password: 'y' }),
    });
    expect(res.status).toBe(422);
  });
});

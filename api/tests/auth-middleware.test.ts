import { SignJWT, decodeJwt } from 'jose';
import { describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';
import { signToken, verifyToken } from '../src/auth/token.js';
import { ErrorSchema } from '../src/errors.js';
import { isPublic } from '../src/middleware/auth.js';

const USER = { id: '7c9e6679-7425-40de-944b-e07fc1f90ae7', pseudo: 'gauthier' };

/** An app with one protected throwaway route, wired exactly like the real one. */
function fixture() {
  const app = createApp();
  // `c.get('user')` is typed AuthUser here, not any — that typing is itself
  // part of the acceptance criteria, and tsconfig.test.json typechecks it.
  app.get('/test/whoami', (c) => c.json(c.get('user')));
  return app;
}

const bearer = async (token?: string) => ({
  headers: { authorization: `Bearer ${token ?? (await signToken(USER))}` },
});

const forge = (claims: Record<string, unknown>, secret: Uint8Array, exp: string | number) =>
  new SignJWT(claims)
    .setProtectedHeader({ alg: 'HS256' })
    .setSubject(USER.id)
    .setIssuedAt()
    .setExpirationTime(exp)
    .sign(secret);

const realSecret = () => new TextEncoder().encode(process.env.JWT_SECRET);

describe('the JWT middleware', () => {
  it('401s a protected route with no Authorization header', async () => {
    const res = await fixture().request('/test/whoami');
    expect(res.status).toBe(401);
    const body = (await res.json()) as Record<string, unknown>;
    expect(Object.keys(body).sort()).toEqual(['code', 'message']);
    expect(body.code).toBe('INVALID_CREDENTIALS');
    expect(ErrorSchema.safeParse(body).success).toBe(true);
  });

  it('401s a header that is not a Bearer token', async () => {
    const app = fixture();
    for (const header of ['anything-at-all', 'Basic dXNlcjpwYXNz', 'Bearer', 'Bearer ']) {
      const res = await app.request('/test/whoami', { headers: { authorization: header } });
      expect(res.status, header).toBe(401);
    }
  });

  it('401s a syntactically valid token that is not a real one', async () => {
    const res = await fixture().request('/test/whoami', await bearer('a.b.c'));
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });
  });

  it('401s a token signed with a different secret, never 500', async () => {
    const other = new TextEncoder().encode('a-completely-different-secret-of-32-chars');
    const token = await forge({ pseudo: USER.pseudo }, other, '30d');
    const res = await fixture().request('/test/whoami', await bearer(token));
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });
  });

  it('401s an expired token', async () => {
    // 1 h in the past: jose's clock tolerance is 0 by default, so this is expired.
    const past = Math.floor(Date.now() / 1000) - 3600;
    const token = await forge({ pseudo: USER.pseudo }, realSecret(), past);
    const res = await fixture().request('/test/whoami', await bearer(token));
    expect(res.status).toBe(401);
    expect(await res.json()).toMatchObject({ code: 'INVALID_CREDENTIALS' });
  });

  it('401s a token whose payload has no pseudo', async () => {
    const token = await forge({}, realSecret(), '30d');
    const res = await fixture().request('/test/whoami', await bearer(token));
    expect(res.status).toBe(401);
  });

  it('passes a valid token through and exposes the user on the context', async () => {
    const res = await fixture().request('/test/whoami', await bearer());
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ id: USER.id, pseudo: USER.pseudo });
  });

  it('accepts a lowercase "bearer" scheme', async () => {
    // RFC 7235 makes the scheme case-insensitive. Rejecting it would be a 401
    // that no client-side log explains.
    const token = await signToken(USER);
    const res = await fixture().request('/test/whoami', {
      headers: { authorization: `bearer ${token}` },
    });
    expect(res.status).toBe(200);
  });

  it('leaves the public routes open', async () => {
    const app = fixture();
    for (const [path, init] of [
      ['/health', {}],
      ['/health/db', {}],
      ['/openapi.json', {}],
      ['/users/gauthier', {}],
      ['/auth/login', { method: 'POST' }],
      ['/auth/register', { method: 'POST' }],
    ] as [string, RequestInit][]) {
      const res = await app.request(path, init);
      expect(res.status, `${init.method ?? 'GET'} ${path}`).not.toBe(401);
    }
  });

  it('protects by default: a route added later needs no registration to be covered', async () => {
    // The whole point of allowlisting instead of listing protected prefixes.
    const app = createApp();
    app.get('/test/added-after-the-middleware', (c) => c.json({ ok: true }));
    const res = await app.request('/test/added-after-the-middleware');
    expect(res.status).toBe(401);
  });

  it('401s an unknown path without a token, and 404s it with one', async () => {
    const app = fixture();
    expect((await app.request('/does-not-exist')).status).toBe(401);
    const res = await app.request('/does-not-exist', await bearer());
    expect(res.status).toBe(404);
    expect(await res.json()).toMatchObject({ code: 'NOT_FOUND' });
  });

  it('matches public routes on the method too', () => {
    expect(isPublic('POST', '/auth/login')).toBe(true);
    expect(isPublic('GET', '/auth/login')).toBe(false);
    expect(isPublic('GET', '/users/gauthier')).toBe(true);
    // Not a public route: only one segment after /users is.
    expect(isPublic('GET', '/users/gauthier/collection')).toBe(false);
    expect(isPublic('GET', '/me')).toBe(false);
    expect(isPublic('GET', '/docs')).toBe(true);
    expect(isPublic('GET', '/docs/swagger-ui.css')).toBe(true);
    expect(isPublic('GET', '/hamsters')).toBe(false);
  });

  it('signs exactly sub, pseudo, iat and exp — nothing else', async () => {
    const payload = decodeJwt(await signToken(USER));
    expect(Object.keys(payload).sort()).toEqual(['exp', 'iat', 'pseudo', 'sub']);
    expect(payload.sub).toBe(USER.id);
    expect(payload.pseudo).toBe(USER.pseudo);
  });

  it('issues a token valid for 30 days', async () => {
    const { iat, exp } = decodeJwt(await signToken(USER));
    expect(exp! - iat!).toBe(30 * 24 * 3600);
  });

  it('round-trips through verifyToken', async () => {
    await expect(verifyToken(await signToken(USER))).resolves.toEqual(USER);
  });

  it('never returns a 403: there are no roles in this project', async () => {
    // B codes one branch for 401 (log out). A 403 would be a dead branch.
    const app = fixture();
    for (const init of [{}, await bearer('a.b.c'), await bearer()]) {
      const res = await app.request('/test/whoami', init);
      expect(res.status).not.toBe(403);
    }
  });
});

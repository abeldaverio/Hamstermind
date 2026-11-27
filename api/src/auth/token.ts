import { SignJWT, jwtVerify } from 'jose';
import { apiError } from '../errors.js';
import { env } from '../env.js';

/**
 * Token lifetime. 30 days, decided in issue 3.6: there is no refresh token in
 * scope, and making a player log in again every week on a school project is
 * pure friction. A token that expires mid-session is handled on the app side
 * (issue 4.8), not here.
 */
export const TOKEN_TTL = '30d';

/** HS256, pinned. Verification must never accept an algorithm we do not issue. */
const ALG = 'HS256';

/** jose wants bytes. Passing the string straight in throws on first use, not at startup. */
const secret = new TextEncoder().encode(env.JWT_SECRET);

/**
 * What a verified token gives a handler. Nothing more goes in the payload: a
 * JWT is readable by anyone holding it, and a mutable value (pack_credit,
 * email) baked into a token is wrong the moment after it is signed.
 */
export type AuthUser = {
  id: string;
  pseudo: string;
};

export async function signToken(user: AuthUser): Promise<string> {
  return new SignJWT({ pseudo: user.pseudo })
    .setProtectedHeader({ alg: ALG })
    .setSubject(user.id)
    .setIssuedAt()
    .setExpirationTime(TOKEN_TTL)
    .sign(secret);
}

/**
 * Verifies signature, expiry and payload shape.
 *
 * Throws `ApiError(INVALID_CREDENTIALS)` — never lets a jose rejection escape.
 * jose rejects with a different error per cause (bad signature, expired,
 * malformed), and any one of them reaching `app.onError` would come out as a
 * 500: the Android client would see a server outage where it should see
 * "please log in again".
 */
export async function verifyToken(raw: string): Promise<AuthUser> {
  let payload: Record<string, unknown>;
  try {
    ({ payload } = await jwtVerify(raw, secret, { algorithms: [ALG] }));
  } catch {
    throw apiError('INVALID_CREDENTIALS', 'Invalid or expired token.');
  }

  const { sub, pseudo } = payload;
  if (typeof sub !== 'string' || typeof pseudo !== 'string') {
    // A token we signed ourselves always has both. Getting here means either a
    // forgery that happens to verify (impossible) or a token issued by an older
    // version of this code — treat it as a token to throw away.
    throw apiError('INVALID_CREDENTIALS', 'Invalid or expired token.');
  }

  return { id: sub, pseudo };
}

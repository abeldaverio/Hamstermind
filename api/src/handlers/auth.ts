import { randomUUID } from 'node:crypto';
import type { App } from '../app.js';
import { hashPassword, verifyPassword } from '../auth/password.js';
import { signToken } from '../auth/token.js';
import { db } from '../db.js';
import { apiError } from '../errors.js';
import { normaliseEmail, normalisePseudo } from '../schemas/identity.js';
import { loginRoute, registerRoute } from '../routes/auth.js';

/** Postgres `unique_violation`. */
const UNIQUE_VIOLATION = '23505';

type UniqueViolation = { code: string; constraint?: string | undefined };

/**
 * `pg` errors arrive as plain objects as far as the type system is concerned,
 * and Kysely passes the driver's error through untouched. Narrowing by hand
 * rather than by `instanceof DatabaseError` keeps this working whichever of the
 * two copies of `pg` the error came from.
 */
function isUniqueViolation(err: unknown): err is UniqueViolation {
  return (
    typeof err === 'object' &&
    err !== null &&
    (err as { code?: unknown }).code === UNIQUE_VIOLATION
  );
}

/**
 * A real argon2id hash of a random string nobody holds, verified against when
 * the email does not exist.
 *
 * Without it the two failure paths cost different amounts of time: an unknown
 * email is one SELECT (~1 ms) while a wrong password is a SELECT plus an argon2
 * verification (~50 ms). That difference is measurable from outside and is an
 * account-enumeration oracle just as plainly as two different error codes would
 * be. Both paths now run exactly one verification.
 *
 * Hardcoded rather than hashed at startup: hashing on boot spends the same
 * ~50 ms on every process start for a value that never changes, and the hash of
 * a random secret is not itself a secret.
 */
const DUMMY_HASH =
  '$argon2id$v=19$m=19456,t=2,p=1$YrXNJ6970wXYsXcX1IXQzA$B7rC/8fCcrgqp5jULq7nFe6nr7YUvB6n7S7A/04sFM8';

export function mountAuthHandlers(app: App): void {
  app.openapi(registerRoute, async (c) => {
    const body = c.req.valid('json');

    const user = {
      // The column is `UUID NOT NULL` with NO DEFAULT, so the id is generated
      // here. `pack_credit`, `last_accrual_at` and `created_at` DO have
      // defaults and are deliberately not written: writing them by hand would
      // put the accrual clock of issue 5.2 under the control of this handler.
      id: randomUUID(),
      email: normaliseEmail(body.email),
      pseudo: normalisePseudo(body.pseudo),
      password_hash: await hashPassword(body.password),
    };

    try {
      await db.insertInto('user').values(user).execute();
    } catch (err) {
      /**
       * No `select` before the `insert`.
       *
       * Checking uniqueness first leaves a window in which two simultaneous
       * registrations with the same email both pass the check and one of them
       * gets a 500. The unique constraint is the guarantee; this translates its
       * rejection. The CONSTRAINT NAME is the only thing that says which field
       * clashed, and B's form (issue 4.6) needs that to know which input to
       * mark — a generic "already taken" leaves it unable to.
       */
      if (isUniqueViolation(err)) {
        if (err.constraint === 'user_pseudo_unique') throw apiError('PSEUDO_TAKEN');
        if (err.constraint === 'user_email_unique') throw apiError('EMAIL_TAKEN');
      }
      throw err;
    }

    // Built field by field, never by spreading `user`: a spread would ship
    // `password_hash` to the client the day a column is added to that object.
    return c.json(
      {
        token: await signToken({ id: user.id, pseudo: user.pseudo }),
        user: { id: user.id, pseudo: user.pseudo, email: user.email },
      },
      201,
    );
  });

  app.openapi(loginRoute, async (c) => {
    const body = c.req.valid('json');

    const user = await db
      .selectFrom('user')
      // Never selectAll(): password_hash is needed here and must not be one
      // spread away from the response.
      .select(['id', 'pseudo', 'email', 'password_hash'])
      .where('email', '=', normaliseEmail(body.email))
      .executeTakeFirst();

    /**
     * One verification on both paths, and ONE error for both.
     *
     * `verify()` takes (hash, password) in that order — swapped, it throws on
     * every call and a wrong password comes out as a 500 instead of a 401.
     *
     * An unknown email and a wrong password answer the same code with the same
     * message: anything that tells them apart, including the response time
     * (hence DUMMY_HASH), lets an attacker enumerate the accounts that exist.
     */
    const ok = await verifyPassword(user?.password_hash ?? DUMMY_HASH, body.password);
    if (user === undefined || !ok) throw apiError('INVALID_CREDENTIALS');

    return c.json(
      {
        token: await signToken({ id: user.id, pseudo: user.pseudo }),
        // Field by field, the same three as register: B deserialises both
        // responses into one Kotlin AuthResponse.
        user: { id: user.id, pseudo: user.pseudo, email: user.email },
      },
      200,
    );
  });
}

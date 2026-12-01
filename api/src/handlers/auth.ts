import { randomUUID } from 'node:crypto';
import type { App } from '../app.js';
import { hashPassword } from '../auth/password.js';
import { signToken } from '../auth/token.js';
import { db } from '../db.js';
import { apiError } from '../errors.js';
import { normaliseEmail, normalisePseudo } from '../schemas/identity.js';
import { registerRoute } from '../routes/auth.js';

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
}

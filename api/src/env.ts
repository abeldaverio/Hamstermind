import { z } from 'zod';

/**
 * Environment configuration, validated once at startup.
 *
 * The point of failing fast here: signing JWTs with an `undefined` secret works
 * perfectly well and only shows up as "nobody can log in any more" in Phase 1,
 * far from its cause.
 */
export const EnvSchema = z.object({
  DATABASE_URL: z.url(),

  // 32 characters minimum. A short secret is a brute-forceable secret, and the
  // placeholder in .env.example is deliberately long enough to pass.
  JWT_SECRET: z.string().min(32, 'must be at least 32 characters long'),

  // Delay before one booster credit accrues. Coercion is not optional:
  // environment variables are always strings, and without it this would be
  // "30000", which divides fine through JS coercion while breaking every strict
  // comparison downstream.
  PACK_INTERVAL_MS: z.coerce.number().int().positive().default(600_000),

  PORT: z.coerce.number().int().positive().default(3000),

  NODE_ENV: z.enum(['development', 'production', 'test']).default('development'),

  // MOCK=1 serves fixtures instead of touching Postgres, so B and C can work
  // while the real handlers are still being written.
  MOCK: z
    .string()
    .optional()
    .transform((v) => v === '1' || v === 'true'),
})
  // Impossible to enable by accident in production.
  .refine((e) => !(e.NODE_ENV === 'production' && e.MOCK), {
    message: 'MOCK cannot be enabled when NODE_ENV=production',
    path: ['MOCK'],
  });

export type Env = z.infer<typeof EnvSchema>;

/** Pure: no side effect, no exit. This is what the tests drive. */
export function parseEnv(raw: Record<string, string | undefined>) {
  return EnvSchema.safeParse(raw);
}

function reportAndExit(error: z.ZodError<unknown>): never {
  console.error('Invalid environment configuration:\n');
  for (const issue of error.issues) {
    const name = issue.path.join('.') || '(root)';
    console.error(`  - ${name}: ${issue.message}`);
  }
  console.error('\nCopy api/.env.example to api/.env and fill in the values.');
  // No degraded startup: the server must not listen in this state.
  process.exit(1);
}

const result = parseEnv(process.env);

export const env: Env = result.success ? result.data : reportAndExit(result.error);

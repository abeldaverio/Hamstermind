import { describe, expect, it } from 'vitest';
import { parseEnv } from '../src/env.js';

const valid = {
  DATABASE_URL: 'postgresql://root:root@localhost:5432/hamstermind_db',
  JWT_SECRET: 'a-secret-that-is-definitely-over-32-characters',
};

function issueNames(result: ReturnType<typeof parseEnv>): string[] {
  return result.success ? [] : result.error.issues.map((i) => i.path.join('.'));
}

describe('parseEnv', () => {
  it('accepts a minimal valid environment', () => {
    const result = parseEnv(valid);
    expect(result.success).toBe(true);
  });

  it('rejects a missing JWT_SECRET and names it', () => {
    const { DATABASE_URL } = valid;
    const result = parseEnv({ DATABASE_URL });
    expect(result.success).toBe(false);
    expect(issueNames(result)).toContain('JWT_SECRET');
  });

  it('rejects a JWT_SECRET shorter than 32 characters', () => {
    const result = parseEnv({ ...valid, JWT_SECRET: 'too-short' });
    expect(result.success).toBe(false);
    expect(issueNames(result)).toContain('JWT_SECRET');
  });

  it('rejects a DATABASE_URL that is not a URL', () => {
    const result = parseEnv({ ...valid, DATABASE_URL: 'not-a-url' });
    expect(result.success).toBe(false);
    expect(issueNames(result)).toContain('DATABASE_URL');
  });

  it('defaults PACK_INTERVAL_MS to 600000', () => {
    const result = parseEnv(valid);
    expect(result.success && result.data.PACK_INTERVAL_MS).toBe(600_000);
  });

  it('coerces PACK_INTERVAL_MS to a number, not a string', () => {
    const result = parseEnv({ ...valid, PACK_INTERVAL_MS: '30000' });
    expect(result.success).toBe(true);
    if (!result.success) return;
    expect(result.data.PACK_INTERVAL_MS).toBe(30_000);
    expect(typeof result.data.PACK_INTERVAL_MS).toBe('number');
  });

  it('defaults PORT to 3000 and NODE_ENV to development', () => {
    const result = parseEnv(valid);
    expect(result.success && result.data.PORT).toBe(3000);
    expect(result.success && result.data.NODE_ENV).toBe('development');
  });

  it('rejects an unknown NODE_ENV', () => {
    const result = parseEnv({ ...valid, NODE_ENV: 'staging' });
    expect(result.success).toBe(false);
    expect(issueNames(result)).toContain('NODE_ENV');
  });

  it('rejects a non-numeric PACK_INTERVAL_MS', () => {
    const result = parseEnv({ ...valid, PACK_INTERVAL_MS: 'soon' });
    expect(result.success).toBe(false);
  });

  it('rejects PACK_INTERVAL_MS=0, which would divide by zero in the accrual', () => {
    // `gained = floor(elapsed / interval)` is Infinity at 0, so the account
    // would be handed Infinity credits, clamped to the cap, forever. Refusing
    // to start is the only safe answer; `.positive()` is what does it.
    const result = parseEnv({ ...valid, PACK_INTERVAL_MS: '0' });
    expect(result.success).toBe(false);
    expect(issueNames(result)).toContain('PACK_INTERVAL_MS');
  });

  it('rejects a negative PACK_INTERVAL_MS', () => {
    const result = parseEnv({ ...valid, PACK_INTERVAL_MS: '-1000' });
    expect(result.success).toBe(false);
    expect(issueNames(result)).toContain('PACK_INTERVAL_MS');
  });
});

import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    // The tests import src/env.ts, which validates the environment and exits on
    // failure. Without these values the whole run would die on the first import
    // instead of reporting a test failure.
    env: {
      NODE_ENV: 'test',
      DATABASE_URL:
        process.env.DATABASE_URL ??
        'postgresql://root:root@localhost:5432/hamstermind_db',
      JWT_SECRET:
        process.env.JWT_SECRET ??
        'test-only-secret-long-enough-for-the-32-char-minimum',
    },
  },
});

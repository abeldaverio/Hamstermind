import { hash, verify } from '@node-rs/argon2';

/**
 * Password hashing, argon2id.
 *
 * The cost parameters are the library's defaults on purpose and are NOT pinned
 * here: every stored hash carries the parameters it was produced with in its
 * own `$argon2id$v=19$m=...,t=...,p=...` prefix, so `verify` keeps working on
 * old rows when the defaults move. Pinning them would freeze the cost at the
 * value that happened to be current the day this file was written.
 *
 * `@node-rs/argon2` is a NATIVE module. That is why api/Dockerfile is built on
 * `node:22` (glibc) and not on alpine, and why a musl base image fails at the
 * first registration rather than at build time.
 */
export async function hashPassword(plain: string): Promise<string> {
  return hash(plain);
}

/**
 * Returns false instead of throwing when `stored` is not a hash this library
 * can read. The caller answers INVALID_CREDENTIALS either way, and letting the
 * exception escape would turn a bad row — one written by an older version of
 * this code, or by hand in psql — into a 500 that looks like a server outage.
 */
export async function verifyPassword(stored: string, plain: string): Promise<boolean> {
  try {
    return await verify(stored, plain);
  } catch {
    return false;
  }
}

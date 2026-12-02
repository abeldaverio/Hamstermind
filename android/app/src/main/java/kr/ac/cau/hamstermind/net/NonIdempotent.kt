package kr.ac.cau.hamstermind.net

/**
 * Marks an endpoint that must reach the server AT MOST ONCE per call:
 * POST /me/packs/open, which spends a credit (#40).
 *
 * Such a call goes through a variant of the client that:
 * - always opens a fresh connection, never a pooled one, so a failure is a
 *   real network failure and not a race with the server's keep-alive timeout;
 * - never lets OkHttp replay it (`retryOnConnectionFailure = false`): a
 *   replayed opening is a second credit spent on a pack the player thinks is
 *   the first;
 * - waits longer (30 s instead of 12): a short timeout on a call that
 *   succeeds server-side is exactly how a response gets lost.
 *
 * Everything else keeps the shared defaults. Never add a generic retry
 * interceptor to `net/`: it would retry these too.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class NonIdempotent

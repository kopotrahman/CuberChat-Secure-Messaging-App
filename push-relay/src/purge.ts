import { deleteByNames, findExpired } from "./firestore";
import type { Env } from "./env";

/**
 * Replaces the Firestore TTL policy (which needs a billing account): deletes
 * documents whose `expireAt` has passed. Runs from the cron trigger.
 */
const COLLECTIONS = ["messages", "calls", "candidates"] as const;
const BATCH = 300;
/** Bounds one run so it stays far below the free plan's CPU/subrequest limits. */
const MAX_BATCHES_PER_COLLECTION = 5;

export async function purgeExpired(env: Env, now: Date = new Date()): Promise<number> {
  let deleted = 0;
  for (const collection of COLLECTIONS) {
    for (let i = 0; i < MAX_BATCHES_PER_COLLECTION; i++) {
      const names = await findExpired(env, collection, now, BATCH);
      await deleteByNames(env, names);
      deleted += names.length;
      if (names.length < BATCH) break;
    }
  }
  return deleted;
}

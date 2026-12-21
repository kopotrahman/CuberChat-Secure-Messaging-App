import { deleteByNames, findExpired } from "./firestore";
import { RESET_COLLECTION } from "./passwordReset";
import type { Env } from "./env";

/**
 * Replaces the Firestore TTL policy (which needs a billing account): deletes
 * documents whose `expireAt` has passed. Runs from the cron trigger.
 */
const COLLECTIONS = [
  { id: "messages", anyParent: true },
  { id: "calls", anyParent: true },
  { id: "candidates", anyParent: true },
  { id: RESET_COLLECTION, anyParent: false },
] as const;
const BATCH = 300;
/** Bounds one run so it stays far below the free plan's CPU/subrequest limits. */
const MAX_BATCHES_PER_COLLECTION = 5;

export async function purgeExpired(env: Env, now: Date = new Date()): Promise<number> {
  let deleted = 0;
  for (const { id, anyParent } of COLLECTIONS) {
    for (let i = 0; i < MAX_BATCHES_PER_COLLECTION; i++) {
      const names = await findExpired(env, id, now, BATCH, anyParent);
      await deleteByNames(env, names);
      deleted += names.length;
      if (names.length < BATCH) break;
    }
  }
  return deleted;
}

import { accessToken } from "./googleAuth";
import type { Env } from "./env";

/**
 * Minimal Firestore REST client (service account, so security rules do not
 * apply). Only plain string / timestamp fields are decoded: that is all the
 * relay needs.
 */
export type Fields = Record<string, string>;

interface RestValue {
  stringValue?: string;
  timestampValue?: string;
}

interface RestDocument {
  name: string;
  updateTime?: string;
  fields?: Record<string, RestValue>;
}

function base(env: Env): string {
  return `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents`;
}

/** Firestore document IDs are user-supplied here: reject anything that could change the path. */
export function isSafeId(id: unknown): id is string {
  return typeof id === "string" && /^[A-Za-z0-9_-]{1,128}$/.test(id);
}

export function decodeFields(doc: RestDocument): Fields {
  const out: Fields = {};
  for (const [key, value] of Object.entries(doc.fields ?? {})) {
    const decoded = value.stringValue ?? value.timestampValue;
    if (decoded !== undefined) out[key] = decoded;
  }
  return out;
}

async function authorized(env: Env, init: RequestInit = {}): Promise<RequestInit> {
  return {
    ...init,
    headers: { ...(init.headers ?? {}), authorization: `Bearer ${await accessToken(env)}` },
  };
}

/**
 * @param only fetches just these fields. Messages can carry a photo of almost 1 MB.
 * @returns the document's fields, or null if it does not exist.
 */
export async function getDocument(env: Env, path: string, only: string[] = []): Promise<Fields | null> {
  const mask = only.map((field) => `mask.fieldPaths=${encodeURIComponent(field)}`).join("&");
  const response = await fetch(`${base(env)}/${path}${mask && `?${mask}`}`, await authorized(env));
  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`firestore_get_${response.status}`);
  return decodeFields((await response.json()) as RestDocument);
}

/** Like [getDocument], with the version needed by [writeIfUnchanged]. */
export async function getVersioned(env: Env, path: string): Promise<{ fields: Fields; updateTime: string } | null> {
  const response = await fetch(`${base(env)}/${path}`, await authorized(env));
  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`firestore_get_${response.status}`);
  const doc = (await response.json()) as RestDocument;
  return { fields: decodeFields(doc), updateTime: doc.updateTime ?? "" };
}

/**
 * Replaces a document only if it is still at [updateTime] (null = must not
 * exist yet). [expireAt] is stored as a timestamp for the purge job.
 *
 * @returns false if someone else changed the document first.
 */
export async function writeIfUnchanged(
  env: Env,
  path: string,
  updateTime: string | null,
  strings: Fields,
  expireAt: Date,
): Promise<boolean> {
  const fields: Record<string, RestValue> = { expireAt: { timestampValue: expireAt.toISOString() } };
  for (const [key, value] of Object.entries(strings)) fields[key] = { stringValue: value };
  const name = `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/${path}`;
  const response = await fetch(
    `${base(env)}:commit`,
    await authorized(env, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({
        writes: [{ update: { name, fields }, currentDocument: updateTime === null ? { exists: false } : { updateTime } }],
      }),
    }),
  );
  if (response.ok) return true;
  const { error } = (await response.json().catch(() => ({}))) as { error?: { status?: string } };
  if (["FAILED_PRECONDITION", "ALREADY_EXISTS", "ABORTED", "NOT_FOUND"].includes(error?.status ?? "")) return false;
  throw new Error(`firestore_commit_${response.status}`);
}

export async function deleteDocument(env: Env, path: string): Promise<void> {
  const response = await fetch(`${base(env)}/${path}`, await authorized(env, { method: "DELETE" }));
  if (!response.ok && response.status !== 404) throw new Error(`firestore_delete_${response.status}`);
}

/**
 * Full resource names of documents in [collectionId] whose `expireAt` is
 * before [before]. With [anyParent] it needs the collection-group index on
 * `expireAt` declared in firestore.indexes.json; top-level collections do not.
 */
export async function findExpired(env: Env, collectionId: string, before: Date, limit: number, anyParent = true): Promise<string[]> {
  const response = await fetch(
    `${base(env)}:runQuery`,
    await authorized(env, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({
        structuredQuery: {
          from: [{ collectionId, allDescendants: anyParent }],
          where: {
            fieldFilter: {
              field: { fieldPath: "expireAt" },
              op: "LESS_THAN",
              value: { timestampValue: before.toISOString() },
            },
          },
          // Only document names are needed.
          select: { fields: [{ fieldPath: "__name__" }] },
          limit,
        },
      }),
    }),
  );
  if (!response.ok) throw new Error(`firestore_query_${response.status}`);
  const rows = (await response.json()) as Array<{ document?: RestDocument }>;
  return rows.flatMap((row) => (row.document ? [row.document.name] : []));
}

/** Deletes documents by full resource name in one atomic commit (max 500). */
export async function deleteByNames(env: Env, names: string[]): Promise<void> {
  if (names.length === 0) return;
  const response = await fetch(
    `${base(env)}:commit`,
    await authorized(env, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ writes: names.map((name) => ({ delete: name })) }),
    }),
  );
  if (!response.ok) throw new Error(`firestore_commit_${response.status}`);
}

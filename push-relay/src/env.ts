/** Bindings configured in wrangler.toml ([vars]) and with `wrangler secret put`. */
export interface Env {
  FIREBASE_PROJECT_ID: string;
  /** The whole service-account JSON key file (Firebase console → Project settings → Service accounts). */
  GOOGLE_SERVICE_ACCOUNT_JSON: string;
  /** Optional: Cloudflare Realtime TURN key. Without it, only public STUN servers are returned. */
  TURN_KEY_ID?: string;
  TURN_KEY_API_TOKEN?: string;
}

/** An error that maps to an HTTP status and a short, non-sensitive code. */
export class HttpError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
  ) {
    super(code);
  }
}

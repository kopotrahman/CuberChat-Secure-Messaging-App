/** Bindings configured in wrangler.toml ([vars]) and with `wrangler secret put`. */
export interface Env {
  FIREBASE_PROJECT_ID: string;
  /** The whole service-account JSON key file (Firebase console → Project settings → Service accounts). */
  GOOGLE_SERVICE_ACCOUNT_JSON: string;
  /** Optional: Cloudflare Realtime TURN key. Without it, only public STUN servers are returned. */
  TURN_KEY_ID?: string;
  TURN_KEY_API_TOKEN?: string;
  /** Password reset emails (Brevo). Without both, the reset endpoints answer 503. */
  BREVO_API_KEY?: string;
  /** Sender address verified in Brevo. */
  RESET_EMAIL_FROM?: string;
  /** Per-IP limit for the unauthenticated reset endpoints (wrangler.toml). */
  RESET_LIMITER?: { limit(options: { key: string }): Promise<{ success: boolean }> };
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

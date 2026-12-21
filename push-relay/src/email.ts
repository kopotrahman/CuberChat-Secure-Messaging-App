import type { Env } from "./env";

/** Sends the reset code through Brevo's transactional email API. */
export async function sendResetCode(env: Env, to: string, code: string, validMinutes: number): Promise<void> {
  const ignore = "If you didn't ask for this, ignore this email. Never share this code with anyone.";
  const response = await fetch("https://api.brevo.com/v3/smtp/email", {
    method: "POST",
    headers: { "api-key": env.BREVO_API_KEY ?? "", "content-type": "application/json" },
    body: JSON.stringify({
      sender: { name: "CuberChat", email: env.RESET_EMAIL_FROM },
      to: [{ email: to }],
      subject: "Your CuberChat password reset code",
      textContent: `Your CuberChat password reset code is ${code}\n\nIt expires in ${validMinutes} minutes.\n\n${ignore}`,
      htmlContent:
        `<p>Your CuberChat password reset code is</p>` +
        `<p style="font-size:32px;font-weight:bold;letter-spacing:6px;font-family:monospace">${code}</p>` +
        `<p>It expires in ${validMinutes} minutes.</p><p>${ignore}</p>`,
    }),
  });
  if (!response.ok) throw new Error(`email_${response.status}`);
}

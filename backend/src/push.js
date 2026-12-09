import { createPrivateKey } from 'node:crypto';
import { SignJWT } from 'jose';

const TOKEN_URL = 'https://oauth2.googleapis.com/token';
const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';

/**
 * Manda notificação pelo FCM (API v1). Sem chave de serviço devolve null e o servidor segue sem push.
 * O resultado é (userIds, { title, body }) => Promise; nunca lança: push é um extra, não pode derrubar a ação.
 */
export function createPusher({ serviceAccount, projectId, db, fetchFn = fetch }) {
  if (!serviceAccount) return null;
  const { client_email: email, private_key: pem } = JSON.parse(serviceAccount);
  const key = createPrivateKey(pem);
  let cached = { token: null, until: 0 };

  async function accessToken() {
    if (cached.token && Date.now() < cached.until) return cached.token;
    const assertion = await new SignJWT({ scope: SCOPE })
      .setProtectedHeader({ alg: 'RS256' })
      .setIssuer(email)
      .setSubject(email)
      .setAudience(TOKEN_URL)
      .setIssuedAt()
      .setExpirationTime('1h')
      .sign(key);
    const response = await fetchFn(TOKEN_URL, {
      method: 'POST',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }),
    });
    if (!response.ok) throw new Error(`oauth ${response.status}`);
    const { access_token: token, expires_in: seconds } = await response.json();
    cached = { token, until: Date.now() + (seconds - 60) * 1000 };
    return token;
  }

  return async (userIds, { title, body }) => {
    try {
      const { rows } = await db.query('SELECT token FROM push_tokens WHERE user_id = ANY($1::int[])', [userIds]);
      if (!rows.length) return;
      const bearer = await accessToken();
      await Promise.all(rows.map(async ({ token }) => {
        const response = await fetchFn(`https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`, {
          method: 'POST',
          headers: { authorization: `Bearer ${bearer}`, 'content-type': 'application/json' },
          body: JSON.stringify({ message: { token, notification: { title, body } } }),
        });
        // Aparelho que desinstalou o app: esquece o endereço.
        if (response.status === 404 || response.status === 400) {
          const detail = await response.text();
          if (/UNREGISTERED|INVALID_ARGUMENT/.test(detail)) await db.query('DELETE FROM push_tokens WHERE token = $1', [token]);
        }
      }));
    } catch {
      // push é um extra: falhar aqui não pode quebrar a ação da pessoa
    }
  };
}

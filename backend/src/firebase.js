import { createPrivateKey } from 'node:crypto';
import { SignJWT, createRemoteJWKSet, jwtVerify } from 'jose';

const GOOGLE_KEYS = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const IDENTITY_TOOLKIT = 'https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit';

/** Confere o token de login que o app recebeu do Firebase. Não precisa de chave secreta. */
export function createVerifier({ projectId }) {
  if (!projectId) throw new Error('Defina FIREBASE_PROJECT_ID.');
  const keys = createRemoteJWKSet(new URL(GOOGLE_KEYS));
  return async (token) => {
    const { payload } = await jwtVerify(token, keys, { issuer: `https://securetoken.google.com/${projectId}`, audience: projectId });
    if (!payload.sub) throw new Error('token sem usuário');
    return { uid: payload.sub, email: payload.email ?? null, name: payload.name ?? null };
  };
}

/** Gera o token que o app troca por uma sessão do Firebase ao entrar só com Face ID/digital. */
export function createCustomTokens({ serviceAccount }) {
  if (!serviceAccount) return null;
  const { client_email: email, private_key: pem } = JSON.parse(serviceAccount);
  const key = createPrivateKey(pem);
  return (uid) =>
    new SignJWT({ uid })
      .setProtectedHeader({ alg: 'RS256' })
      .setIssuer(email)
      .setSubject(email)
      .setAudience(IDENTITY_TOOLKIT)
      .setIssuedAt()
      .setExpirationTime('1h')
      .sign(key);
}

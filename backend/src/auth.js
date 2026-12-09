import { sha256 } from './crypto.js';

const body = (properties) => ({ body: { type: 'object', required: Object.keys(properties), properties } });

/** Entrar só com Face ID/digital: o app guarda uma chave do aparelho (nunca a senha) e troca por um token do Firebase. */
export async function authRoutes(app, { db, customTokens, authLimit }) {
  const limited = (schema) => ({ schema, config: { rateLimit: { max: authLimit, timeWindow: '1 minute' } } });
  const deviceKey = limited(body({ key: { type: 'string', maxLength: 100 } }));

  // Cada uso vale por mais 30 dias.
  app.post('/auth/device', deviceKey, async (request, reply) => {
    if (!customTokens) return reply.code(503).send({ error: 'Entrar com Face ID não está disponível agora. Use e-mail e senha.' });
    const { rows } = await db.query(
      `UPDATE device_keys SET expires_at = now() + interval '30 days'
       WHERE key_hash = $1 AND expires_at > now()
       RETURNING (SELECT uid FROM users WHERE id = device_keys.user_id) AS uid`,
      [sha256(request.body.key)],
    );
    if (!rows.length) return reply.code(401).send({ error: 'Esse acesso venceu. Entre com e-mail e senha.' });
    return { customToken: await customTokens(rows[0].uid) };
  });

  app.post('/auth/device/forget', deviceKey, async (request, reply) => {
    await db.query('DELETE FROM device_keys WHERE key_hash = $1', [sha256(request.body.key)]);
    return reply.code(204).send();
  });
}

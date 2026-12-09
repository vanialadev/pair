import { randomBytes } from 'node:crypto';
import { sha256 } from './crypto.js';
import { inviteCode } from './invite.js';
import { eventRoutes } from './events.js';
import { wishRoutes } from './wishes.js';
import { hugRoutes } from './hugs.js';
import { profileOf } from './profile.js';

class Taken extends Error {}

/** Desfaz o casal e troca os códigos, para um ex não reconectar sozinho com o código antigo. */
async function leaveCouple(tx, userId) {
  const { rows } = await tx.query(
    'SELECT user_id, couple_id FROM couple_members WHERE couple_id = (SELECT couple_id FROM couple_members WHERE user_id = $1)',
    [userId],
  );
  if (!rows.length) return;
  for (const member of rows) {
    await tx.query('UPDATE users SET invite_code = $1 WHERE id = $2', [inviteCode(), member.user_id]);
  }
  await tx.query('DELETE FROM couples WHERE id = $1', [rows[0].couple_id]);
}

/** Rotas que exigem login: conta e casal. O app manda o token do Firebase em Authorization: Bearer. */
export async function accountRoutes(app, { db, verifier, authLimit, pusher }) {
  app.addHook('onRequest', async (request, reply) => {
    const header = request.headers.authorization ?? '';
    const claims = header.startsWith('Bearer ') ? await verifier(header.slice(7)).catch(() => null) : null;
    if (!claims) return reply.code(401).send({ error: 'Entre na sua conta de novo.' });
    // O perfil nasce no primeiro acesso; o nome certo chega logo depois em POST /me.
    const name = claims.name || (claims.email ?? 'Você').split('@')[0];
    const { rows } = await db.query(
      `INSERT INTO users (uid, name, email, invite_code) VALUES ($1, $2, $3, $4)
       ON CONFLICT (uid) DO UPDATE SET email = COALESCE(EXCLUDED.email, users.email) RETURNING id`,
      [claims.uid, name, claims.email ?? '', inviteCode()],
    );
    request.userId = rows[0].id;
  });

  app.post('/me', { schema: { body: { type: 'object', required: ['name'], properties: { name: { type: 'string', pattern: '\\S', maxLength: 80 } } } } }, async (request) => {
    await db.query('UPDATE users SET name = $1 WHERE id = $2', [request.body.name.trim(), request.userId]);
    return profileOf(db, request.userId);
  });

  app.post('/device', async (request, reply) => {
    const key = randomBytes(32).toString('base64url');
    await db.query(
      `INSERT INTO device_keys (key_hash, user_id, expires_at) VALUES ($1, $2, now() + interval '30 days')`,
      [sha256(key), request.userId],
    );
    return reply.code(201).send({ key });
  });

  app.post('/push-token', { schema: { body: { type: 'object', required: ['token', 'platform'], properties: {
    token: { type: 'string', minLength: 10, maxLength: 4096 }, platform: { enum: ['android', 'ios'] } } } } }, async (request, reply) => {
    // Se o aparelho trocou de conta, o endereço passa para a nova pessoa.
    await db.query(
      `INSERT INTO push_tokens (token, user_id, platform) VALUES ($1, $2, $3)
       ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform, updated_at = now()`,
      [request.body.token, request.userId, request.body.platform],
    );
    return reply.code(204).send();
  });

  app.delete('/push-token', { schema: { body: { type: 'object', required: ['token'], properties: { token: { type: 'string', maxLength: 4096 } } } } }, async (request, reply) => {
    await db.query('DELETE FROM push_tokens WHERE token = $1 AND user_id = $2', [request.body.token, request.userId]);
    return reply.code(204).send();
  });

  app.get('/me', async (request) => profileOf(db, request.userId));

  app.delete('/me', async (request, reply) => {
    await db.tx(async (tx) => {
      await leaveCouple(tx, request.userId);
      await tx.query('DELETE FROM users WHERE id = $1', [request.userId]);
    });
    return reply.code(204).send();
  });

  eventRoutes(app, { db });
  wishRoutes(app, { db });
  hugRoutes(app, { db, pusher });

  const join = {
    config: { rateLimit: { max: authLimit, timeWindow: '1 minute' } },
    schema: { body: { type: 'object', required: ['code'], properties: { code: { type: 'string', maxLength: 20 } } } },
  };
  app.post('/couple', join, async (request, reply) => {
    const { rows } = await db.query('SELECT id FROM users WHERE invite_code = $1', [request.body.code.trim().toUpperCase()]);
    if (!rows.length) return reply.code(404).send({ error: 'Código não encontrado.' });
    if (rows[0].id === request.userId) return reply.code(400).send({ error: 'Esse é o seu código. Peça o do seu par.' });
    try {
      await db.tx(async (tx) => {
        const { rows: couple } = await tx.query('INSERT INTO couples DEFAULT VALUES RETURNING id');
        const { rows: added } = await tx.query(
          'INSERT INTO couple_members (user_id, couple_id) VALUES ($1, $3), ($2, $3) ON CONFLICT DO NOTHING RETURNING user_id',
          [request.userId, rows[0].id, couple[0].id],
        );
        if (added.length !== 2) throw new Taken();
      });
    } catch (error) {
      if (!(error instanceof Taken)) throw error;
      return reply.code(409).send({ error: 'Uma das contas já está conectada a alguém.' });
    }
    const me = await profileOf(db, request.userId);
    await pusher([rows[0].id], { title: 'Vocês estão conectados 💕', body: `${me.name} conectou com você no Pair.` });
    return me;
  });

  app.delete('/couple', async (request) => {
    await db.tx((tx) => leaveCouple(tx, request.userId));
    return profileOf(db, request.userId);
  });
}

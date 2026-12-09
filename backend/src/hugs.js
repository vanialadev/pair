const WEEK = '7 days';
// Um carinho por vez: evita encher o celular do par se alguém tocar sem parar.
const COOLDOWN = '1 minute';

/** "Pensando em você": um toque manda um push ao par e conta os carinhos da semana. */
export function hugRoutes(app, { db, pusher }) {
  const needCouple = async (request, reply) => {
    const { rows } = await db.query('SELECT couple_id FROM couple_members WHERE user_id = $1', [request.userId]);
    if (!rows.length) return reply.code(409).send({ error: 'Conecte-se ao seu par para mandar carinho.' });
    request.coupleId = rows[0].couple_id;
  };

  const summary = async (userId, coupleId) => {
    const { rows } = await db.query(
      `SELECT count(*) FILTER (WHERE from_id = $1)::int AS sent,
              count(*) FILTER (WHERE from_id <> $1)::int AS received,
              max(created_at) FILTER (WHERE from_id <> $1) AS last_received
         FROM hugs WHERE couple_id = $2 AND created_at > now() - interval '${WEEK}'`,
      [userId, coupleId],
    );
    const row = rows[0];
    return { sent: row.sent, received: row.received, lastReceivedAt: row.last_received ? new Date(row.last_received).toISOString() : null };
  };

  app.get('/hugs', { preHandler: needCouple }, async (request) => summary(request.userId, request.coupleId));

  app.post('/hugs', { preHandler: needCouple }, async (request, reply) => {
    const recent = await db.query(
      `SELECT 1 FROM hugs WHERE from_id = $1 AND created_at > now() - interval '${COOLDOWN}'`,
      [request.userId],
    );
    if (!recent.rows.length) {
      await db.query('INSERT INTO hugs (couple_id, from_id) VALUES ($1, $2)', [request.coupleId, request.userId]);
      const { rows } = await db.query(
        `SELECT m.user_id, (SELECT name FROM users WHERE id = $1) AS me
           FROM couple_members m WHERE m.couple_id = $2 AND m.user_id <> $1`,
        [request.userId, request.coupleId],
      );
      if (rows.length) await pusher?.([rows[0].user_id], { title: '💕 Pensando em você', body: `${rows[0].me} está pensando em você.` });
    }
    return reply.code(201).send(await summary(request.userId, request.coupleId));
  });
}

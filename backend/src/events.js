const KINDS = ['anniversary', 'birthday', 'trip', 'other'];
const DAY = 86_400_000;

/** Data de hoje no Brasil (YYYY-MM-DD), para a contagem não virar à noite no horário de Londres. */
export function todayBr(now = new Date()) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(now);
}

const utc = (text) => Date.UTC(...text.split('-').map((n, i) => (i === 1 ? Number(n) - 1 : Number(n))));
const text = (ms) => new Date(ms).toISOString().slice(0, 10);

/** Próxima vez que a data acontece e quantos dias faltam (negativo: já passou, só para datas que não se repetem). */
export function nextOccurrence({ day, yearly }, today) {
  let next = day;
  if (yearly) {
    const [year, month, d] = today.split('-').map(Number);
    const [, m, dd] = day.split('-').map(Number);
    const at = (y) => {
      const ms = Date.UTC(y, m - 1, dd);
      // 29/02 em ano sem bissexto vira 28/02.
      return new Date(ms).getUTCMonth() === m - 1 ? ms : Date.UTC(y, m - 1, 28);
    };
    next = text(at(year));
    if (next < today) next = text(at(year + 1));
  }
  return { next, daysUntil: Math.round((utc(next) - utc(today)) / DAY) };
}

const view = (row, today) => ({
  id: row.id, title: row.title, day: row.day, kind: row.kind, yearly: row.yearly, ...nextOccurrence(row, today),
});

const SELECT = "SELECT id, title, to_char(day, 'YYYY-MM-DD') AS day, kind, yearly FROM events";

const body = {
  type: 'object',
  required: ['title', 'day', 'kind', 'yearly'],
  properties: {
    title: { type: 'string', pattern: '\\S', maxLength: 80 },
    day: { type: 'string', pattern: '^\\d{4}-\\d{2}-\\d{2}$' },
    kind: { enum: KINDS },
    yearly: { type: 'boolean' },
  },
};

/** Rotas do calendário: os dois do casal veem e editam. Precisa estar dentro do plugin com login. */
export function eventRoutes(app, { db, today = todayBr }) {
  const coupleOf = async (userId) =>
    (await db.query('SELECT couple_id FROM couple_members WHERE user_id = $1', [userId])).rows[0]?.couple_id;

  const needCouple = async (request, reply) => {
    request.coupleId = await coupleOf(request.userId);
    if (!request.coupleId) return reply.code(409).send({ error: 'Conecte-se ao seu par para usar o calendário.' });
  };
  const validDay = (value) => Number.isFinite(Date.parse(value)) && text(Date.parse(value)) === value;

  app.get('/events', { preHandler: needCouple }, async (request) => {
    const { rows } = await db.query(`${SELECT} WHERE couple_id = $1`, [request.coupleId]);
    const now = today();
    // Próximas primeiro; as que já passaram (sem repetir) vão para o fim.
    return rows.map((row) => view(row, now)).sort((a, b) => (a.daysUntil < 0) - (b.daysUntil < 0) || a.daysUntil - b.daysUntil);
  });

  app.post('/events', { schema: { body }, preHandler: needCouple }, async (request, reply) => {
    const { title, day, kind, yearly } = request.body;
    if (!validDay(day)) return reply.code(400).send({ error: 'Data inválida.' });
    const { rows } = await db.query(
      `INSERT INTO events (couple_id, title, day, kind, yearly) VALUES ($1, $2, $3, $4, $5)
       RETURNING id, title, to_char(day, 'YYYY-MM-DD') AS day, kind, yearly`,
      [request.coupleId, title.trim(), day, kind, yearly],
    );
    return reply.code(201).send(view(rows[0], today()));
  });

  app.put('/events/:id', { schema: { body, params: { type: 'object', properties: { id: { type: 'integer' } } } }, preHandler: needCouple }, async (request, reply) => {
    const { title, day, kind, yearly } = request.body;
    if (!validDay(day)) return reply.code(400).send({ error: 'Data inválida.' });
    const { rows } = await db.query(
      `UPDATE events SET title = $1, day = $2, kind = $3, yearly = $4 WHERE id = $5 AND couple_id = $6
       RETURNING id, title, to_char(day, 'YYYY-MM-DD') AS day, kind, yearly`,
      [title.trim(), day, kind, yearly, request.params.id, request.coupleId],
    );
    if (!rows.length) return reply.code(404).send({ error: 'Data não encontrada.' });
    // Mudou a data: os lembretes antigos não valem mais.
    await db.query('DELETE FROM event_notices WHERE event_id = $1', [request.params.id]);
    return view(rows[0], today());
  });

  app.delete('/events/:id', { schema: { params: { type: 'object', properties: { id: { type: 'integer' } } } }, preHandler: needCouple }, async (request, reply) => {
    await db.query('DELETE FROM events WHERE id = $1 AND couple_id = $2', [request.params.id, request.coupleId]);
    return reply.code(204).send();
  });
}

/** Avisa os dois, uma semana e um dia antes. Rodar uma vez por dia (e ao ligar: o que já foi avisado não repete). */
export async function sendEventReminders({ db, pusher, now = new Date() }) {
  const todayText = todayBr(now);
  const { rows } = await db.query("SELECT id, couple_id, title, to_char(day, 'YYYY-MM-DD') AS day, yearly FROM events");
  for (const row of rows) {
    const { next, daysUntil } = nextOccurrence(row, todayText);
    if (daysUntil !== 7 && daysUntil !== 1) continue;
    const fresh = await db.query(
      'INSERT INTO event_notices (event_id, occurs, days) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING RETURNING 1',
      [row.id, next, daysUntil],
    );
    if (!fresh.rows.length) continue;
    const members = (await db.query('SELECT user_id FROM couple_members WHERE couple_id = $1', [row.couple_id])).rows.map((m) => m.user_id);
    await pusher(members, {
      title: daysUntil === 1 ? 'É amanhã! 💕' : 'Falta uma semana 💕',
      body: `${row.title}: ${daysUntil === 1 ? 'amanhã' : 'daqui a 7 dias'}.`,
    });
  }
}

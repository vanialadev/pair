const KINDS = ['gift', 'place'];

const body = {
  type: 'object',
  required: ['title', 'kind'],
  properties: {
    title: { type: 'string', pattern: '\\S', maxLength: 120 },
    kind: { enum: KINDS },
    note: { type: 'string', maxLength: 300 },
  },
};
const params = { type: 'object', properties: { id: { type: 'integer' } } };

/**
 * Lista de desejos. Cada um edita a sua; o par vê e marca "comprado".
 * A marca "comprado" NUNCA sai nas respostas para o dono da lista, para não estragar a surpresa.
 */
export function wishRoutes(app, { db }) {
  const needCouple = async (request, reply) => {
    const { rows } = await db.query('SELECT couple_id FROM couple_members WHERE user_id = $1', [request.userId]);
    if (!rows.length) return reply.code(409).send({ error: 'Conecte-se ao seu par para usar a lista de desejos.' });
    request.coupleId = rows[0].couple_id;
  };
  const own = (row) => ({ id: row.id, title: row.title, kind: row.kind, note: row.note });
  const forPartner = (row) => ({ ...own(row), bought: row.bought });

  app.get('/wishes', { preHandler: needCouple }, async (request) => {
    const { rows } = await db.query('SELECT * FROM wishes WHERE couple_id = $1 ORDER BY id', [request.coupleId]);
    return {
      mine: rows.filter((row) => row.owner_id === request.userId).map(own),
      partner: rows.filter((row) => row.owner_id !== request.userId).map(forPartner),
    };
  });

  app.post('/wishes', { schema: { body }, preHandler: needCouple }, async (request, reply) => {
    const { title, kind, note = '' } = request.body;
    const { rows } = await db.query(
      'INSERT INTO wishes (couple_id, owner_id, title, kind, note) VALUES ($1, $2, $3, $4, $5) RETURNING *',
      [request.coupleId, request.userId, title.trim(), kind, note.trim()],
    );
    return reply.code(201).send(own(rows[0]));
  });

  app.put('/wishes/:id', { schema: { body, params }, preHandler: needCouple }, async (request, reply) => {
    const { title, kind, note = '' } = request.body;
    const { rows } = await db.query(
      'UPDATE wishes SET title = $1, kind = $2, note = $3 WHERE id = $4 AND owner_id = $5 RETURNING *',
      [title.trim(), kind, note.trim(), request.params.id, request.userId],
    );
    if (!rows.length) return reply.code(404).send({ error: 'Desejo não encontrado.' });
    return own(rows[0]);
  });

  app.delete('/wishes/:id', { schema: { params }, preHandler: needCouple }, async (request, reply) => {
    await db.query('DELETE FROM wishes WHERE id = $1 AND owner_id = $2', [request.params.id, request.userId]);
    return reply.code(204).send();
  });

  // Só o par marca: o dono da lista recebe 404, como se a rota não existisse para ele.
  app.post('/wishes/:id/bought', {
    schema: { params, body: { type: 'object', required: ['bought'], properties: { bought: { type: 'boolean' } } } },
    preHandler: needCouple,
  }, async (request, reply) => {
    const { rows } = await db.query(
      'UPDATE wishes SET bought = $1 WHERE id = $2 AND couple_id = $3 AND owner_id <> $4 RETURNING *',
      [request.body.bought, request.params.id, request.coupleId, request.userId],
    );
    if (!rows.length) return reply.code(404).send({ error: 'Desejo não encontrado.' });
    return forPartner(rows[0]);
  });
}

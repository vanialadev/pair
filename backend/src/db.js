// Com DATABASE_URL usa um PostgreSQL de verdade. Sem ela, usa o PGlite (Postgres embutido) para desenvolver e testar.
const SCHEMA = `
CREATE TABLE IF NOT EXISTS users (
  id          integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  uid         text NOT NULL UNIQUE, -- id da pessoa no Firebase Auth (a senha fica lá, não aqui)
  name        text NOT NULL,
  email       text NOT NULL,
  invite_code text NOT NULL UNIQUE,
  created_at  timestamptz NOT NULL DEFAULT now()
);
-- Tudo o que for do casal (metas, listas, chat) vai se ligar a couples.id.
CREATE TABLE IF NOT EXISTS couples (
  id         integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  created_at timestamptz NOT NULL DEFAULT now()
);
-- user_id como chave primária: cada pessoa participa de um casal só.
CREATE TABLE IF NOT EXISTS couple_members (
  user_id   integer PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  couple_id integer NOT NULL REFERENCES couples(id) ON DELETE CASCADE
);
-- Permite entrar de novo só com Face ID/digital, sem guardar a senha no aparelho.
CREATE TABLE IF NOT EXISTS device_keys (
  key_hash   text PRIMARY KEY,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  expires_at timestamptz NOT NULL
);
-- Datas do casal (aniversários, viagens). Somem junto com o casal.
CREATE TABLE IF NOT EXISTS events (
  id         integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  couple_id  integer NOT NULL REFERENCES couples(id) ON DELETE CASCADE,
  title      text NOT NULL,
  day        date NOT NULL,
  kind       text NOT NULL,
  yearly     boolean NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
-- Lista de desejos: cada pessoa tem a sua; o par vê e marca "comprado" (o dono nunca vê essa marca).
CREATE TABLE IF NOT EXISTS wishes (
  id         integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  couple_id  integer NOT NULL REFERENCES couples(id) ON DELETE CASCADE,
  owner_id   integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  title      text NOT NULL,
  kind       text NOT NULL,
  note       text NOT NULL DEFAULT '',
  bought     boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now()
);
-- "Pensando em você": cada toque é um carinho enviado ao par.
CREATE TABLE IF NOT EXISTS hugs (
  id         integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  couple_id  integer NOT NULL REFERENCES couples(id) ON DELETE CASCADE,
  from_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now()
);
-- Lembretes já enviados, para não repetir se o servidor reiniciar.
CREATE TABLE IF NOT EXISTS event_notices (
  event_id integer NOT NULL REFERENCES events(id) ON DELETE CASCADE,
  occurs   date NOT NULL,
  days     integer NOT NULL,
  PRIMARY KEY (event_id, occurs, days)
);
-- Endereço do aparelho no FCM, para mandar notificação. Um token pertence a um aparelho, que pertence a uma pessoa.
CREATE TABLE IF NOT EXISTS push_tokens (
  token      text PRIMARY KEY,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  platform   text NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);
`;
export async function openDb({ url, dataDir } = {}) {
  const db = url ? await postgres(url) : await embedded(dataDir);
  await db.exec(SCHEMA);
  return db;
}

async function postgres(url) {
  const { default: pg } = await import('pg');
  const pool = new pg.Pool({ connectionString: url });
  return {
    query: (text, params) => pool.query(text, params),
    exec: (text) => pool.query(text),
    async tx(fn) {
      const client = await pool.connect();
      try {
        await client.query('BEGIN');
        const result = await fn(client);
        await client.query('COMMIT');
        return result;
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    },
    close: () => pool.end(),
  };
}

async function embedded(dataDir) {
  const { PGlite } = await import('@electric-sql/pglite');
  const lite = await PGlite.create(dataDir);
  return {
    query: (text, params) => lite.query(text, params),
    exec: (text) => lite.exec(text),
    tx: (fn) => lite.transaction(fn),
    close: () => lite.close(),
  };
}

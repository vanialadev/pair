import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { after, before, test } from 'node:test';
import { generateKeyPairSync } from 'node:crypto';
import { buildApp } from '../src/app.js';
import { nextOccurrence, sendEventReminders, todayBr } from '../src/events.js';
import { createPusher } from '../src/push.js';
import { openDb } from '../src/db.js';

let db, app;
const run = randomBytes(4).toString('hex');

// Token de mentira "uid|email" no lugar do token do Firebase.
const verifier = async (token) => {
  const [uid, email] = token.split('|');
  if (!email) throw new Error('inválido');
  return { uid, email, name: null };
};
const customTokens = async (uid) => `custom-para-${uid}`;
const sent = [];
const pusher = async (ids, message) => { sent.push({ ids, message }); };

before(async () => {
  db = await openDb({ url: process.env.TEST_DATABASE_URL });
  app = await buildApp({ db, verifier, customTokens, pusher, authLimit: 1000 });
});
after(async () => {
  await app.close();
  await db.close();
});

const call = (method, url, { token, body } = {}) =>
  app.inject({ method, url, payload: body, headers: token ? { authorization: `Bearer ${token}` } : {} });

async function signUp(name) {
  const token = `${name}-${run}|${name}-${run}@exemplo.com`;
  const response = await call('POST', '/me', { token, body: { name } });
  assert.equal(response.statusCode, 200);
  return { token, profile: response.json() };
}

test('só entra com token válido do Firebase e o perfil nasce no primeiro acesso', async () => {
  assert.equal((await call('GET', '/me')).statusCode, 401);
  assert.equal((await call('GET', '/me', { token: 'lixo' })).statusCode, 401);
  const ana = await signUp('ana');
  assert.equal(ana.profile.name, 'ana');
  assert.equal(ana.profile.email, `ana-${run}@exemplo.com`);
  const again = (await call('GET', '/me', { token: ana.token })).json();
  assert.equal(again.inviteCode, ana.profile.inviteCode);
  const sem = await call('GET', '/me', { token: `novo-${run}|novo-${run}@exemplo.com` });
  assert.equal(sem.json().name, `novo-${run}`);
});

test('casal: conectar, ver o par, recusar terceiros e desconectar', async () => {
  const [leo, gabi, rui] = [await signUp('leo'), await signUp('gabi'), await signUp('rui')];
  const join = (who, code) => call('POST', '/couple', { token: who.token, body: { code } });

  assert.equal((await join(leo, leo.profile.inviteCode)).statusCode, 400);
  assert.equal((await join(leo, 'ZZZZZZZZ')).statusCode, 404);
  const joined = await join(leo, ` ${gabi.profile.inviteCode.toLowerCase()} `);
  assert.deepEqual(joined.json().partner, { name: 'gabi' });
  assert.deepEqual((await call('GET', '/me', { token: gabi.token })).json().partner, { name: 'leo' });
  assert.equal((await join(rui, gabi.profile.inviteCode)).statusCode, 409);
  assert.equal((await call('GET', '/me', { token: rui.token })).json().partner, null);

  const left = (await call('DELETE', '/couple', { token: gabi.token })).json();
  assert.equal(left.partner, null);
  assert.notEqual(left.inviteCode, gabi.profile.inviteCode);
  assert.equal((await join(leo, gabi.profile.inviteCode)).statusCode, 404);
});

test('excluir a conta desconecta o par', async () => {
  const [duda, caio] = [await signUp('duda'), await signUp('caio')];
  await call('POST', '/couple', { token: duda.token, body: { code: caio.profile.inviteCode } });
  assert.equal((await call('DELETE', '/me', { token: duda.token })).statusCode, 204);
  assert.equal((await call('GET', '/me', { token: caio.token })).json().partner, null);
});

test('chave do aparelho vira token do Firebase até ser esquecida ou vencer', async () => {
  const nina = await signUp('nina');
  const newKey = async () => (await call('POST', '/device', { token: nina.token })).json().key;
  const enter = (key) => call('POST', '/auth/device', { body: { key } });

  assert.equal((await call('POST', '/device')).statusCode, 401);
  const key = await newKey();
  const entered = await enter(key);
  assert.equal(entered.statusCode, 200);
  assert.equal(entered.json().customToken, `custom-para-nina-${run}`);
  assert.equal((await enter('chave-inventada')).statusCode, 401);

  await call('POST', '/auth/device/forget', { body: { key } });
  assert.equal((await enter(key)).statusCode, 401);

  const other = await newKey();
  await db.query(`UPDATE device_keys SET expires_at = now() - interval '1 minute'`);
  assert.equal((await enter(other)).statusCode, 401);
});

test('sem chave de serviço o Face ID avisa em vez de quebrar', async () => {
  const semChave = await buildApp({ db, verifier, customTokens: null, authLimit: 1000 });
  const response = await semChave.inject({ method: 'POST', url: '/auth/device', payload: { key: 'x' } });
  assert.equal(response.statusCode, 503);
  await semChave.close();
});

test('push: guarda o endereço do aparelho, avisa o par ao conectar e troca de dono', async () => {
  const ana = await signUp('pushana');
  const leo = await signUp('pushleo');
  assert.equal((await call('POST', '/push-token', { token: ana.token, body: { token: 'fcm-token-da-ana', platform: 'android' } })).statusCode, 204);
  assert.equal((await call('POST', '/push-token', { token: ana.token, body: { token: 'curto', platform: 'android' } })).statusCode, 400);
  assert.equal((await call('POST', '/push-token', { body: { token: 'fcm-token-da-ana', platform: 'ios' } })).statusCode, 401);

  sent.length = 0;
  await call('POST', '/couple', { token: leo.token, body: { code: ana.profile.inviteCode } });
  const ownerId = (await db.query('SELECT id FROM users WHERE uid = $1', [`pushana-${run}`])).rows[0].id;
  assert.deepEqual(sent[0].ids, [ownerId]);
  assert.match(sent[0].message.body, /pushleo/);

  // O mesmo aparelho entra com outra conta: o endereço passa para ela.
  await call('POST', '/push-token', { token: leo.token, body: { token: 'fcm-token-da-ana', platform: 'android' } });
  const { rows } = await db.query('SELECT user_id FROM push_tokens WHERE token = $1', ['fcm-token-da-ana']);
  assert.notEqual(rows[0].user_id, ownerId);
  await call('DELETE', '/push-token', { token: leo.token, body: { token: 'fcm-token-da-ana' } });
  assert.equal((await db.query('SELECT 1 FROM push_tokens WHERE token = $1', ['fcm-token-da-ana'])).rows.length, 0);
});

test('envio pelo FCM: pede acesso ao Google, manda a notificação e esquece aparelho que sumiu', async () => {
  const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const serviceAccount = JSON.stringify({ client_email: 'x@pair.iam.gserviceaccount.com', private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }) });
  const user = await signUp('pushfcm');
  const id = (await db.query('SELECT id FROM users WHERE uid = $1', [`pushfcm-${run}`])).rows[0].id;
  await db.query('INSERT INTO push_tokens (token, user_id, platform) VALUES ($1, $2, $3), ($4, $2, $3)', ['token-bom-123456', id, 'android', 'token-morto-123']);
  const calls = [];
  const fetchFn = async (url, init) => {
    calls.push({ url: String(url), init });
    if (String(url).includes('oauth2')) return new Response(JSON.stringify({ access_token: 'acesso', expires_in: 3600 }));
    if (init.body.includes('token-morto-123')) return new Response('{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}', { status: 404 });
    return new Response('{}');
  };
  assert.equal(createPusher({ serviceAccount: null, projectId: 'p', db }), null);
  const push = createPusher({ serviceAccount, projectId: 'pair-teste', db, fetchFn });
  await push([id], { title: 'Oi', body: 'Teste' });
  const fcm = calls.filter((c) => c.url.includes('fcm.googleapis.com/v1/projects/pair-teste/messages:send'));
  assert.equal(fcm.length, 2);
  assert.equal(fcm[0].init.headers.authorization, 'Bearer acesso');
  const left = (await db.query('SELECT token FROM push_tokens WHERE user_id = $1', [id])).rows.map((r) => r.token);
  assert.deepEqual(left, ['token-bom-123456']);
  await push([id], { title: 'Oi', body: 'de novo' });
  assert.equal(calls.filter((c) => c.url.includes('oauth2')).length, 1, 'reaproveita o token de acesso');
  assert.ok(user);
});

test('calendário: só com par, os dois editam, contagem certa e some ao desconectar', async () => {
  const ana = await signUp('calana');
  const leo = await signUp('calleo');
  const solo = await call('GET', '/events', { token: ana.token });
  assert.equal(solo.statusCode, 409);
  await call('POST', '/couple', { token: leo.token, body: { code: ana.profile.inviteCode } });

  const novo = { title: 'Aniversário de namoro', day: '2020-06-15', kind: 'anniversary', yearly: true };
  const created = await call('POST', '/events', { token: ana.token, body: novo });
  assert.equal(created.statusCode, 201);
  assert.ok(created.json().daysUntil >= 0 && created.json().next >= created.json().day);
  assert.equal((await call('POST', '/events', { token: ana.token, body: { ...novo, day: '2020-02-31' } })).statusCode, 400);
  assert.equal((await call('POST', '/events', { token: ana.token, body: { ...novo, title: '  ' } })).statusCode, 400);

  // O par vê e edita.
  const id = created.json().id;
  assert.equal((await call('GET', '/events', { token: leo.token })).json()[0].title, 'Aniversário de namoro');
  const edited = await call('PUT', `/events/${id}`, { token: leo.token, body: { ...novo, title: 'Nosso dia' } });
  assert.equal(edited.json().title, 'Nosso dia');

  // Quem é de fora não mexe.
  const bia = await signUp('calbia');
  assert.equal((await call('GET', '/events', { token: bia.token })).statusCode, 409);
  await call('POST', '/couple', { token: bia.token, body: { code: bia.profile.inviteCode } });

  await call('DELETE', '/couple', { token: ana.token });
  assert.equal((await db.query('SELECT 1 FROM events WHERE id = $1', [id])).rows.length, 0);
});

test('calendário: próxima data, ano bissexto e datas que não repetem', () => {
  assert.deepEqual(nextOccurrence({ day: '2020-06-15', yearly: true }, '2026-06-03'), { next: '2026-06-15', daysUntil: 12 });
  assert.deepEqual(nextOccurrence({ day: '2020-06-15', yearly: true }, '2026-06-15'), { next: '2026-06-15', daysUntil: 0 });
  assert.deepEqual(nextOccurrence({ day: '2020-06-15', yearly: true }, '2026-12-31'), { next: '2027-06-15', daysUntil: 166 });
  assert.equal(nextOccurrence({ day: '2020-02-29', yearly: true }, '2026-01-10').next, '2026-02-28');
  assert.equal(nextOccurrence({ day: '2024-02-29', yearly: true }, '2028-01-10').next, '2028-02-29');
  assert.deepEqual(nextOccurrence({ day: '2026-03-10', yearly: false }, '2026-03-12'), { next: '2026-03-10', daysUntil: -2 });
});

test('calendário: lembra 7 e 1 dia antes, uma vez só', async () => {
  const ana = await signUp('remana');
  const leo = await signUp('remleo');
  await call('POST', '/couple', { token: leo.token, body: { code: ana.profile.inviteCode } });
  const day = todayBr(new Date(Date.now() + 7 * 86_400_000));
  await call('POST', '/events', { token: ana.token, body: { title: 'Viagem', day, kind: 'trip', yearly: false } });
  const calls = [];
  const spy = async (ids, message) => { calls.push({ ids, message }); };
  const now = new Date();
  await sendEventReminders({ db, pusher: spy, now });
  await sendEventReminders({ db, pusher: spy, now });
  const mine = calls.filter((c) => /Viagem/.test(c.message.body));
  assert.equal(mine.length, 1, 'não repete');
  assert.equal(mine[0].ids.length, 2, 'avisa os dois');
  await sendEventReminders({ db, pusher: spy, now: new Date(Date.now() + 6 * 86_400_000) });
  assert.equal(calls.filter((c) => /Viagem/.test(c.message.body)).length, 2, 'e de novo na véspera');
});

test('lista de desejos: o par vê e marca comprado, o dono nunca vê a marca', async () => {
  const ana = await signUp('wishana');
  const leo = await signUp('wishleo');
  assert.equal((await call('GET', '/wishes', { token: ana.token })).statusCode, 409);
  await call('POST', '/couple', { token: leo.token, body: { code: ana.profile.inviteCode } });

  const created = await call('POST', '/wishes', { token: ana.token, body: { title: 'Perfume', kind: 'gift', note: 'o azul' } });
  assert.equal(created.statusCode, 201);
  assert.equal(created.json().bought, undefined);
  const id = created.json().id;
  assert.equal((await call('POST', '/wishes', { token: ana.token, body: { title: ' ', kind: 'gift' } })).statusCode, 400);
  assert.equal((await call('POST', '/wishes', { token: ana.token, body: { title: 'x', kind: 'carro' } })).statusCode, 400);

  // O par vê a lista da Ana como "partner" e marca comprado.
  const seen = (await call('GET', '/wishes', { token: leo.token })).json();
  assert.equal(seen.mine.length, 0);
  assert.deepEqual(seen.partner[0], { id, title: 'Perfume', kind: 'gift', note: 'o azul', bought: false });
  assert.equal((await call('POST', `/wishes/${id}/bought`, { token: leo.token, body: { bought: true } })).json().bought, true);

  // A Ana não marca o próprio desejo, e não vê a marca em lugar nenhum.
  assert.equal((await call('POST', `/wishes/${id}/bought`, { token: ana.token, body: { bought: false } })).statusCode, 404);
  const mine = await call('GET', '/wishes', { token: ana.token });
  assert.ok(!mine.body.includes('bought'), 'a resposta do dono não pode ter nem a palavra bought');
  const edited = await call('PUT', `/wishes/${id}`, { token: ana.token, body: { title: 'Perfume novo', kind: 'gift' } });
  assert.ok(!edited.body.includes('bought'));
  assert.equal((await call('GET', '/wishes', { token: leo.token })).json().partner[0].bought, true, 'editar não desmarca');

  // O par não edita nem apaga o que não é dele.
  assert.equal((await call('PUT', `/wishes/${id}`, { token: leo.token, body: { title: 'x', kind: 'gift' } })).statusCode, 404);
  await call('DELETE', `/wishes/${id}`, { token: leo.token });
  assert.equal((await call('GET', '/wishes', { token: ana.token })).json().mine.length, 1);
  await call('DELETE', `/wishes/${id}`, { token: ana.token });
  assert.equal((await call('GET', '/wishes', { token: ana.token })).json().mine.length, 0);
});

test('pensando em você: um toque avisa o par, conta a semana e tem intervalo', async () => {
  const ana = await signUp('hugana');
  const leo = await signUp('hugleo');
  assert.equal((await call('POST', '/hugs', { token: ana.token })).statusCode, 409);
  await call('POST', '/couple', { token: leo.token, body: { code: ana.profile.inviteCode } });
  sent.length = 0;

  const first = await call('POST', '/hugs', { token: ana.token });
  assert.equal(first.statusCode, 201);
  assert.deepEqual([first.json().sent, first.json().received], [1, 0]);
  assert.equal(sent.length, 1);
  assert.match(sent[0].message.body, /Hugana|hugana|pensando em você/i);

  const again = await call('POST', '/hugs', { token: ana.token });
  assert.equal(again.json().sent, 1, 'toque seguido não conta de novo');
  assert.equal(sent.length, 1, 'nem avisa de novo');

  const theirs = await call('GET', '/hugs', { token: leo.token });
  assert.deepEqual([theirs.json().sent, theirs.json().received], [0, 1]);
  assert.ok(theirs.json().lastReceivedAt);
});

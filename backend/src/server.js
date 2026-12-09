import { buildApp } from './app.js';
import { openDb } from './db.js';
import { createCustomTokens, createVerifier } from './firebase.js';
import { sendEventReminders } from './events.js';
import { createPusher } from './push.js';

const env = process.env;
const production = env.NODE_ENV === 'production';
if (production && !env.DATABASE_URL) throw new Error('Defina DATABASE_URL em produção.');

const db = await openDb({ url: env.DATABASE_URL, dataDir: env.DATA_DIR || './.data' });
const pusher = createPusher({ serviceAccount: env.FIREBASE_SERVICE_ACCOUNT, projectId: env.FIREBASE_PROJECT_ID, db });
const app = await buildApp({
  db,
  verifier: createVerifier({ projectId: env.FIREBASE_PROJECT_ID }),
  customTokens: createCustomTokens({ serviceAccount: env.FIREBASE_SERVICE_ACCOUNT }),
  pusher,
  trustProxy: env.TRUST_PROXY === 'true',
  logger: true,
});
// Lembretes do calendário: ao ligar e de hora em hora (o que já foi avisado não repete).
if (pusher) {
  const remind = () => sendEventReminders({ db, pusher }).catch((error) => app.log.error(error));
  remind();
  const timer = setInterval(remind, 3_600_000);
  app.addHook('onClose', () => clearInterval(timer));
}
app.addHook('onClose', () => db.close());
for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => app.close().then(() => process.exit(0)));
await app.listen({ port: Number(env.PORT || 3000), host: env.HOST || '127.0.0.1' });

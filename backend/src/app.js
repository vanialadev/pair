import rateLimit from '@fastify/rate-limit';
import Fastify from 'fastify';
import { accountRoutes } from './account.js';
import { authRoutes } from './auth.js';

/**
 * verifier: confere o token do Firebase e devolve { uid, email, name }.
 * pusher: (userIds, { title, body }) => envia notificação (ou null sem chave de serviço).
 * customTokens: (uid) => token para entrar com Face ID depois de sair (ou null se não houver chave de serviço).
 */
export async function buildApp({ db, verifier, customTokens = null, pusher = null, authLimit = 10, logger = false, trustProxy = false }) {
  const app = Fastify({ logger, trustProxy, bodyLimit: 64 * 1024 });

  app.setErrorHandler((error, request, reply) => {
    if (error.validation) return reply.code(400).send({ error: 'Confira os dados enviados.' });
    if (error.statusCode === 429) return reply.code(429).send({ error: 'Muitas tentativas. Espere um minuto.' });
    if (error.statusCode < 500) return reply.code(error.statusCode).send({ error: 'Requisição inválida.' });
    request.log.error(error);
    return reply.code(500).send({ error: 'Algo deu errado. Tente de novo.' });
  });

  await app.register(rateLimit, { global: false });
  app.get('/health', async () => ({ ok: true }));
  await app.register(authRoutes, { db, customTokens, authLimit });
  await app.register(accountRoutes, { db, verifier, authLimit, pusher: pusher ?? (async () => {}) });
  return app;
}

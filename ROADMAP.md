# Pair: plano

Decisões já tomadas:
- Backend próprio (Node + Postgres no Render/Neon), como no Conquistas. **A conta e os dados ficam nele.**
- Firebase (decidido em conversa): **login (Firebase Auth)**, **notificações push (FCM)**, **fotos (Storage)**, falhas (Crashlytics) e métricas.
  - Firebase Auth faz cadastro, login e "esqueci a senha" (some o envio de e-mail do nosso servidor). O servidor só confere o token do Firebase e guarda os dados do casal.
  - Entrar só com Face ID continua: o servidor reconhece a chave do aparelho e emite um token de acesso do Firebase (custom token).
  - Fotos vão direto do app para o Storage (não passam pelo servidor, que fica menor e mais barato).
  - Falta: você criar o projeto no Firebase e me passar o `google-services.json`, o `GoogleService-Info.plist` e a chave de serviço (essa só no Render, nunca no app).
  - Hospedagem do servidor: Render (você já tem conta).
- Grátis com anúncios + Premium (mensal, anual ou vitalício). Um paga, o casal usa.
- Teste grátis: 7 dias no mensal, 30 no anual. Vitalício não tem teste.

## Fase 1: base (esta)
Cadastro, login, recuperar senha, sessão de 30 dias, Face ID/digital, tema claro/escuro, conexão do casal por código, excluir conta.

## Fase 2: o dia a dia do casal
Metas, tarefas, filmes, planejamento da semana, alimentação, finanças.

## Fase 3: carinho e conversa
Chat, fotos, mural, "coisas que eu mandaria pro meu amor", mensagens de carinho e convites para conversar ("precisamos conversar", "isso não foi legal"). Push pelo Firebase.
Falta decidir onde guardar as fotos (Firebase Storage é o candidato).

## Ideias para o casal (detalhadas)
1. **Calendário do casal** (FEITO no código: servidor, Android e iOS; falta testar em aparelho): aniversário de namoro/casamento, aniversário de cada um, viagens. Contagem regressiva na home ("faltam 12 dias") e push 1 semana e 1 dia antes. Os dois veem e editam.
2. **Pergunta do dia sincronizada** (fase 3): uma pergunta nova por dia para os dois; a resposta do outro só aparece depois da sua; histórico salvo para reler; push "seu amor já respondeu".
3. **Lista de desejos** (FEITO no código: servidor, Android e iOS; o servidor nunca manda a marca "comprado" ao dono): cada um mantém a sua (presentes, lugares); o par vê a do outro; "comprado" fica escondido de quem é dono da lista.
4. **Botão "Pensando em você"** (FEITO no código: servidor, Android e iOS; falta só o modo distância com contagem até o encontro; fase 3): um toque na home manda carinho (push + animação); contador de carinhos da semana; modo distância com contagem até o próximo encontro, digitada pelo casal.
5. **Linha do tempo "Nossa história"** (fase 3 ou 4): marcos com foto e data (Storage); notificação "Hoje faz X anos"; alimenta os cartões da fase 4, só o que o casal escolher.
6. **Widget do casal** (fase 2 ou 3): foto dos dois, dias juntos e próxima contagem na tela inicial; toque abre a home. (iOS: WidgetKit; Android: Glance.)
7. **Quiz a dois** (fase 3): "quem é mais provável..." e "você me conhece?", cada um no seu celular, em turnos (reaproveita "Vez de [nome]"); placar acumulado.
Notas: push e Storage já estão no plano; o resto é dado no servidor. Tudo some ao excluir a conta.

## Fase 4: compartilhar na internet
Cartões com números do casal (tempo juntos, metas cumpridas) para as redes. Só vai o que a pessoa escolher; chat e finanças nunca.

## Fase 5: dinheiro
- Anúncios: AdMob, com os avisos de consentimento (LGPD e rastreamento no iOS). Sem anúncio no chat e nas conversas difíceis.
- Compras: App Store e Google Play (obrigatório para conteúdo digital). Sugestão: RevenueCat para validar recibos nas duas lojas.
- Premium do casal controlado pelo servidor.

## Fase 6: publicar
Política de privacidade, termos, ícone, telas das lojas.

## O que só você pode criar
Projeto no Firebase, conta no AdMob, Apple Developer (US$ 99/ano), Google Play Console (US$ 25), serviços no Render, Neon e Brevo.

## Servidor em produção
- Render (plano grátis): https://pair-api-ozov.onrender.com, criado pelo `render.yaml`. **Deploy automático:** o Render não recebe o aviso do GitHub, então uma GitHub Action (`.github/workflows/deploy.yml`) chama o Deploy Hook (secret `RENDER_DEPLOY_HOOK`) a cada push que mude `backend/` ou `render.yaml`. Também dá para rodar à mão na aba Actions.
- Banco: Neon (projeto `pair`, região Oregon), endereço na variável `DATABASE_URL` do Render. O servidor grátis dorme sem uso e a primeira chamada pode levar ~50 s.
- `FIREBASE_SERVICE_ACCOUNT` já está no Render (Face ID depois de sair testado em produção; push real confirmado em celular Android (Xiaomi) em 2026-12-09; iOS segue sem APNs).
- Os apps ainda apontam para o servidor local (`API_URL`); trocar para a URL acima ao gerar a versão de teste/produção.

## Estado do login (Firebase)
- Feito: cadastro, login e "esqueci a senha" pelo Firebase Auth (API REST, direto no código compartilhado); servidor confere o token do Firebase; Face ID depois de sair via chave do aparelho.
- Para o Face ID depois de sair funcionar em produção: variável `FIREBASE_SERVICE_ACCOUNT` (chave de serviço em JSON) no Render. Sem ela o app avisa e pede e-mail e senha.
- Mudou: redefinir a senha pelo link do Firebase não derruba mais o acesso por Face ID dos aparelhos. Para derrubar, desligue o Face ID em Ajustes ou saia de todos os aparelhos.
- Push (FCM): feito no código. O app registra o endereço do aparelho (`POST /push-token`), o servidor avisa o par quando o casal se conecta e esquece aparelhos que desinstalaram. O envio só funciona com `FIREBASE_SERVICE_ACCOUNT`; sem ela o servidor segue sem push.
  - Android: Firebase Messaging + permissão de notificação (Android 13+). Falta testar em aparelho.
  - iOS: Firebase Messaging por Swift Package; precisa da chave APNs (.p8) enviada no Firebase (Project settings → Cloud Messaging) e de conta Apple Developer paga para o push funcionar de verdade. O arquivo `Pair.entitlements` (push) pode impedir compilar em aparelho com conta gratuita: se acontecer, remova `CODE_SIGN_ENTITLEMENTS`.
- Falta: Storage das fotos (exige plano Blaze); alerta de orçamento de US$ 1 quando ativar o Blaze.

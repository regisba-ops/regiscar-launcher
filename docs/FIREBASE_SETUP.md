# 🔥 Guia Rápido (3 Minutos) — Ativar REGISCAR Cloud 4.0 a Custo R$ 0

Este guia ativa o **Login com Conta Google**, o **Portal Web "Minha Garagem REGISCAR"** (`portal.html`), o **Rastreamento GPS Online**, o **Envio de Arquivos** e o **Acesso às Câmeras/DVR** usando **100% planos gratuitos (sem cartão de crédito)**:
- **Firebase Spark (Gratuito):** Login Google (50.000 usuários/mês) + Realtime Database (1 GB + 10 GB/mês).
- **Google Drive do próprio usuário:** 15 GB gratuitos na conta Google de cada motorista para vídeos DVR, fotos e arquivos!

---

## Passo 1 — Criar Projeto Gratuito no Firebase Console
1. Acesse [https://console.firebase.google.com](https://console.firebase.google.com) com sua conta Google.
2. Clique em **Adicionar projeto** → nome sugerido: `regiscar-cloud` → desative Google Analytics se quiser acelerar → **Criar projeto** (plano **Spark — Gratuito**, sem cartão).

## Passo 2 — Ativar Login com Google (Authentication)
1. No menu esquerdo: **Criação → Authentication → Vamos começar**.
2. Na aba **Sign-in method**, clique em **Google** → ative a chave → informe seu e-mail de suporte → **Salvar**.
3. Na aba **Settings → Domínios autorizados**, clique em **Adicionar domínio** e adicione:
   ```
   regisba-ops.github.io
   ```

## Passo 3 — Criar Realtime Database + Regras Privadas por Motorista
1. No menu esquerdo: **Criação → Realtime Database → Criar banco de dados** (escolha região `us-central1` → **Iniciar no modo bloqueado**).
2. Copie a URL do banco (ex.: `https://regiscar-cloud-default-rtdb.firebaseio.com`).
3. Na aba **Regras (Rules)**, cole exatamente estas regras e clique em **Publicar**:

```json
{
  "rules": {
    "users": {
      "$uid": {
        ".read": "auth != null && auth.uid == $uid",
        ".write": "auth != null && auth.uid == $uid"
      }
    },
    "pairing": {
      "$code": {
        ".read": true,
        ".write": true
      }
    }
  }
}
```
> **Privacidade garantida:** cada usuário autenticado com Google só consegue ler e gravar dentro de `/users/<seu_proprio_uid>/`. Nenhum motorista vê dados, GPS ou fotos de outro usuário!

## Passo 4 — (Opcional p/ Vídeos MP4 Grandes) Ativar Google Drive API
1. Acesse [https://console.cloud.google.com/apis/library/drive.googleapis.com](https://console.cloud.google.com/apis/library/drive.googleapis.com) selecionando o mesmo projeto `regiscar-cloud`.
2. Clique em **Ativar (Enable)**. O Portal já solicita apenas o escopo seguro `drive.file` (acessa somente os arquivos enviados/criados pelo próprio REGISCAR).

## Passo 5 — Colar a Configuração Web no Portal
1. No Firebase Console: **⚙ Configurações do projeto → Seus aplicativos → ícone Web (`</>`)** → registre `REGISCAR Portal`.
2. Copie o objeto `firebaseConfig` (`apiKey`, `authDomain`, `databaseURL`, `projectId`, `appId`).
3. Cole em `docs/regiscar-cloud-config.js` (e faça `git push`) **OU** cole diretamente na aba **⚙ Configurar Firebase** dentro do próprio [portal.html](https://regisba-ops.github.io/regiscar-launcher/portal.html) para testar imediatamente!
4. Na central multimídia, abra **Config. → ☁ Conta & Portal Web**, cole a `databaseURL` uma única vez e escaneie o **QR Code** com seu celular!

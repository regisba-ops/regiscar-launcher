# RegisCar Launcher (K4811 / Lelong LE-6321)

Launcher automotiva personalizada desenvolvida sob medida para centrais multimídia **Android 10 (1280×720 QLED — plataforma K4811 NWD / Lelong LE-6321)**.

## Principais Recursos (v2.5.0)

1. **Central de Atualizações OTA via GitHub (Novo na v2.4.0):**
   - Acesse **Config. → Atualizações (GitHub)** para consultar todas as versões publicadas neste repositório.
   - Baixe e instale novas versões diretamente pela central via Wi-Fi com barra de progresso em tempo real.
   - Suporte a **Voltar para versão anterior (Downgrade)**: baixa o APK desejado em `/sdcard/Download/` mantendo 100% dos seus dados preservados em `/sdcard/RegisCar/`.
2. **Painel Principal em 3 Cartões:**
   - **Cartão Esquerdo (`Carro | Waze | Maps`):** Animação de estrada noturna com velocímetro GPS e garagem de carros vistos pela traseira (Honda Fit 2007 Prata padrão + HR-V 2021/2027, CR-V 2015, Civic G10 e Top 2026 Brasil), além de mapa ao vivo com trânsito em estilo Waze ou Google Maps.
   - **Cartão Central (`Áudio & Controles`):** Rádio K4811 ao vivo com logomarcas das emissoras, botões `<<` e `>>` que navegam numericamente entre as estações cadastradas, integração com Spotify, YouTube Music e MP3, além de atalhos diretos para Bluetooth, CarPlay/ZLink, DSP e controles de Volume/Mudo nativos da K4811.
   - **Cartão Direito (`Vídeo • YouTube`):** Player de vídeo embutido na tela principal (carregamento sob demanda para não interferir no áudio do Rádio FM) com modo expandido em 94% da tela e suporte a canais Web, MP4 locais e apps de TV.
3. **Barra Superior de Ações Rápidas & Dock com 12 Atalhos:**
   - **Tela Off** (apaga a tela / backlight mantendo o som), **Limpar RAM**, **Desligar**, Clima ao vivo por GPS, **Bordo**, **Config.**, Data e Hora.
   - **Dock inferior personalizável com 12 aplicativos** (6 iniciais + 6 espaços `+ Adicionar` clicáveis; toque longo permite trocar ou remover atalhos) + botão **Todos Apps** com ícone vetorial 3×3.
4. **Garagem com Busca Online & Computador de Bordo:**
   - Pesquise qualquer carro pela internet e adicione fotos da traseira diretamente na garagem (`/sdcard/RegisCar/cars/`).
   - Cadastro do veículo, controle de abastecimentos (Gasolina, Etanol, Diesel), gravação automática de trajetos por GPS com aviso do último percurso na tela inicial e exportação de relatórios (`CSV` e `TXT`).

## Como Instalar / Atualizar na Central Multimídia

1. Baixe o arquivo `RegisCar-Launcher-vX.Y.Z.apk` mais recente na aba **[Releases](https://github.com/regisba-ops/regiscar-launcher/releases)** (ou atualize direto pela aba **Atualizações (GitHub)** dentro do próprio launcher).
2. A partir da versão **v2.4.0**, todas as futuras atualizações e retornos de versão podem ser feitos direto pela tela da central!

## Compilação Local (Windows + PowerShell)

```powershell
powershell -ExecutionPolicy Bypass -File ".\build_apk.ps1"
```

> **Segurança:** A chave de assinatura (`regiscar_launcher.jks`) nunca é incluída no repositório GitHub (listada no `.gitignore`).

## Aplicativo Companheiro

- **[RegisCar Rádio com Logomarcas](https://github.com/regisba-ops/k4811-radio)** — App próprio de Rádio FM/AM em código aberto integrado ao widget central do RegisCar Launcher.
- **[RegisCar Player](https://github.com/regisba-ops/regiscar-player)** — Player automotivo de MP3/USB/Pastas com busca automática de capas online integrado ao cartão central do RegisCar Launcher.

## Licença (Código Aberto)

Este projeto é distribuído sob a licença **[MIT](LICENSE)** — você pode usar, estudar, modificar e compartilhar o código-fonte livremente mantendo os créditos originais.

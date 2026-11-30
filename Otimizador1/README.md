# Otimizador Android (v1)

App nativo em Kotlin que aplica, pelo Shizuku, ajustes do sistema para deixar o celular mais liso em jogos (Free Fire), sem delay de tela e com menos gasto de bateria. Usa a mesma estrutura, layout e conexão com o Shizuku do Proxy Android v3.

## Funções
Cada função tem um interruptor que aplica na hora, e há dois botões: **ATIVAR COMBO (TUDO)** e **DESATIVAR TUDO (RESTAURAR)**.

1. **Desempenho para jogos**: animações em 0, renderizador `skiagl`, modo Desempenho do Free Fire (normal e MAX, se instalados) e limpeza de apps em segundo plano.
2. **Zero delay**: cursor rápido (`pointer_speed 5`), toque longo e multi-toque em 250 ms.
3. **Economia de bateria**: desliga busca de Wi-Fi/Bluetooth em segundo plano, liga bateria adaptável e tira o Google Play Services da lista de exceção do modo soneca.

Ao ativar, o app guarda os valores originais do aparelho. Ao desativar, devolve esses valores. Se não houver original guardado, usa os padrões: animações 1, cursor 3, toque longo 400 ms, multi-toque 300 ms.

## Gerar APK pelo GitHub
1. Envie o conteúdo desta pasta para um repositório GitHub.
2. Abra a aba **Actions** e execute **Build APK** (ou espere o build automático ao enviar para `main`).
3. Baixe o artefato **Otimizador-debug**.

## Requisitos
Shizuku rodando e autorizado (página **Conectar** do app). No Xiaomi/HyperOS, ative também **Depuração USB (configurações de segurança)** nas Opções do desenvolvedor, senão o `settings put` é bloqueado.

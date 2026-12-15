# Protocolo Request-Reply em Java (UDP)

Implementação do protocolo **Request-Reply** sobre sockets UDP (`DatagramSocket`).

---

## 1. O que é o protocolo Request-Reply

O protocolo Request-Reply é um padrão de comunicação síncrona e bilateral entre um cliente e um servidor: o cliente envia uma mensagem de requisição (*Request*) solicitando a execução de uma operação remota e fica bloqueado até receber a mensagem de resposta (*Reply*) correspondente.

Como o transporte escolhido é **UDP**, a rede não garante entrega nem ordem dos pacotes. Por isso, o próprio protocolo implementa controle de falhas por omissão e duplicação usando:

- **`requestId` sequencial** combinado com o endereço IP e a porta do cliente para identificar cada chamada de forma única;
- **Timeout e retransmissão** no cliente quando a resposta não chega no prazo;
- **Filtro de duplicatas e histórico de respostas** no servidor para evitar que operações não idempotentes (como incrementar um contador) sejam executadas mais de uma vez.

---

## 2. Diagrama da troca cliente-servidor

```text
Cliente                                          Servidor
   |                                                |
   |  doOperation(s, opId, args)                    |  getRequest() [bloqueado]
   |  ------------------------------------------->  |
   |       REQUEST (requestId=1, opId, args)        |  executa operação
   |                                                |  guarda resposta no histórico
   |  [aguarda resposta com timeout de 1 s]         |  sendReply(reply, ip, porta)
   |  <-------------------------------------------  |
   |       REPLY (requestId=1, status + resultado)  |
   |                                                |
```

Em caso de perda da resposta (protocolo **RR** com semântica *at-most-once*):

```text
Cliente                                          Servidor
   |                                                |
   |  REQUEST (requestId=1, increment)              |
   |  ------------------------------------------->  |  executa increment (contador = 1)
   |  [timeout 1 s]          X <--- REPLY perdida   |  salva REPLY no histórico
   |                                                |
   |  REQUEST (requestId=1, increment) [reenvio]    |
   |  ------------------------------------------->  |  detecta duplicata no histórico
   |  <-------------------------------------------  |  reenvia REPLY salva (NÃO incrementa)
   |       REPLY (requestId=1, resultado = 1)       |
```

---

## 3. Formato da mensagem

Todas as mensagens são empacotadas em bytes com `DataOutputStream` e desempacotadas na mesma ordem com `DataInputStream`. O tamanho máximo de um datagrama é **8 KB (8192 bytes)**.

| Campo | Tipo | Conteúdo |
|---|---|---|
| `messageType` | `int` | `0` = Request, `1` = Reply |
| `requestId` | `int` | Sequencial, gerado pelo cliente (único junto com IP e porta do remetente) |
| `remoteReference` | `RemoteRef` | `host` (UTF), `port` (`int`) e `objectId` (`int`) |
| `operationId` | `int` | `1` = soma (`add`), `2` = incrementa contador (`increment`) |
| `arguments` | `int` (tamanho) + `byte[]` | Parâmetros da operação ou resultado |

Na mensagem de resposta (*Reply*), o primeiro byte de `arguments` indica o status:
- `0` = sucesso (seguido dos bytes do resultado inteiro);
- `1` = erro (seguido da mensagem de erro em UTF).

---

## 4. Tabela de métodos

| Classe | Método | O que faz | Como faz |
|---|---|---|---|
| `RemoteRef` | `RemoteRef(host, port, objectId)` | Cria uma referência remota imutável | Valida host não vazio e porta entre 1 e 65535 e armazena os campos |
| `Message` | `toBytes()` | Serializa a mensagem em bytes | Escreve todos os campos na ordem do protocolo via `DataOutputStream` e verifica o limite de 8 KB |
| `Message` | `fromBytes(data, length)` | Desserializa bytes em uma `Message` | Lê os campos com `DataInputStream`, rejeitando mensagens truncadas, maiores que 8 KB, tipo inválido ou tamanho incoerente |
| `RequestReplyClient` | `doOperation(s, operationId, arguments)` | Executa uma chamada remota síncrona | Gera `requestId`, envia Request por UDP e espera Reply com timeout de 1 s (sem reiniciar prazo ao descartar pacotes inválidos), retransmitindo o mesmo `requestId` até 5 vezes |
| `RequestReplyClient` | `close()` | Libera o socket do cliente | Fecha o `DatagramSocket` caso ainda esteja aberto |
| `RequestReplyServer` | `getRequest()` | Recebe a próxima requisição nova | Bloqueia em `receive`, ignora pacotes inválidos/não-Request e consulta o histórico por `IP:porta`: reenvia resposta se `requestId` igual, descarta se menor e retorna os bytes se novo |
| `RequestReplyServer` | `sendReply(reply, clientHost, clientPort)` | Salva no histórico e envia a resposta | Valida a mensagem Reply, substitui a última resposta guardada para o cliente e transmite o datagrama (ou simula perda se `--drop` estiver ativo) |
| `RequestReplyServer` | `lastClientHost()` / `lastClientPort()` | Expõe o endereço do último cliente | Retorna IP e porta guardados na última chamada bem-sucedida de `getRequest()` |
| `RequestReplyServer` | `close()` | Libera o socket do servidor | Fecha o `DatagramSocket` caso ainda esteja aberto |
| `Server` | `execute(operationId, arguments)` | Executa a lógica da aplicação servidora | Soma dois inteiros (`1`, idempotente) ou incrementa o contador interno (`2`, não idempotente), retornando status + resultado |
| `Server` / `Client` | `main(args)` | Aplicações de exemplo via CLI | `Server` processa requisições em loop (com `--drop=N` opcional); `Client` interpreta `add`/`increment`, chama `doOperation` e imprime o resultado |

---

## 5. Tratamento de falhas e limitações

### Tratamento de falhas
- **Perda de requisição ou resposta**: `doOperation` retransmite a mesma mensagem (mantendo o `requestId`) a cada 1 s, até 5 tentativas.
- **Respostas atrasadas ou de outros remetentes**: o cliente valida IP, porta, tipo `REPLY` e `requestId`, descartando pacotes inesperados sem reiniciar o temporizador da tentativa atual.
- **Requisições duplicadas ou fora de ordem**: o servidor mantém a última resposta por cliente (`IP:porta`). Se receber o mesmo `requestId`, reenvia a resposta salva sem reexecutar; se receber um `requestId` menor, descarta.
- **Limpeza do histórico (protocolo RR)**: quando o cliente envia um novo `requestId`, fica implícito que recebeu a resposta anterior, e a nova resposta substitui a anterior no histórico.

### Limitações conhecidas
- **Servidor single-thread**: atende uma requisição por vez, priorizando simplicidade didática.
- **Histórico apenas em memória**: reinicializar o servidor apaga o histórico e o contador; também não há expiração por tempo para clientes inativos.
- **Sem segurança**: os datagramas trafegam em texto claro, sem autenticação ou criptografia.
- **Limite de 8 KB por mensagem**: adequado para chamadas pequenas sobre UDP; payloads maiores exigem fragmentação ou uso de TCP.

---

## 6. Requisitos, compilação e testes

### Requisitos
- Java 17 ou superior (sem bibliotecas externas nem ferramentas de build).

### Compilação

```bash
javac -encoding UTF-8 -d out src/*.java
```

### Testes

| # | Teste | Comandos | Resultado esperado |
|---|---|---|---|
| 1 | Soma | `java -cp out Server 5000` e, em outro terminal, `java -cp out Client localhost 5000 add 2 3` | `5` |
| 2 | Contador | `java -cp out Client localhost 5000 increment` duas vezes | `1` e depois `2` |
| 3 | Servidor desligado | Parar o servidor e rodar `java -cp out Client localhost 5000 add 2 3` | 5 tentativas e mensagem de erro |
| 4 | Resposta perdida | `java -cp out Server 5000 --drop=1` e depois `java -cp out Client localhost 5000 increment` | Cliente retransmite e recebe `1`. Servidor registra duplicata e **não** incrementa de novo |

---

## 7. Referência

- COULOURIS, George; DOLLIMORE, Jean; KINDBERG, Tim; BLAIR, Gordon. *Sistemas Distribuídos: Conceitos e Projeto*. 5ª ed. Bookman, Capítulo 5 (Seção 5.2 — Protocolo de requisição-resposta).

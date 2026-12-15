import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class Server {

    public static final int OP_ADD = 1;
    public static final int OP_INCREMENT = 2;
    public static final byte STATUS_OK = 0;
    public static final byte STATUS_ERROR = 1;

    private int counter = 0;

    public static void main(String[] args) {
        if (args.length < 1 || args.length > 2) {
            System.err.println("Uso: java -cp out Server <porta> [--drop=N]");
            System.exit(1);
        }

        int port;
        int dropCount = 0;
        try {
            port = Integer.parseInt(args[0]);
            if (args.length == 2) {
                if (!args[1].startsWith("--drop=")) {
                    throw new IllegalArgumentException("Opção inválida: " + args[1]);
                }
                dropCount = Integer.parseInt(args[1].substring("--drop=".length()));
            }
        } catch (IllegalArgumentException e) {
            System.err.println("Argumentos inválidos: " + e.getMessage());
            System.err.println("Uso: java -cp out Server <porta> [--drop=N]");
            System.exit(1);
            return;
        }

        Server app = new Server();
        try (RequestReplyServer rrServer = new RequestReplyServer(port, dropCount)) {
            System.out.println("[Servidor] Escutando na porta UDP " + port
                    + (dropCount > 0 ? " (descartando as primeiras " + dropCount + " respostas)" : ""));

            while (true) {
                byte[] requestBytes = rrServer.getRequest();
                Message request = Message.fromBytes(requestBytes, requestBytes.length);

                System.out.println("[Servidor] Executando requestId=" + request.getRequestId()
                        + " op=" + request.getOperationId()
                        + " de " + rrServer.lastClientHost().getHostAddress() + ":" + rrServer.lastClientPort());

                byte[] result = app.execute(request.getOperationId(), request.getArguments());
                Message reply = new Message(
                        Message.REPLY,
                        request.getRequestId(),
                        request.getRemoteReference(),
                        request.getOperationId(),
                        result
                );

                rrServer.sendReply(reply.toBytes(), rrServer.lastClientHost(), rrServer.lastClientPort());
            }
        } catch (IOException e) {
            System.err.println("[Servidor] Erro de E/S: " + e.getMessage());
            System.exit(1);
        }
    }

    public byte[] execute(int operationId, byte[] arguments) throws IOException {
        if (operationId == OP_ADD) {
            if (arguments == null || arguments.length != 8) {
                return encodeError("A operação soma exige exatamente 2 inteiros (8 bytes).");
            }
            try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(arguments))) {
                int a = dis.readInt();
                int b = dis.readInt();
                int sum = a + b;
                System.out.println("[Servidor] Soma: " + a + " + " + b + " = " + sum);
                return encodeOkInt(sum);
            }
        }

        if (operationId == OP_INCREMENT) {
            counter++;
            System.out.println("[Servidor] Contador incrementado para: " + counter);
            return encodeOkInt(counter);
        }

        return encodeError("Operação desconhecida: " + operationId);
    }

    private static byte[] encodeOkInt(int value) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            dos.writeByte(STATUS_OK);
            dos.writeInt(value);
        }
        return baos.toByteArray();
    }

    private static byte[] encodeError(String message) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            dos.writeByte(STATUS_ERROR);
            dos.writeUTF(message);
        }
        return baos.toByteArray();
    }
}

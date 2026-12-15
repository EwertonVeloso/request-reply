import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class Client {

    private static final int DEFAULT_OBJECT_ID = 1;

    public static void main(String[] args) {
        if (args.length < 3) {
            printUsage();
            System.exit(1);
        }

        String host = args[0];
        int port;
        try {
            port = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            System.err.println("Porta inválida: " + args[1]);
            printUsage();
            System.exit(1);
            return;
        }

        String operation = args[2];
        int operationId;
        byte[] arguments;

        try {
            if ("add".equalsIgnoreCase(operation)) {
                if (args.length != 5) {
                    printUsage();
                    System.exit(1);
                    return;
                }
                int a = Integer.parseInt(args[3]);
                int b = Integer.parseInt(args[4]);
                operationId = Server.OP_ADD;
                arguments = encodeTwoInts(a, b);
            } else if ("increment".equalsIgnoreCase(operation)) {
                if (args.length != 3) {
                    printUsage();
                    System.exit(1);
                    return;
                }
                operationId = Server.OP_INCREMENT;
                arguments = new byte[0];
            } else {
                System.err.println("Operação desconhecida: " + operation);
                printUsage();
                System.exit(1);
                return;
            }
        } catch (NumberFormatException e) {
            System.err.println("Os operandos de 'add' devem ser inteiros válidos.");
            System.exit(1);
            return;
        } catch (IOException e) {
            System.err.println("Erro ao empacotar argumentos: " + e.getMessage());
            System.exit(1);
            return;
        }

        RemoteRef serverRef = new RemoteRef(host, port, DEFAULT_OBJECT_ID);

        try (RequestReplyClient client = new RequestReplyClient()) {
            byte[] replyArgs = client.doOperation(serverRef, operationId, arguments);
            printResult(replyArgs);
        } catch (IOException e) {
            System.err.println("[Cliente] Erro na operação remota: " + e.getMessage());
            System.exit(1);
        }
    }

    private static byte[] encodeTwoInts(int a, int b) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            dos.writeInt(a);
            dos.writeInt(b);
        }
        return baos.toByteArray();
    }

    private static void printResult(byte[] replyArgs) throws IOException {
        if (replyArgs == null || replyArgs.length < 1) {
            throw new IOException("Resposta vazia recebida do servidor.");
        }
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(replyArgs))) {
            byte status = dis.readByte();
            if (status == Server.STATUS_OK) {
                int result = dis.readInt();
                System.out.println(result);
            } else if (status == Server.STATUS_ERROR) {
                String errorMessage = dis.readUTF();
                System.err.println("[Cliente] Erro retornado pelo servidor: " + errorMessage);
                System.exit(1);
            } else {
                throw new IOException("Status de resposta desconhecido: " + status);
            }
        }
    }

    private static void printUsage() {
        System.err.println("Uso:");
        System.err.println("  java -cp out Client <host> <porta> add <a> <b>");
        System.err.println("  java -cp out Client <host> <porta> increment");
    }
}

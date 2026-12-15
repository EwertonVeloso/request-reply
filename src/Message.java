import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

public class Message {

    public static final int REQUEST = 0;
    public static final int REPLY = 1;
    public static final int MAX_SIZE = 8192;

    private final int messageType;
    private final int requestId;
    private final RemoteRef remoteReference;
    private final int operationId;
    private final byte[] arguments;

    public Message(int messageType, int requestId, RemoteRef remoteReference, int operationId, byte[] arguments) {
        if (messageType != REQUEST && messageType != REPLY) {
            throw new IllegalArgumentException("Tipo de mensagem inválido: " + messageType);
        }
        if (remoteReference == null) {
            throw new IllegalArgumentException("A referência remota não pode ser nula.");
        }
        this.messageType = messageType;
        this.requestId = requestId;
        this.remoteReference = remoteReference;
        this.operationId = operationId;
        this.arguments = arguments == null ? new byte[0] : Arrays.copyOf(arguments, arguments.length);
    }

    public byte[] toBytes() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            dos.writeInt(messageType);
            dos.writeInt(requestId);
            dos.writeUTF(remoteReference.getHost());
            dos.writeInt(remoteReference.getPort());
            dos.writeInt(remoteReference.getObjectId());
            dos.writeInt(operationId);
            dos.writeInt(arguments.length);
            dos.write(arguments);
        }
        byte[] bytes = baos.toByteArray();
        if (bytes.length > MAX_SIZE) {
            throw new IllegalArgumentException(
                    "Mensagem excede o limite máximo de " + MAX_SIZE + " bytes (" + bytes.length + " bytes).");
        }
        return bytes;
    }

    public static Message fromBytes(byte[] data, int length) {
        if (data == null || length <= 0 || length > data.length || length > MAX_SIZE) {
            throw new IllegalArgumentException("Tamanho de mensagem inválido: " + length);
        }
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(data, 0, length))) {
            int messageType = dis.readInt();
            if (messageType != REQUEST && messageType != REPLY) {
                throw new IllegalArgumentException("Tipo de mensagem inválido: " + messageType);
            }
            int requestId = dis.readInt();
            String host = dis.readUTF();
            int port = dis.readInt();
            int objectId = dis.readInt();
            int operationId = dis.readInt();
            int argLength = dis.readInt();

            if (argLength < 0 || argLength > dis.available()) {
                throw new IllegalArgumentException("Tamanho de argumentos incoerente: " + argLength);
            }
            byte[] arguments = new byte[argLength];
            dis.readFully(arguments);

            if (dis.available() != 0) {
                throw new IllegalArgumentException("Bytes excedentes encontrados ao final da mensagem.");
            }

            RemoteRef ref = new RemoteRef(host, port, objectId);
            return new Message(messageType, requestId, ref, operationId, arguments);
        } catch (EOFException e) {
            throw new IllegalArgumentException("Mensagem truncada.", e);
        } catch (IOException e) {
            throw new IllegalArgumentException("Erro ao desserializar mensagem.", e);
        }
    }

    public int getMessageType() {
        return messageType;
    }

    public int getRequestId() {
        return requestId;
    }

    public RemoteRef getRemoteReference() {
        return remoteReference;
    }

    public int getOperationId() {
        return operationId;
    }

    public byte[] getArguments() {
        return Arrays.copyOf(arguments, arguments.length);
    }

    @Override
    public String toString() {
        String typeName = (messageType == REQUEST) ? "REQUEST" : "REPLY";
        return "Message{type=" + typeName
                + ", requestId=" + requestId
                + ", ref=" + remoteReference
                + ", op=" + operationId
                + ", argsLen=" + arguments.length + "}";
    }
}

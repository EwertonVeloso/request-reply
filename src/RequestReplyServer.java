import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public class RequestReplyServer implements AutoCloseable {

    private final DatagramSocket socket;
    private final Map<String, HistoryEntry> history = new HashMap<>();
    private int remainingDrops;

    private InetAddress lastClientHost;
    private int lastClientPort = -1;

    public RequestReplyServer(int port) throws SocketException {
        this(port, 0);
    }

    public RequestReplyServer(int port, int dropCount) throws SocketException {
        if (dropCount < 0) {
            throw new IllegalArgumentException("O número de descartes não pode ser negativo: " + dropCount);
        }
        this.socket = new DatagramSocket(port);
        this.remainingDrops = dropCount;
    }

    public byte[] getRequest() throws IOException {
        byte[] buffer = new byte[Message.MAX_SIZE + 1];

        while (true) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            socket.receive(packet);

            Message message;
            try {
                message = Message.fromBytes(packet.getData(), packet.getLength());
            } catch (IllegalArgumentException e) {
                continue;
            }

            if (message.getMessageType() != Message.REQUEST) {
                continue;
            }

            InetAddress clientHost = packet.getAddress();
            int clientPort = packet.getPort();
            String clientKey = clientKey(clientHost, clientPort);
            HistoryEntry entry = history.get(clientKey);

            if (entry != null) {
                if (message.getRequestId() == entry.requestId) {
                    System.out.println("[Servidor] Duplicata detectada (requestId=" + message.getRequestId()
                            + " de " + clientKey + "): reenviando resposta do histórico sem reexecutar.");
                    transmitDatagram(entry.replyBytes, clientHost, clientPort, entry.requestId);
                    continue;
                }
                if (message.getRequestId() < entry.requestId) {
                    System.out.println("[Servidor] Requisição antiga descartada (requestId="
                            + message.getRequestId() + " < " + entry.requestId + " de " + clientKey + ").");
                    continue;
                }
            }

            this.lastClientHost = clientHost;
            this.lastClientPort = clientPort;
            return Arrays.copyOf(packet.getData(), packet.getLength());
        }
    }

    public void sendReply(byte[] reply, InetAddress clientHost, int clientPort) throws IOException {
        if (reply == null || clientHost == null) {
            throw new IllegalArgumentException("Resposta e endereço do cliente não podem ser nulos.");
        }
        Message replyMessage = Message.fromBytes(reply, reply.length);
        if (replyMessage.getMessageType() != Message.REPLY) {
            throw new IllegalArgumentException("sendReply exige uma mensagem do tipo REPLY.");
        }

        byte[] copy = Arrays.copyOf(reply, reply.length);
        String clientKey = clientKey(clientHost, clientPort);
        history.put(clientKey, new HistoryEntry(replyMessage.getRequestId(), copy));

        transmitDatagram(copy, clientHost, clientPort, replyMessage.getRequestId());
    }

    public InetAddress lastClientHost() {
        return lastClientHost;
    }

    public int lastClientPort() {
        return lastClientPort;
    }

    @Override
    public void close() {
        if (!socket.isClosed()) {
            socket.close();
        }
    }

    private void transmitDatagram(byte[] data, InetAddress clientHost, int clientPort, int requestId)
            throws IOException {
        if (remainingDrops > 0) {
            remainingDrops--;
            System.out.println("[Servidor] Simulando perda da resposta para requestId=" + requestId
                    + " (restam " + remainingDrops + " descartes).");
            return;
        }
        DatagramPacket replyPacket = new DatagramPacket(data, data.length, clientHost, clientPort);
        socket.send(replyPacket);
    }

    private static String clientKey(InetAddress host, int port) {
        return host.getHostAddress() + ":" + port;
    }

    private static final class HistoryEntry {
        private final int requestId;
        private final byte[] replyBytes;

        private HistoryEntry(int requestId, byte[] replyBytes) {
            this.requestId = requestId;
            this.replyBytes = replyBytes;
        }
    }
}

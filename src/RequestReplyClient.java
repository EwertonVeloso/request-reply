import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeUnit;

public class RequestReplyClient implements AutoCloseable {

    public static final int TIMEOUT_MS = 1000;
    public static final int MAX_ATTEMPTS = 5;

    private final DatagramSocket socket;
    private int nextRequestId = 1;

    public RequestReplyClient() throws SocketException {
        this.socket = new DatagramSocket();
    }

    public byte[] doOperation(RemoteRef s, int operationId, byte[] arguments) throws IOException {
        if (s == null) {
            throw new IllegalArgumentException("A referência remota não pode ser nula.");
        }

        int requestId = nextRequestId++;
        Message request = new Message(Message.REQUEST, requestId, s, operationId, arguments);
        byte[] requestBytes = request.toBytes();

        InetAddress serverAddress = InetAddress.getByName(s.getHost());
        int serverPort = s.getPort();
        DatagramPacket sendPacket = new DatagramPacket(requestBytes, requestBytes.length, serverAddress, serverPort);

        byte[] receiveBuffer = new byte[Message.MAX_SIZE + 1];

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            System.out.println("[Cliente] Enviando requisição requestId=" + requestId
                    + " (tentativa " + attempt + "/" + MAX_ATTEMPTS + ") para " + s);
            socket.send(sendPacket);

            long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);

            while (true) {
                long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
                if (remainingMs <= 0) {
                    break;
                }

                socket.setSoTimeout((int) remainingMs);
                DatagramPacket receivePacket = new DatagramPacket(receiveBuffer, receiveBuffer.length);
                try {
                    socket.receive(receivePacket);
                } catch (SocketTimeoutException e) {
                    break;
                }

                if (!receivePacket.getAddress().equals(serverAddress)
                        || receivePacket.getPort() != serverPort) {
                    continue;
                }

                Message reply;
                try {
                    reply = Message.fromBytes(receivePacket.getData(), receivePacket.getLength());
                } catch (IllegalArgumentException e) {
                    continue;
                }

                if (reply.getMessageType() != Message.REPLY || reply.getRequestId() != requestId) {
                    continue;
                }

                System.out.println("[Cliente] Resposta recebida para requestId=" + requestId);
                return reply.getArguments();
            }

            System.out.println("[Cliente] Timeout aguardando resposta para requestId=" + requestId
                    + " (tentativa " + attempt + "/" + MAX_ATTEMPTS + ")");
        }

        throw new SocketTimeoutException("Sem resposta do servidor " + s
                + " após " + MAX_ATTEMPTS + " tentativas (requestId=" + requestId + ").");
    }

    @Override
    public void close() {
        if (!socket.isClosed()) {
            socket.close();
        }
    }
}

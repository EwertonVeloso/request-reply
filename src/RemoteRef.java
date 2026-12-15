import java.util.Objects;

public class RemoteRef {

    private final String host;
    private final int port;
    private final int objectId;

    public RemoteRef(String host, int port, int objectId) {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("O host não pode ser nulo ou vazio.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Porta inválida: " + port);
        }
        this.host = host;
        this.port = port;
        this.objectId = objectId;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public int getObjectId() {
        return objectId;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof RemoteRef other)) {
            return false;
        }
        return port == other.port
                && objectId == other.objectId
                && Objects.equals(host, other.host);
    }

    @Override
    public int hashCode() {
        return Objects.hash(host, port, objectId);
    }

    @Override
    public String toString() {
        return host + ":" + port + "#" + objectId;
    }
}

package pt.ua.tqs.omnicampus.simulator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/** Accepts one MQTT connection and then never answers, like an overloaded broker or a half-open network. */
final class SilentBroker implements AutoCloseable {

    /** CONNACK (MQTT 3.1.1, 3.2): packet type, remaining length, no session present, connection accepted. */
    private static final byte[] CONNACK = {0x20, 0x02, 0x00, 0x00};

    private final ServerSocket server;
    private final Thread thread;

    SilentBroker() {
        try {
            server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        thread = Thread.ofVirtual().start(this::acceptAndIgnore);
    }

    String url() {
        return "tcp://" + server.getInetAddress().getHostAddress() + ":" + server.getLocalPort();
    }

    private void acceptAndIgnore() {
        try (Socket client = server.accept()) {
            byte[] packet = new byte[1024];
            boolean connected = false;
            while (client.getInputStream().read(packet) >= 0) {
                if (!connected) {
                    client.getOutputStream().write(CONNACK);
                    connected = true;
                }
            }
        } catch (IOException e) {
            // The test is over: the client or the server socket was closed.
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() throws IOException {
        server.close();
        thread.interrupt();
    }
}

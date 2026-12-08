package net.typeblog.socks.util;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class SocksDnsRelay implements Closeable {
    private static final int TIMEOUT_MS = 4500;
    private final ServerSocket listener;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(0, 8, 15,
            TimeUnit.SECONDS, new SynchronousQueue<>(), task -> new Thread(task, "socks-dns-query"));
    private final Set<Socket> clients = new HashSet<>();
    private final String proxyHost, user, password, resolver;
    private final int proxyPort, resolverPort;
    private boolean closed;

    public SocksDnsRelay(String proxyHost, int proxyPort, String user, String password,
                         String resolver, int resolverPort) throws IOException {
        this.proxyHost = proxyHost;
        this.proxyPort = proxyPort;
        this.user = user;
        this.password = password;
        this.resolver = resolver;
        this.resolverPort = resolverPort;
        listener = new ServerSocket(0, 16, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
        new Thread(this::accept, "socks-dns-listener").start();
    }

    public int getPort() {
        return listener.getLocalPort();
    }

    private void accept() {
        try {
            while (!listener.isClosed()) {
                Socket client = listener.accept();
                if (track(client)) {
                    try {
                        workers.execute(() -> query(client));
                    } catch (RejectedExecutionException e) {
                        closeClient(client);
                    }
                }
            }
        } catch (IOException e) {
            close();
        }
    }

    private void query(Socket client) {
        try {
            client.setSoTimeout(TIMEOUT_MS);
            byte[] request = readMessage(new DataInputStream(client.getInputStream()));
            try (Socket upstream = Socks5.connect(proxyHost, proxyPort, user, password,
                    resolver, resolverPort, TIMEOUT_MS)) {
                writeMessage(new DataOutputStream(upstream.getOutputStream()), request);
                byte[] reply = readMessage(new DataInputStream(upstream.getInputStream()));
                writeMessage(new DataOutputStream(client.getOutputStream()), reply);
            }
        } catch (IOException | IllegalArgumentException | SecurityException ignored) {
            // Closing the local connection lets pdnsd report a failed DNS query.
        } finally {
            closeClient(client);
        }
    }

    private static byte[] readMessage(DataInputStream input) throws IOException {
        int length = input.readUnsignedShort();
        if (length < 12) {
            throw new IOException("Truncated DNS message");
        }
        byte[] message = new byte[length];
        input.readFully(message);
        return message;
    }

    private static void writeMessage(DataOutputStream output, byte[] message) throws IOException {
        output.writeShort(message.length);
        output.write(message);
    }

    private synchronized boolean track(Socket client) {
        if (closed) {
            Socks5.close(client);
            return false;
        }
        clients.add(client);
        return true;
    }

    private synchronized void closeClient(Socket client) {
        clients.remove(client);
        Socks5.close(client);
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        Socks5.close(listener);
        for (Socket client : clients) {
            Socks5.close(client);
        }
        clients.clear();
        workers.shutdownNow();
    }
}

package net.typeblog.socks.util;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.IDN;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public final class Socks5 {
    private Socks5() {}

    public static Socket connect(String server, int port, String user, String password,
                                 String destination, int destinationPort, int timeoutMs) throws IOException {
        if (destinationPort < 1 || destinationPort > 65535) {
            throw new IOException("Invalid destination port");
        }
        Socket proxy = new Socket(Proxy.NO_PROXY);
        try {
            proxy.connect(new InetSocketAddress(server, port), timeoutMs);
            proxy.setSoTimeout(timeoutMs);
            negotiate(proxy, user, password, destination, destinationPort);
            return proxy;
        } catch (IOException | RuntimeException e) {
            close(proxy);
            throw e;
        }
    }

    static void negotiate(Socket proxy, String user, String password, String destination,
                          int port) throws IOException {
        DataInputStream input = new DataInputStream(proxy.getInputStream());
        DataOutputStream output = new DataOutputStream(proxy.getOutputStream());
        int auth = user == null ? 0 : 2;
        output.write(new byte[]{5, 1, (byte) auth});
        if (input.readUnsignedByte() != 5 || input.readUnsignedByte() != auth) {
            throw new IOException("SOCKS5 negotiation failed");
        }
        if (auth == 2) {
            if (password == null) {
                throw new IOException("Missing SOCKS5 password");
            }
            output.writeByte(1);
            writeField(output, user.getBytes(StandardCharsets.UTF_8));
            writeField(output, password.getBytes(StandardCharsets.UTF_8));
            if (input.readUnsignedByte() != 1 || input.readUnsignedByte() != 0) {
                throw new IOException("SOCKS5 authentication failed");
            }
        }

        output.write(new byte[]{5, 1, 0});
        if (destination.indexOf(':') >= 0) {
            byte[] address = InetAddress.getByName(destination).getAddress();
            output.writeByte(address.length == 16 ? 4 : 1);
            output.write(address);
        } else if (destination.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) {
            output.writeByte(1);
            for (String octet : destination.split("\\.")) {
                int number = Integer.parseInt(octet);
                if (number > 255) {
                    throw new IOException("Invalid IPv4 address");
                }
                output.writeByte(number);
            }
        } else {
            output.writeByte(3);
            writeField(output, IDN.toASCII(destination).getBytes(StandardCharsets.US_ASCII));
        }
        output.writeShort(port);
        if (input.readUnsignedByte() != 5 || input.readUnsignedByte() != 0 || input.readUnsignedByte() != 0) {
            throw new IOException("SOCKS5 connection failed");
        }
        int length;
        switch (input.readUnsignedByte()) {
            case 1: length = 4; break;
            case 3: length = input.readUnsignedByte(); break;
            case 4: length = 16; break;
            default: throw new IOException("Unknown SOCKS5 address type");
        }
        input.readFully(new byte[length + 2]);
    }

    private static void writeField(DataOutputStream output, byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > 255) {
            throw new IOException("Invalid SOCKS5 field length");
        }
        output.writeByte(bytes.length);
        output.write(bytes);
    }

    static void close(java.io.Closeable socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}

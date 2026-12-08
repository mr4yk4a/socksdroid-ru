package net.typeblog.socks.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public final class ExitCountry {
    private static final String LOOKUP_HOST = "ipinfo.io";
    private static final int TIMEOUT_MS = 5000;

    private ExitCountry() {}

    public static String lookup(String server, int port, String user, String password) {
        try (Socket proxy = Socks5.connect(server, port, user, password, LOOKUP_HOST, 443, TIMEOUT_MS)) {

            SSLSocketFactory factory = HttpsURLConnection.getDefaultSSLSocketFactory();
            try (SSLSocket https = (SSLSocket) factory.createSocket(proxy, LOOKUP_HOST, 443, false)) {
                https.setSoTimeout(TIMEOUT_MS);
                https.startHandshake();
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(LOOKUP_HOST, https.getSession())) {
                    return "";
                }
                String request = "GET /country HTTP/1.0\r\nHost: " + LOOKUP_HOST
                        + "\r\nAccept: text/plain\r\nConnection: close\r\n\r\n";
                https.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
                return readCountry(new BufferedReader(new InputStreamReader(
                        https.getInputStream(), StandardCharsets.US_ASCII)));
            }
        } catch (IOException | IllegalArgumentException | SecurityException e) {
            return "";
        }
    }

    static String readCountry(BufferedReader input) throws IOException {
        String status = readLine(input);
        if (!status.matches("HTTP/1\\.[01] 200(?: .*)?")) {
            return "";
        }
        for (int i = 0; i < 64; i++) {
            if (readLine(input).isEmpty()) {
                String country = readLine(input).trim().toUpperCase(Locale.ROOT);
                return Arrays.asList(Locale.getISOCountries()).contains(country) ? country : "";
            }
        }
        return "";
    }

    private static String readLine(BufferedReader input) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int current; (current = input.read()) != -1 && current != '\n'; ) {
            if (line.length() >= 4096) {
                throw new IOException("IP lookup response too large");
            }
            if (current != '\r') {
                line.append((char) current);
            }
        }
        return line.toString();
    }
}

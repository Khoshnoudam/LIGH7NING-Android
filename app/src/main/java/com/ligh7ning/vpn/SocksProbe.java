package com.ligh7ning.vpn;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

final class SocksProbe {
    static boolean internet(int socksPort) {
        return https(socksPort, "connectivitycheck.gstatic.com", "/generate_204", 204)
            || https(socksPort, "www.cloudflare.com", "/cdn-cgi/trace", 200);
    }

    private static boolean https(int socksPort, String host, String path, int expectedStatus) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", socksPort), 2000);
            socket.setSoTimeout(5000);
            connect(socket, host, 443);
            var factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            try (SSLSocket tls = (SSLSocket) factory.createSocket(socket, host, 443, true)) {
                SSLParameters parameters = tls.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                tls.setSSLParameters(parameters);
                tls.startHandshake();
                tls.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: " + host
                    + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                return readStatus(tls).matches("HTTP/1\\.[01] " + expectedStatus + "(?: .*)?");
            }
        } catch (IOException exception) {
            return false;
        }
    }

    static void connect(Socket socket, String host, int port) throws IOException {
        var reply = new DataInputStream(socket.getInputStream());
        OutputStream request = socket.getOutputStream();
        request.write(new byte[]{5, 1, 0});
        if (reply.readUnsignedByte() != 5 || reply.readUnsignedByte() != 0) {
            throw new IOException("SOCKS authentication was refused");
        }
        byte[] name = host.getBytes(StandardCharsets.US_ASCII);
        if (name.length == 0 || name.length > 255 || port < 1 || port > 65535) {
            throw new IOException("Invalid SOCKS destination");
        }
        var destination = new ByteArrayOutputStream();
        destination.write(new byte[]{5, 1, 0, 3, (byte) name.length});
        destination.write(name);
        destination.write(port >> 8);
        destination.write(port);
        destination.writeTo(request);
        if (reply.readUnsignedByte() != 5 || reply.readUnsignedByte() != 0 || reply.readUnsignedByte() != 0) {
            throw new IOException("SOCKS CONNECT was refused");
        }
        int length = switch (reply.readUnsignedByte()) {
            case 1 -> 4;
            case 3 -> reply.readUnsignedByte();
            case 4 -> 16;
            default -> throw new IOException("Unknown SOCKS address type");
        };
        reply.readFully(new byte[length + 2]);
    }

    private static String readStatus(Socket socket) throws IOException {
        var line = new StringBuilder();
        var input = socket.getInputStream();
        for (int i = 0; i < 128; i++) {
            int character = input.read();
            if (character == '\n') return line.toString();
            if (character == -1) break;
            if (character != '\r') line.append((char) character);
        }
        throw new IOException("Incomplete HTTPS status");
    }
}

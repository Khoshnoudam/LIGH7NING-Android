package com.ligh7ning.vpn;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class SocksProbeTest {
    private static final class FakeProxy extends Socket {
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        final ByteArrayInputStream reply;
        FakeProxy(byte[] data) { reply = new ByteArrayInputStream(data); }
        @Override public ByteArrayInputStream getInputStream() { return reply; }
        @Override public ByteArrayOutputStream getOutputStream() { return sent; }
    }

    @Test public void sendsDomainToProxyWithoutResolvingItLocally() throws IOException {
        FakeProxy proxy = new FakeProxy(new byte[]{5, 0, 5, 0, 0, 1, 0, 0, 0, 0, 0, 0});
        SocksProbe.connect(proxy, "example.org", 443);
        byte[] bytes = proxy.sent.toByteArray();
        assertEquals(3, bytes[6]);
        assertEquals("example.org", new String(bytes, 8, 11, StandardCharsets.US_ASCII));
        assertEquals(1, bytes[19]);
        assertEquals(187, bytes[20] & 255);
        assertEquals(0, proxy.reply.available());
    }

    @Test public void rejectsAProxyThatGreetsButCannotConnect() {
        FakeProxy proxy = new FakeProxy(new byte[]{5, 0, 5, 4});
        assertThrows(IOException.class, () -> SocksProbe.connect(proxy, "example.org", 443));
    }
}

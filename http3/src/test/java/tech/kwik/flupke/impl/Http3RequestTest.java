package tech.kwik.flupke.impl;
import java.net.URI;
import tech.kwik.flupke.httpclient.HttpRequest;
import org.junit.Test;
import static org.junit.Assert.*;
public class Http3RequestTest {
    @Test public void personalPathsRemainEncodedOnWire() {
        URI uri = URI.create("https://dns.example.com/id%2Fdevice?token=a%2Bb&dns=AA_BB-CC");
        assertEquals("/id%2Fdevice?token=a%2Bb&dns=AA_BB-CC", Http3ClientConnectionImpl.extractPath(uri));
        assertEquals("/", Http3ClientConnectionImpl.extractPath(URI.create("https://dns.example.com")));
    }
    @Test public void acceptHeaderReachesRequest() {
        HttpRequest request = HttpRequest.newBuilder().uri(URI.create("https://dns.example.com/dns-query"))
            .header("accept", "application/dns-message").build();
        assertEquals("application/dns-message", request.headers().map().get("accept").get(0));
    }

    @Test public void fragmentedExtensionFramePreservesFollowingDnsBytes() throws Exception {
        byte[] wire = { 0x21, 3, 0, 1, 42, 0, 2, 11, 12 };
        java.io.InputStream fragmented = new java.io.ByteArrayInputStream(wire) {
            @Override public long skip(long n) { return 0; }
        };
        DataFramesReader reader = new DataFramesReader(fragmented, 8192);
        assertArrayEquals(new byte[]{11, 12}, reader.readAllBytes());
        reader.checkForConnectionError();
    }

    @Test public void truncatedExtensionIsReportedEvenAfterData() throws Exception {
        byte[] wire = { 0, 1, 12, 0x21, 5, 1 };
        DataFramesReader reader = new DataFramesReader(new java.io.ByteArrayInputStream(wire), 8192);
        reader.readAllBytes();
        assertThrows(ConnectionError.class, reader::checkForConnectionError);
    }

    @Test public void fileSubscriberHonorsBufferWindowsAndSynchronousDemand() throws Exception {
        java.nio.file.Path file = java.nio.file.Files.createTempFile("pdm", ".dns");
        try {
            var subscriber = new tech.kwik.flupke.httpclient.FileBodyHandlerImpl(file).apply(null);
            subscriber.onSubscribe(new java.util.concurrent.Flow.Subscription() {
                public void request(long n) {
                    subscriber.onNext(java.util.List.of(
                        java.nio.ByteBuffer.wrap(new byte[]{9, 1, 2, 9}, 1, 2),
                        java.nio.ByteBuffer.allocateDirect(8).put((byte)3).flip()));
                    subscriber.onComplete();
                }
                public void cancel() { fail("unexpected cancellation"); }
            });
            assertEquals(file, subscriber.getBody().toCompletableFuture().get());
            assertArrayEquals(new byte[]{1, 2, 3}, java.nio.file.Files.readAllBytes(file));
        } finally { java.nio.file.Files.deleteIfExists(file); }
    }
}

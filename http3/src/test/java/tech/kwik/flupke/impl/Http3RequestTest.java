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
}

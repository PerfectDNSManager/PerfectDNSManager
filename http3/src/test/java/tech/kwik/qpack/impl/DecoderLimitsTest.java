package tech.kwik.qpack.impl;
import java.io.*;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
public class DecoderLimitsTest {
    @Test public void oversizedStringRejectedBeforeReadingBody() throws Exception {
        // Prefix=0, static name index 17 (:method), literal value length 16510.
        byte[] block = {0, 0, 0x51, 0x7f, (byte)0xff, 0x7f};
        try { new DecoderImpl().decodeStream(new ByteArrayInputStream(block)); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("too large")); }
    }
    @Test public void integerOverflowRejected() throws Exception {
        byte[] bytes = new byte[12]; Arrays.fill(bytes, (byte)0xff);
        try { new DecoderImpl().parsePrefixedInteger(7, new ByteArrayInputStream(bytes)); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("overflow")); }
    }
    @Test public void repeatedStaticFieldsAreBoundedDuringDecoding() throws Exception {
        byte[] block = new byte[1002]; Arrays.fill(block, (byte)0xd1); block[0]=0; block[1]=0;
        try { new DecoderImpl().decodeStream(new ByteArrayInputStream(block)); fail(); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("too large")); }
    }
}

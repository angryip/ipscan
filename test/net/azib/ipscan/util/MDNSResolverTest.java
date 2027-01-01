package net.azib.ipscan.util;

import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MDNSResolverTest {
	MDNSResolver resolver;

	@Before
	public void setUp() throws Exception {
		resolver = new MDNSResolver(3000);
	}

	@Test
	public void encodeNameForDNS() throws Exception {
		var baos = new ByteArrayOutputStream();
		var out = new DataOutputStream(baos);
		resolver.writeName(out, "a.bb.ccc.dddd");
		assertEquals("\u0001a\u0002bb\u0003ccc\u0004dddd\u0000", new String(baos.toByteArray()));
	}

	@Test
	public void decodeNameFromDNS() throws Exception {
		var data = "\u0000\u0000\u0001a\u0002bb\u0003ccc\u0004dddd\u0000".getBytes();
		assertEquals("a.bb.ccc.dddd", resolver.decodeName(data, 2, data.length - 2));
	}

	@Test
	public void decodeAnswerWithPointerOrFullName() throws Exception {
		var request = resolver.dnsRequest(1, "2.0.168.192.in-addr.arpa");
		assertEquals("DESKTOP-1", decodeAnswer(request, 1, new byte[] {(byte) 0xC0, 12}));
		assertEquals("DESKTOP-1", decodeAnswer(request, 1, Arrays.copyOfRange(request, 12, request.length - 4)));
		assertNull(decodeAnswer(request, 0, new byte[0]));
		assertNull(decodeAnswer(request, 1, new byte[] {63}));
		assertNull(decodeAnswer(request, 1, new byte[] {(byte) 0xBF}));
	}

	private String decodeAnswer(byte[] request, int numAnswers, byte[] answerName) throws Exception {
		var baos = new ByteArrayOutputStream();
		baos.write(request);
		baos.write(answerName);
		baos.write(new byte[] {0, 0xc, 0, 1, 0, 0, 0, 30, 0, 11});
		resolver.writeName(new DataOutputStream(baos), "DESKTOP-1");
		var response = baos.toByteArray();
		response[7] = (byte) numAnswers;
		return resolver.decodeAnswer(response, response.length, request.length);
	}

	@Test
	public void reverseLookupName() throws Exception {
		assertEquals("2.0.168.192.in-addr.arpa", resolver.reverseName(InetAddress.getByName("192.168.0.2").getAddress()));
	}
}

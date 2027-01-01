package net.azib.ipscan.fetchers;

import net.azib.ipscan.config.ScannerConfig;
import net.azib.ipscan.core.ScanningSubject;
import org.junit.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;

import static java.util.concurrent.CompletableFuture.runAsync;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;

public class PortTextFetcherTest {
	private ScannerConfig config = mock(ScannerConfig.class);

	@Test
	public void matchingLine() throws Exception {
		assertEquals("Apache", scan("HTTP/1.0 200 OK\r\nServer: Apache\r\n\r\n"));
	}

	@Test
	public void tooLongResponseIsIgnored() throws Exception {
		assertNull(scan("Server: " + "x".repeat(PortTextFetcher.MAX_RESPONSE_BYTES) + "\r\n"));
	}

	private Object scan(String response) throws Exception {
		config.portTimeout = 1000;
		try (var server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			runAsync(() -> {
				try (var socket = server.accept()) {
					socket.getInputStream().read();
					socket.getOutputStream().write(response.getBytes());
				}
				catch (IOException ignore) {
					// the fetcher may close the connection early
				}
			});
			var subject = new ScanningSubject(server.getInetAddress());
			subject.addRequestedPort(server.getLocalPort());
			return new WebDetectFetcher(config).scan(subject);
		}
	}
}

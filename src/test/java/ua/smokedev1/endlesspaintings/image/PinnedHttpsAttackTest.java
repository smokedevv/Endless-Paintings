package ua.smokedev1.endlesspaintings.image;

import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.testutil.LocalTestHttpsServer;
import ua.smokedev1.endlesspaintings.testutil.RawTlsTestServer;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 3 Attacking Test Suite for PinnedHttpsClient (T-01..T-07, T-10, T-21..T-26).
 */
class PinnedHttpsAttackTest {

	private static void drainRequestHeaders(java.io.InputStream in) throws Exception {
		byte[] buf = new byte[1024];
		StringBuilder sb = new StringBuilder();
		while (sb.indexOf("\r\n\r\n") < 0) {
			int n = in.read(buf);
			if (n <= 0) break;
			sb.append(new String(buf, 0, n, StandardCharsets.ISO_8859_1));
		}
	}

	@Test
	void rejectsHttpFileUserinfoNonStandardPortEmptyAnd100KbUrl() {
		PinnedHttpsClient prod = new PinnedHttpsClient();

		assertEquals("error.https_only", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("http://example.com/a.png", 1024, 1000, 1000, 2000)).errorKey());
		assertEquals("error.https_only", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("file:///etc/passwd", 1024, 1000, 1000, 2000)).errorKey());
		assertEquals("error.invalid_url", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("https://user:pass@example.com/a.png", 1024, 1000, 1000, 2000)).errorKey());
		assertEquals("error.invalid_url", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("https://example.com:8443/a.png", 1024, 1000, 1000, 2000)).errorKey());
		assertEquals("error.invalid_url", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("", 1024, 1000, 1000, 2000)).errorKey());
		assertEquals("error.invalid_url", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("https://example.com/" + "a".repeat(100_000), 1024, 1000, 1000, 2000)).errorKey());
	}

	@Test
	void rejectsCrlfInPathQueryAndRedirect() throws Exception {
		PinnedHttpsClient prod = new PinnedHttpsClient();
		assertEquals("error.invalid_url", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("https://example.com/a\r\nX-Injected:1", 1024, 1000, 1000, 2000)).errorKey());
		assertEquals("error.invalid_url", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("https://example.com/a?x=1\nSet-Cookie:a=b", 1024, 1000, 1000, 2000)).errorKey());
	}

	@Test
	void multiRecordDnsWithOnePrivateIpRejected() throws Exception {
		InetAddress publicIp = InetAddress.getByName("93.184.216.34");
		InetAddress privateIp = InetAddress.getByName("127.0.0.1");
		PinnedHttpsClient client = new PinnedHttpsClient(
				javax.net.ssl.SSLContext.getDefault(),
				host -> new InetAddress[]{publicIp, privateIp},
				IpAddressValidator::isPublicAddress,
				false
		);
		PinnedHttpsClient.FetchException ex = assertThrows(PinnedHttpsClient.FetchException.class,
				() -> client.fetch("https://mixed-dns.example/a.png", 1024, 1000, 1000, 2000));
		assertEquals("error.address_blocked", ex.errorKey());
	}

	@Test
	void domainAllowlistAndBlocklistEnforced() throws Exception {
		PinnedHttpsClient prod = new PinnedHttpsClient();
		PinnedHttpsClient.DomainPolicy allowOnly = new PinnedHttpsClient.DomainPolicy(true, List.of("*.trusted.example"), List.of());
		assertEquals("error.domain_blocked", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("https://untrusted.example/a.png", allowOnly, 1024, 1000, 1000, 2000)).errorKey());

		PinnedHttpsClient.DomainPolicy blocked = new PinnedHttpsClient.DomainPolicy(false, List.of(), List.of("evil.example"));
		assertEquals("error.domain_blocked", assertThrows(PinnedHttpsClient.FetchException.class,
				() -> prod.fetch("https://evil.example/a.png", blocked, 1024, 1000, 1000, 2000)).errorKey());
	}

	@Test
	void rejectsTooManyRedirectsAndRedirectToHttp() throws Exception {
		try (LocalTestHttpsServer srv = LocalTestHttpsServer.start("redir.test", "dns:redir.test")) {
			int port = srv.port();
			srv.createContext("/loop", ex -> {
				ex.getResponseHeaders().add("Location", "https://redir.test:" + port + "/loop");
				ex.sendResponseHeaders(302, -1);
				ex.close();
			});
			srv.createContext("/tohttp", ex -> {
				ex.getResponseHeaders().add("Location", "http://redir.test:" + port + "/plain");
				ex.sendResponseHeaders(302, -1);
				ex.close();
			});

			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);

			assertEquals("error.too_many_redirects", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://redir.test:" + port + "/loop", 1024, 2000, 2000, 4000)).errorKey());
			assertEquals("error.https_only", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://redir.test:" + port + "/tohttp", 1024, 2000, 2000, 4000)).errorKey());
		}
	}

	@Test
	void rejectsOversizedFileAndInfiniteStream() throws Exception {
		try (RawTlsTestServer srv = RawTlsTestServer.start("big.test", "dns:big.test", (in, out) -> {
			drainRequestHeaders(in);
			out.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
			byte[] block = new byte[4096];
			for (int i = 0; i < 100; i++) {
				out.write(block);
				out.flush();
			}
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);

			assertEquals("error.file_too_large", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://big.test:" + srv.port() + "/inf", 2048, 2000, 2000, 4000)).errorKey());
		}
	}

	@Test
	void rejectsLyingContentLengthOverLimit() throws Exception {
		try (RawTlsTestServer srv = RawTlsTestServer.start("lie.test", "dns:lie.test", (in, out) -> {
			drainRequestHeaders(in);
			out.write("HTTP/1.1 200 OK\r\nContent-Length: 99999999\r\nConnection: close\r\n\r\nhello".getBytes(StandardCharsets.US_ASCII));
			out.flush();
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);

			assertEquals("error.file_too_large", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://lie.test:" + srv.port() + "/lie", 1024, 2000, 2000, 4000)).errorKey());
		}
	}

	@Test
	void rejectsCompressedContentEncodingGzipBomb() throws Exception {
		try (RawTlsTestServer srv = RawTlsTestServer.start("gz.test", "dns:gz.test", (in, out) -> {
			drainRequestHeaders(in);
			out.write("HTTP/1.1 200 OK\r\nContent-Encoding: gzip\r\nContent-Length: 4\r\n\r\n1234".getBytes(StandardCharsets.US_ASCII));
			out.flush();
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);

			assertEquals("error.http_status", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://gz.test:" + srv.port() + "/gz", 1024, 2000, 2000, 4000)).errorKey());
		}
	}

	@Test
	void rejectsOversizedHeaderLineAndTooManyHeaders() throws Exception {
		try (RawTlsTestServer srv = RawTlsTestServer.start("hdr.test", "dns:hdr.test", (in, out) -> {
			drainRequestHeaders(in);
			StringBuilder resp = new StringBuilder("HTTP/1.1 200 OK\r\n");
			for (int i = 0; i < 80; i++) {
				resp.append("X-H-").append(i).append(": val\r\n");
			}
			resp.append("\r\nOK");
			out.write(resp.toString().getBytes(StandardCharsets.US_ASCII));
			out.flush();
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);

			assertEquals("error.unreachable", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://hdr.test:" + srv.port() + "/hdr", 1024, 2000, 2000, 4000)).errorKey());
		}

		try (RawTlsTestServer srv = RawTlsTestServer.start("long.test", "dns:long.test", (in, out) -> {
			drainRequestHeaders(in);
			String resp = "HTTP/1.1 200 OK\r\nX-Huge: " + "A".repeat(6000) + "\r\n\r\nOK";
			out.write(resp.getBytes(StandardCharsets.US_ASCII));
			out.flush();
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);

			assertEquals("error.unreachable", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://long.test:" + srv.port() + "/long", 1024, 2000, 2000, 4000)).errorKey());
		}
	}

	@Test
	void rejectsMalformedChunkSizeAndChunkedBomb() throws Exception {
		try (RawTlsTestServer srv = RawTlsTestServer.start("chk.test", "dns:chk.test", (in, out) -> {
			drainRequestHeaders(in);
			out.write("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\nZZZZ\r\nabcd\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
			out.flush();
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);
			assertEquals("error.unreachable", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://chk.test:" + srv.port() + "/bad", 1024, 2000, 2000, 4000)).errorKey());
		}

		try (RawTlsTestServer srv = RawTlsTestServer.start("bomb.test", "dns:bomb.test", (in, out) -> {
			drainRequestHeaders(in);
			out.write("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
			byte[] oneByteChunk = "1\r\na\r\n".getBytes(StandardCharsets.US_ASCII);
			for (int i = 0; i < 4200; i++) {
				out.write(oneByteChunk);
			}
			out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
			out.flush();
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);
			assertEquals("error.unreachable", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://bomb.test:" + srv.port() + "/bomb", 100_000, 2000, 2000, 4000)).errorKey());
		}
	}

	@Test
	void slowlorisHeadersTimesOutCleanly() throws Exception {
		try (RawTlsTestServer srv = RawTlsTestServer.start("slow.test", "dns:slow.test", (in, out) -> {
			drainRequestHeaders(in);
			out.write("HTTP/1.1 200 OK\r\nX-Slow: ".getBytes(StandardCharsets.US_ASCII));
			out.flush();
			for (int i = 0; i < 20; i++) {
				Thread.sleep(250);
				out.write('a');
				out.flush();
			}
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);

			long start = System.currentTimeMillis();
			assertEquals("error.timeout", assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://slow.test:" + srv.port() + "/slow", 1024, 1000, 500, 800)).errorKey());
			assertTrue(System.currentTimeMillis() - start < 2500, "Slowloris must abort promptly");
		}
	}

	@Test
	void multiplePipelinedResponsesOnlyReadsFirst() throws Exception {
		try (RawTlsTestServer srv = RawTlsTestServer.start("pipe.test", "dns:pipe.test", (in, out) -> {
			drainRequestHeaders(in);
			out.write(("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nFIRST"
					+ "HTTP/1.1 200 OK\r\nContent-Length: 6\r\n\r\nSECOND").getBytes(StandardCharsets.US_ASCII));
			out.flush();
		})) {
			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);
			PinnedHttpsClient.FetchResult res = client.fetch("https://pipe.test:" + srv.port() + "/pipe", 1024, 2000, 2000, 4000);
			assertEquals("FIRST", new String(res.body(), StandardCharsets.US_ASCII));
		}
	}
}

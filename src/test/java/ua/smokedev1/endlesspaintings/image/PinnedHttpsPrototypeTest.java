package ua.smokedev1.endlesspaintings.image;

import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.testutil.LocalTestHttpsServer;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Gate 1 / Pre-Phase-3 Prototype Proof:
 * Proves that PinnedHttpsClient verifies TLS certificates & hostnames, sets SNI,
 * re-validates every redirect hop (DNS + private IP block + pinning), and resists DNS rebinding.
 */
class PinnedHttpsPrototypeTest {

	@Test
	void validCertAndSniSucceeds() throws Exception {
		try (LocalTestHttpsServer server = LocalTestHttpsServer.start("good.test", "dns:good.test,dns:redirect.test")) {
			AtomicReference<String> seenHostHeader = new AtomicReference<>();
			server.createContext("/img", ex -> {
				seenHostHeader.set(ex.getRequestHeaders().getFirst("Host"));
				byte[] payload = "OK-PNG".getBytes(StandardCharsets.UTF_8);
				ex.sendResponseHeaders(200, payload.length);
				ex.getResponseBody().write(payload);
				ex.close();
			});

			InetAddress loopback = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(
					server.clientSslContext(),
					host -> new InetAddress[]{loopback},
					addr -> true, // allow local test server IP in this cert/SNI test
					true
			);

			PinnedHttpsClient.FetchResult res = client.fetch("https://good.test:" + server.port() + "/img", 1024, 3000, 3000, 5000);
			assertEquals(200, res.statusCode());
			assertEquals("OK-PNG", new String(res.body(), StandardCharsets.UTF_8));
			assertEquals("good.test", res.sniHost());
			assertEquals(loopback, res.connectedIp());
			assertTrue(seenHostHeader.get().startsWith("good.test"));
		}
	}

	@Test
	void wrongHostnameCertificateRejectedByHttpsEndpointIdentification() throws Exception {
		try (LocalTestHttpsServer server = LocalTestHttpsServer.start("good.test", "dns:good.test")) {
			server.createContext("/img", ex -> {
				ex.sendResponseHeaders(200, 2);
				ex.getResponseBody().write("OK".getBytes(StandardCharsets.UTF_8));
				ex.close();
			});

			InetAddress loopback = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(
					server.clientSslContext(),
					host -> new InetAddress[]{loopback},
					addr -> true,
					true
			);

			PinnedHttpsClient.FetchException ex = assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://wrong.test:" + server.port() + "/img", 1024, 3000, 3000, 5000));
			assertEquals("error.unreachable", ex.errorKey());
			assertTrue(ex.getMessage().contains("TLS"), "Expected TLS hostname verification error, got: " + ex.getMessage());
		}
	}

	@Test
	void redirectToAnotherHostRevalidatesDnsPinningAndSni() throws Exception {
		try (LocalTestHttpsServer server = LocalTestHttpsServer.start("good.test", "dns:good.test,dns:redirect.test")) {
			int port = server.port();
			AtomicInteger dnsCalls = new AtomicInteger();

			server.createContext("/start", ex -> {
				ex.getResponseHeaders().add("Location", "https://redirect.test:" + port + "/final");
				ex.sendResponseHeaders(302, -1);
				ex.close();
			});
			server.createContext("/final", ex -> {
				byte[] payload = "REDIRECTED-OK".getBytes(StandardCharsets.UTF_8);
				ex.sendResponseHeaders(200, payload.length);
				ex.getResponseBody().write(payload);
				ex.close();
			});

			InetAddress loopback = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(
					server.clientSslContext(),
					host -> {
						dnsCalls.incrementAndGet();
						return new InetAddress[]{loopback};
					},
					addr -> true,
					true
			);

			PinnedHttpsClient.FetchResult res = client.fetch("https://good.test:" + port + "/start", 1024, 3000, 3000, 5000);
			assertEquals(200, res.statusCode());
			assertEquals("REDIRECTED-OK", new String(res.body(), StandardCharsets.UTF_8));
			assertEquals("redirect.test", res.sniHost());
			assertEquals(2, dnsCalls.get(), "DNS must be re-resolved and re-validated on redirect hop");
		}
	}

	@Test
	void redirectToPrivateIpBlockedBeforeConnecting() throws Exception {
		try (LocalTestHttpsServer server = LocalTestHttpsServer.start("good.test", "dns:good.test,dns:evil.local")) {
			int port = server.port();
			AtomicInteger evilHits = new AtomicInteger();

			server.createContext("/start", ex -> {
				ex.getResponseHeaders().add("Location", "https://evil.local:" + port + "/secret");
				ex.sendResponseHeaders(302, -1);
				ex.close();
			});
			server.createContext("/secret", ex -> {
				evilHits.incrementAndGet();
				ex.sendResponseHeaders(200, 2);
				ex.getResponseBody().write("NO".getBytes(StandardCharsets.UTF_8));
				ex.close();
			});

			InetAddress loopback = InetAddress.getByName("127.0.0.1");
			InetAddress privateAddr = InetAddress.getByName("10.0.0.5");

			// Allow first hop (good.test -> loopback), block second hop (evil.local -> 10.0.0.5 via real IpAddressValidator)
			PinnedHttpsClient client = new PinnedHttpsClient(
					server.clientSslContext(),
					host -> host.equals("good.test") ? new InetAddress[]{loopback} : new InetAddress[]{privateAddr},
					addr -> addr.equals(loopback) || IpAddressValidator.isPublicAddress(addr),
					true
			);

			PinnedHttpsClient.FetchException ex = assertThrows(PinnedHttpsClient.FetchException.class,
					() -> client.fetch("https://good.test:" + port + "/start", 1024, 3000, 3000, 5000));
			assertEquals("error.address_blocked", ex.errorKey());
			assertEquals(0, evilHits.get(), "Must never connect to blocked redirect target");
		}
	}

	@Test
	void dnsRebindingOnlyConnectsToFirstResolvedPinnedIp() throws Exception {
		try (LocalTestHttpsServer server = LocalTestHttpsServer.start("rebind.test", "dns:rebind.test")) {
			server.createContext("/img", ex -> {
				byte[] payload = "PINNED".getBytes(StandardCharsets.UTF_8);
				ex.sendResponseHeaders(200, payload.length);
				ex.getResponseBody().write(payload);
				ex.close();
			});

			InetAddress loopback = InetAddress.getByName("127.0.0.1");
			InetAddress attackerPrivateIp = InetAddress.getByName("169.254.169.254");
			AtomicInteger lookupCount = new AtomicInteger();

			PinnedHttpsClient client = new PinnedHttpsClient(
					server.clientSslContext(),
					host -> {
						// Simulate DNS rebinding: 1st call returns allowed IP, 2nd call would return metadata IP
						if (lookupCount.getAndIncrement() == 0) {
							return new InetAddress[]{loopback};
						}
						return new InetAddress[]{attackerPrivateIp};
					},
					addr -> addr.equals(loopback) || IpAddressValidator.isPublicAddress(addr),
					true
			);

			PinnedHttpsClient.FetchResult res = client.fetch("https://rebind.test:" + server.port() + "/img", 1024, 3000, 3000, 5000);
			assertEquals("PINNED", new String(res.body(), StandardCharsets.UTF_8));
			assertEquals(1, lookupCount.get(), "DNS must be resolved exactly once per hop (no re-lookup during connect)");
			assertEquals(loopback, res.connectedIp());
		}
	}

	@Test
	void ipValidatorBlocksAllForbiddenRanges() throws Exception {
		String[] blocked = {
				"127.0.0.1", "10.0.0.1", "172.16.0.1", "192.168.1.1",
				"169.254.169.254", "100.64.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255",
				"::1", "::", "fe80::1", "fc00::1", "ff02::1",
				"::ffff:127.0.0.1", "::ffff:169.254.169.254", "64:ff9b::10.0.0.1"
		};
		for (String ip : blocked) {
			assertFalse(IpAddressValidator.isPublicAddress(InetAddress.getByName(ip)), "Expected blocked: " + ip);
		}
		assertTrue(IpAddressValidator.isPublicAddress(InetAddress.getByName("93.184.216.34")));
		assertTrue(IpAddressValidator.isPublicAddress(InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946")));
	}
}

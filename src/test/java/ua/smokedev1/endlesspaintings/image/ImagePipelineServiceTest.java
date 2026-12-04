package ua.smokedev1.endlesspaintings.image;

import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.testutil.LocalTestHttpsServer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 3 Pipeline Resource Protection Tests (cooldown, bounded queue -> server_busy)
 * + Condition 6 real public HTTPS host smoke test.
 */
class ImagePipelineServiceTest {

	private static byte[] tinyPng() throws Exception {
		BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, Color.RED.getRGB());
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(img, "png", baos);
		return baos.toByteArray();
	}

	@Test
	void cooldownEnforcedPerPlayer() throws Exception {
		byte[] png = tinyPng();
		try (LocalTestHttpsServer srv = LocalTestHttpsServer.start("cool.test", "dns:cool.test")) {
			srv.createContext("/img", ex -> {
				ex.sendResponseHeaders(200, png.length);
				ex.getResponseBody().write(png);
				ex.close();
			});

			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);
			ServerConfig cfg = new ServerConfig(
					false, List.of(), List.of(), 1_000_000, 1024, 1024, 1_000_000L, 512,
					10_000_000L, 10, ServerConfig.CreatePermission.ALL, 2, 2000, 2000, 4000, 2, 4
			);
			ImagePipelineService svc = new ImagePipelineService(client, () -> cfg);
			try {
				UUID p1 = UUID.randomUUID();
				String url = "https://cool.test:" + srv.port() + "/img";
				ImagePipelineService.PipelineResult first = svc.submitPreview(p1, url).get(5, TimeUnit.SECONDS);
				assertTrue(first.success());

				ImagePipelineService.PipelineResult second = svc.submitPreview(p1, url).get(5, TimeUnit.SECONDS);
				assertFalse(second.success());
				assertEquals("error.cooldown", second.errorKey());
			} finally {
				svc.shutdown();
			}
		}
	}

	@Test
	void boundedQueueOverflowReturnsServerBusy() throws Exception {
		byte[] png = tinyPng();
		CountDownLatch releaseServer = new CountDownLatch(1);
		try (LocalTestHttpsServer srv = LocalTestHttpsServer.start("busy.test", "dns:busy.test")) {
			srv.createContext("/slow", ex -> {
				try {
					releaseServer.await(3, TimeUnit.SECONDS);
				} catch (InterruptedException ignored) {
				}
				ex.sendResponseHeaders(200, png.length);
				ex.getResponseBody().write(png);
				ex.close();
			});

			InetAddress lo = InetAddress.getByName("127.0.0.1");
			PinnedHttpsClient client = new PinnedHttpsClient(srv.clientSslContext(), h -> new InetAddress[]{lo}, a -> true, true);
			// 1 worker + 1 queue slot -> 3rd simultaneous request MUST get error.server_busy
			ServerConfig cfg = new ServerConfig(
					false, List.of(), List.of(), 1_000_000, 1024, 1024, 1_000_000L, 512,
					10_000_000L, 0, ServerConfig.CreatePermission.ALL, 2, 2000, 4000, 5000, 1, 1
			);
			ImagePipelineService svc = new ImagePipelineService(client, () -> cfg);
			try {
				String url = "https://busy.test:" + srv.port() + "/slow";
				CompletableFuture<ImagePipelineService.PipelineResult> f1 = svc.submitPreview(UUID.randomUUID(), url);
				CompletableFuture<ImagePipelineService.PipelineResult> f2 = svc.submitPreview(UUID.randomUUID(), url);
				CompletableFuture<ImagePipelineService.PipelineResult> f3 = svc.submitPreview(UUID.randomUUID(), url);

				ImagePipelineService.PipelineResult r3 = f3.get(2, TimeUnit.SECONDS);
				assertFalse(r3.success());
				assertEquals("error.server_busy", r3.errorKey());

				releaseServer.countDown();
				assertTrue(f1.get(5, TimeUnit.SECONDS).success());
				assertTrue(f2.get(5, TimeUnit.SECONDS).success());
			} finally {
				releaseServer.countDown();
				svc.shutdown();
			}
		}
	}

	/**
	 * Gate 2 Condition 6: Real public HTTPS hosts smoke test (JVM truststore + CDN redirect).
	 */
	@Test
	void realPublicHttpsHostsSmokeTest() throws Exception {
		PinnedHttpsClient prodClient = new PinnedHttpsClient();
		String[] publicImageUrls = {
				"https://www.google.com/images/branding/googlelogo/1x/googlelogo_color_272x92dp.png",
				"https://github.githubassets.com/favicons/favicon.png"
		};

		int successes = 0;
		for (String url : publicImageUrls) {
			PinnedHttpsClient.FetchResult fetched = prodClient.fetch(url, 2_000_000, 5000, 8000, 12000);
			assertEquals(200, fetched.statusCode());
			ImageValidatorAndEncoder.EncodedImage enc = ImageValidatorAndEncoder.validateAndEncode(
					fetched.body(), 4096, 4096, 16_777_216L, 1024, 5000);
			assertTrue(enc.width() > 0 && enc.height() > 0);
			assertEquals(64, enc.sha256().length());
			System.out.println("REAL_HTTPS_SMOKE_OK: host=" + fetched.sniHost()
					+ " ip=" + fetched.connectedIp().getHostAddress()
					+ " dims=" + enc.width() + "x" + enc.height()
					+ " pngBytes=" + enc.pngBytes().length);
			successes++;
		}
		assertEquals(publicImageUrls.length, successes);
	}
}

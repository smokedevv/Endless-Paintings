package ua.smokedev1.endlesspaintings.testutil;

import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.concurrent.Executors;

/**
 * Self-signed local HTTPS test server (test scope ONLY) using JDK keytool + com.sun.net.httpserver.HttpsServer.
 * Zero external dependencies.
 */
public final class LocalTestHttpsServer implements AutoCloseable {
	private static final char[] PASSWORD = "changeit".toCharArray();

	private final HttpsServer server;
	private final SSLContext clientSslContext;
	private final Path tempKeystore;

	private LocalTestHttpsServer(HttpsServer server, SSLContext clientSslContext, Path tempKeystore) {
		this.server = server;
		this.clientSslContext = clientSslContext;
		this.tempKeystore = tempKeystore;
	}

	public static LocalTestHttpsServer start(String cn, String sanExtension) throws IOException, GeneralSecurityException, InterruptedException {
		Path keystorePath = Files.createTempFile("ep-test-ks-", ".p12");
		Files.deleteIfExists(keystorePath);

		Path keytool = Path.of(System.getProperty("java.home"), "bin",
				System.getProperty("os.name").toLowerCase().contains("win") ? "keytool.exe" : "keytool");

		ProcessBuilder pb = new ProcessBuilder(
				keytool.toString(),
				"-genkeypair",
				"-alias", "test",
				"-keyalg", "RSA",
				"-keysize", "2048",
				"-validity", "2",
				"-storetype", "PKCS12",
				"-keystore", keystorePath.toString(),
				"-storepass", new String(PASSWORD),
				"-dname", "CN=" + cn,
				"-ext", "SAN=" + sanExtension
		);
		pb.redirectErrorStream(true);
		Process proc = pb.start();
		String output = new String(proc.getInputStream().readAllBytes());
		int exit = proc.waitFor();
		if (exit != 0) {
			throw new IOException("keytool failed (exit " + exit + "): " + output);
		}

		KeyStore ks = KeyStore.getInstance("PKCS12");
		try (InputStream in = Files.newInputStream(keystorePath)) {
			ks.load(in, PASSWORD);
		}

		KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
		kmf.init(ks, PASSWORD);
		TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
		tmf.init(ks);

		SSLContext serverCtx = SSLContext.getInstance("TLS");
		serverCtx.init(kmf.getKeyManagers(), null, null);

		SSLContext clientCtx = SSLContext.getInstance("TLS");
		clientCtx.init(null, tmf.getTrustManagers(), null);

		HttpsServer httpsServer = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		httpsServer.setHttpsConfigurator(new HttpsConfigurator(serverCtx));
		httpsServer.setExecutor(Executors.newCachedThreadPool());
		httpsServer.start();

		return new LocalTestHttpsServer(httpsServer, clientCtx, keystorePath);
	}

	public void createContext(String path, HttpHandler handler) {
		server.createContext(path, handler);
	}

	public int port() {
		return server.getAddress().getPort();
	}

	public SSLContext clientSslContext() {
		return clientSslContext;
	}

	@Override
	public void close() {
		server.stop(0);
		try {
			Files.deleteIfExists(tempKeystore);
		} catch (IOException ignored) {
		}
	}
}

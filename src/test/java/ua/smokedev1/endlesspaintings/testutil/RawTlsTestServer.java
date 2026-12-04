package ua.smokedev1.endlesspaintings.testutil;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Raw TLS socket server (test scope ONLY) for sending crafted malicious HTTP/1.1 responses
 * (slowloris headers, chunked bombs, lying Content-Length, pipelined responses, gzip bombs, etc.).
 */
public final class RawTlsTestServer implements AutoCloseable {
	private static final char[] PASSWORD = "changeit".toCharArray();

	@FunctionalInterface
	public interface RawHandler {
		void handle(InputStream in, OutputStream out) throws Exception;
	}

	private final SSLServerSocket serverSocket;
	private final SSLContext clientSslContext;
	private final Path tempKeystore;
	private final ExecutorService pool = Executors.newCachedThreadPool();
	private volatile boolean running = true;

	private RawTlsTestServer(SSLServerSocket serverSocket, SSLContext clientSslContext, Path tempKeystore) {
		this.serverSocket = serverSocket;
		this.clientSslContext = clientSslContext;
		this.tempKeystore = tempKeystore;
	}

	public static RawTlsTestServer start(String cn, String sanExtension, RawHandler handler)
			throws IOException, GeneralSecurityException, InterruptedException {
		Path keystorePath = Files.createTempFile("ep-raw-ks-", ".p12");
		Files.deleteIfExists(keystorePath);

		Path keytool = Path.of(System.getProperty("java.home"), "bin",
				System.getProperty("os.name").toLowerCase().contains("win") ? "keytool.exe" : "keytool");

		ProcessBuilder pb = new ProcessBuilder(
				keytool.toString(), "-genkeypair", "-alias", "test", "-keyalg", "RSA", "-keysize", "2048",
				"-validity", "2", "-storetype", "PKCS12", "-keystore", keystorePath.toString(),
				"-storepass", new String(PASSWORD), "-dname", "CN=" + cn, "-ext", "SAN=" + sanExtension
		);
		pb.redirectErrorStream(true);
		Process proc = pb.start();
		proc.getInputStream().readAllBytes();
		if (proc.waitFor() != 0) {
			throw new IOException("keytool failed");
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

		SSLServerSocket ss = (SSLServerSocket) serverCtx.getServerSocketFactory()
				.createServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));

		RawTlsTestServer srv = new RawTlsTestServer(ss, clientCtx, keystorePath);
		srv.pool.submit(() -> {
			while (srv.running) {
				try {
					SSLSocket client = (SSLSocket) ss.accept();
					srv.pool.submit(() -> {
						try (client) {
							client.setSoTimeout(3000);
							client.startHandshake();
							handler.handle(client.getInputStream(), client.getOutputStream());
						} catch (Exception ignored) {
						}
					});
				} catch (IOException ignored) {
					break;
				}
			}
		});
		return srv;
	}

	public int port() {
		return serverSocket.getLocalPort();
	}

	public SSLContext clientSslContext() {
		return clientSslContext;
	}

	@Override
	public void close() {
		running = false;
		try {
			serverSocket.close();
		} catch (IOException ignored) {
		}
		pool.shutdownNow();
		try {
			Files.deleteIfExists(tempKeystore);
		} catch (IOException ignored) {
		}
	}
}

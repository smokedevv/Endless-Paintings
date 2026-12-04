package ua.smokedev1.endlesspaintings.image;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.IDN;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Pure-JDK hardened HTTP/1.1-over-TLS client with:
 * - Strict IP pinning (connects directly to validated InetAddress, never re-resolves DNS)
 * - TLS SNI + HTTPS endpoint identification (full X.509 hostname verification)
 * - Manual redirects (max 3) with full re-validation per hop (scheme, domain, DNS, IP, pinning)
 * - Strict HTTP/1.1 parser hardening (CRLF rejection, header line/count/size caps, chunked bomb cap,
 *   rejection of Content-Encoding compression bombs, Connection: close, single-response boundary)
 * - Connect, read, and total deadline timeouts.
 */
public final class PinnedHttpsClient {
	public static final int MAX_URL_LENGTH = 2048;
	public static final int MAX_REDIRECTS = 3;
	public static final int MAX_HEADERS = 64;
	public static final int MAX_HEADER_LINE_BYTES = 4096;
	public static final int MAX_HEADER_BYTES = 32_768;
	public static final int MAX_CHUNKS = 4096;

	@FunctionalInterface
	public interface DnsResolver {
		InetAddress[] resolve(String asciiHost) throws UnknownHostException;
	}

	public record DomainPolicy(boolean allowlistEnabled, List<String> allowedDomains, List<String> blockedDomains) {
		public static DomainPolicy open() {
			return new DomainPolicy(false, List.of(), List.of());
		}

		public boolean isAllowed(String asciiHost) {
			String host = asciiHost.toLowerCase(Locale.ROOT);
			for (String blocked : blockedDomains) {
				if (matchesRule(host, blocked)) {
					return false;
				}
			}
			if (!allowlistEnabled) {
				return true;
			}
			for (String allowed : allowedDomains) {
				if (matchesRule(host, allowed)) {
					return true;
				}
			}
			return false;
		}

		private static boolean matchesRule(String host, String rule) {
			if (rule == null || rule.isBlank()) return false;
			String r = rule.trim().toLowerCase(Locale.ROOT);
			if (r.startsWith("*.")) {
				String suffix = r.substring(1); // ".example.com"
				return host.endsWith(suffix) && host.length() > suffix.length();
			}
			return host.equals(r);
		}
	}

	public record FetchResult(int statusCode, byte[] body, URI finalUri, InetAddress connectedIp, String sniHost) {
	}

	public static final class FetchException extends Exception {
		private final String errorKey;

		public FetchException(String errorKey, String message) {
			super(message);
			this.errorKey = errorKey;
		}

		public FetchException(String errorKey, String message, Throwable cause) {
			super(message, cause);
			this.errorKey = errorKey;
		}

		public String errorKey() {
			return errorKey;
		}
	}

	private final SSLContext sslContext;
	private final DnsResolver dnsResolver;
	private final Predicate<InetAddress> ipPolicy;
	private final boolean allowNonStandardPortForTests;

	public PinnedHttpsClient() {
		try {
			this.sslContext = SSLContext.getDefault();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Default SSLContext unavailable", e);
		}
		this.dnsResolver = InetAddress::getAllByName;
		this.ipPolicy = IpAddressValidator::isPublicAddress;
		this.allowNonStandardPortForTests = false;
	}

	/**
	 * Package-private constructor exclusively for JUnit tests.
	 */
	PinnedHttpsClient(SSLContext sslContext, DnsResolver dnsResolver, Predicate<InetAddress> ipPolicy, boolean allowNonStandardPortForTests) {
		this.sslContext = sslContext;
		this.dnsResolver = dnsResolver;
		this.ipPolicy = ipPolicy;
		this.allowNonStandardPortForTests = allowNonStandardPortForTests;
	}

	public FetchResult fetch(String rawUrl, int maxBytes, int connectTimeoutMs, int readTimeoutMs, int totalTimeoutMs) throws FetchException {
		return fetch(rawUrl, DomainPolicy.open(), maxBytes, connectTimeoutMs, readTimeoutMs, totalTimeoutMs);
	}

	public FetchResult fetch(String rawUrl, DomainPolicy domainPolicy, int maxBytes, int connectTimeoutMs, int readTimeoutMs, int totalTimeoutMs) throws FetchException {
		long deadlineNanos = System.nanoTime() + totalTimeoutMs * 1_000_000L;
		URI currentUri = parseAndValidateUri(rawUrl);

		for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
			checkDeadline(deadlineNanos);

			String asciiHost = toAsciiHost(currentUri.getHost());
			if (domainPolicy != null && !domainPolicy.isAllowed(asciiHost)) {
				throw new FetchException("error.domain_blocked", "Domain blocked by server policy: " + asciiHost);
			}

			int port = currentUri.getPort() == -1 ? 443 : currentUri.getPort();
			if (!allowNonStandardPortForTests && port != 443) {
				throw new FetchException("error.invalid_url", "Non-standard port rejected: " + port);
			}

			InetAddress pinnedIp = resolveAndPinIp(asciiHost);
			HttpResponse response = executeSingleRequest(currentUri, asciiHost, port, pinnedIp, maxBytes, connectTimeoutMs, readTimeoutMs, deadlineNanos);

			if (isRedirect(response.statusCode)) {
				if (redirectCount == MAX_REDIRECTS) {
					throw new FetchException("error.too_many_redirects", "Exceeded max redirects (" + MAX_REDIRECTS + ")");
				}
				String location = response.headers.get("location");
				if (location == null || location.isBlank()) {
					throw new FetchException("error.http_status", "Redirect without Location header");
				}
				assertNoControlChars(location);
				URI next;
				try {
					next = currentUri.resolve(location.trim());
				} catch (IllegalArgumentException e) {
					throw new FetchException("error.invalid_url", "Malformed redirect Location", e);
				}
				currentUri = parseAndValidateUri(next.toString());
				continue;
			}

			if (response.statusCode < 200 || response.statusCode >= 300) {
				throw new FetchException("error.http_status", "HTTP status " + response.statusCode);
			}

			return new FetchResult(response.statusCode, response.body, currentUri, pinnedIp, asciiHost);
		}

		throw new FetchException("error.too_many_redirects", "Exceeded max redirects");
	}

	private static void assertNoControlChars(String value) throws FetchException {
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c <= 0x1F || c == 0x7F) {
				throw new FetchException("error.invalid_url", "Control character (CRLF/NUL) rejected");
			}
		}
	}

	private URI parseAndValidateUri(String rawUrl) throws FetchException {
		if (rawUrl == null || rawUrl.isEmpty() || rawUrl.length() > MAX_URL_LENGTH) {
			throw new FetchException("error.invalid_url", "URL empty or exceeds max length");
		}
		for (int i = 0; i < rawUrl.length(); i++) {
			char c = rawUrl.charAt(i);
			if (c <= 0x1F || c == 0x7F || Character.isWhitespace(c)) {
				throw new FetchException("error.invalid_url", "URL contains control or whitespace character");
			}
		}
		URI uri;
		try {
			uri = new URI(rawUrl);
		} catch (URISyntaxException e) {
			throw new FetchException("error.invalid_url", "Malformed URI", e);
		}
		if (uri.getScheme() == null || !uri.getScheme().equalsIgnoreCase("https")) {
			throw new FetchException("error.https_only", "Only HTTPS URLs are allowed");
		}
		if (uri.getRawUserInfo() != null) {
			throw new FetchException("error.invalid_url", "Userinfo in URL is forbidden");
		}
		if (uri.getHost() == null || uri.getHost().isBlank()) {
			throw new FetchException("error.invalid_url", "Missing host");
		}
		return uri;
	}

	private String toAsciiHost(String host) throws FetchException {
		assertNoControlChars(host);
		try {
			String ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
			if (ascii.isEmpty() || ascii.length() > 253) {
				throw new FetchException("error.invalid_url", "Invalid host length");
			}
			assertNoControlChars(ascii);
			return ascii;
		} catch (IllegalArgumentException e) {
			throw new FetchException("error.invalid_url", "Invalid IDN host", e);
		}
	}

	private InetAddress resolveAndPinIp(String asciiHost) throws FetchException {
		InetAddress[] addresses;
		try {
			addresses = dnsResolver.resolve(asciiHost);
		} catch (UnknownHostException e) {
			throw new FetchException("error.unreachable", "DNS lookup failed for " + asciiHost, e);
		}
		if (addresses == null || addresses.length == 0) {
			throw new FetchException("error.unreachable", "No DNS records for " + asciiHost);
		}
		// If ANY returned DNS record is non-public/blocked, reject the entire host.
		for (InetAddress addr : addresses) {
			if (!ipPolicy.test(addr)) {
				throw new FetchException("error.address_blocked", "Blocked non-public address for host " + asciiHost);
			}
		}
		return addresses[0];
	}

	private HttpResponse executeSingleRequest(
			URI uri,
			String asciiHost,
			int port,
			InetAddress pinnedIp,
			int maxBytes,
			int connectTimeoutMs,
			int readTimeoutMs,
			long deadlineNanos
	) throws FetchException {
		String rawPath = uri.getRawPath();
		if (rawPath == null || rawPath.isEmpty()) {
			rawPath = "/";
		}
		if (uri.getRawQuery() != null) {
			rawPath = rawPath + "?" + uri.getRawQuery();
		}
		assertNoControlChars(rawPath);
		if (rawPath.indexOf(' ') >= 0) {
			throw new FetchException("error.invalid_url", "Whitespace in request target rejected");
		}

		String hostHeader = port == 443 ? asciiHost : asciiHost + ":" + port;

		try (Socket rawSocket = new Socket()) {
			int remainingMs = remainingMillis(deadlineNanos);
			rawSocket.connect(new InetSocketAddress(pinnedIp, port), Math.min(connectTimeoutMs, remainingMs));

			try (SSLSocket sslSocket = (SSLSocket) sslContext.getSocketFactory().createSocket(rawSocket, asciiHost, port, true)) {
				SSLParameters params = sslSocket.getSSLParameters();
				params.setEndpointIdentificationAlgorithm("HTTPS");
				if (!isIpLiteral(asciiHost)) {
					params.setServerNames(List.of(new SNIHostName(asciiHost)));
				}
				sslSocket.setSSLParameters(params);
				sslSocket.setSoTimeout(Math.min(readTimeoutMs, remainingMillis(deadlineNanos)));
				sslSocket.startHandshake();

				OutputStream out = sslSocket.getOutputStream();
				String req = "GET " + rawPath + " HTTP/1.1\r\n"
						+ "Host: " + hostHeader + "\r\n"
						+ "User-Agent: EndlessPaintings/1.0\r\n"
						+ "Accept: image/png, image/jpeg, image/gif\r\n"
						+ "Accept-Encoding: identity\r\n"
						+ "Connection: close\r\n\r\n";
				out.write(req.getBytes(StandardCharsets.US_ASCII));
				out.flush();

				BufferedInputStream in = new BufferedInputStream(sslSocket.getInputStream(), 8192);
				String statusLine = readLine(in, deadlineNanos, sslSocket, readTimeoutMs);
				if (statusLine == null || !statusLine.startsWith("HTTP/1.")) {
					throw new FetchException("error.unreachable", "Invalid HTTP/1.x status line");
				}
				String[] parts = statusLine.split(" ");
				if (parts.length < 2) {
					throw new FetchException("error.unreachable", "Malformed HTTP status line");
				}
				int statusCode;
				try {
					statusCode = Integer.parseInt(parts[1]);
				} catch (NumberFormatException e) {
					throw new FetchException("error.unreachable", "Invalid HTTP status code", e);
				}

				Map<String, String> headers = new HashMap<>();
				int headerCount = 0;
				int headerBytes = statusLine.length();
				while (true) {
					String line = readLine(in, deadlineNanos, sslSocket, readTimeoutMs);
					if (line == null || line.isEmpty()) {
						break;
					}
					headerCount++;
					if (headerCount > MAX_HEADERS) {
						throw new FetchException("error.unreachable", "Too many HTTP headers");
					}
					headerBytes += line.length();
					if (headerBytes > MAX_HEADER_BYTES) {
						throw new FetchException("error.unreachable", "HTTP headers exceed max total size");
					}
					int colon = line.indexOf(':');
					if (colon > 0) {
						String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
						String val = line.substring(colon + 1).trim();
						headers.put(name, val);
					}
				}

				if (isRedirect(statusCode)) {
					return new HttpResponse(statusCode, headers, new byte[0]);
				}

				// Reject any compressed Content-Encoding (eliminates gzip/deflate decompression bombs)
				String ce = headers.get("content-encoding");
				if (ce != null && !ce.isBlank() && !ce.equalsIgnoreCase("identity")) {
					throw new FetchException("error.http_status", "Unsupported Content-Encoding: " + ce);
				}

				long declaredContentLength = -1L;
				String clHeader = headers.get("content-length");
				if (clHeader != null) {
					try {
						declaredContentLength = Long.parseLong(clHeader);
						if (declaredContentLength < 0) {
							throw new FetchException("error.unreachable", "Negative Content-Length");
						}
						if (declaredContentLength > maxBytes) {
							throw new FetchException("error.file_too_large", "Declared Content-Length exceeds limit");
						}
					} catch (NumberFormatException e) {
						throw new FetchException("error.unreachable", "Malformed Content-Length");
					}
				}

				String te = headers.get("transfer-encoding");
				byte[] body;
				if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked")) {
					body = readChunkedBody(in, maxBytes, deadlineNanos, sslSocket, readTimeoutMs);
				} else if (declaredContentLength >= 0) {
					body = readExactOrBoundedBody(in, (int) declaredContentLength, maxBytes, deadlineNanos, sslSocket, readTimeoutMs);
				} else {
					body = readBoundedUntilEof(in, maxBytes, deadlineNanos, sslSocket, readTimeoutMs);
				}
				return new HttpResponse(statusCode, headers, body);
			}
		} catch (FetchException e) {
			throw e;
		} catch (SSLHandshakeException e) {
			throw new FetchException("error.unreachable", "TLS handshake/verification failed: " + e.getMessage(), e);
		} catch (SocketTimeoutException e) {
			throw new FetchException("error.timeout", "Timed out connecting or reading", e);
		} catch (IOException e) {
			throw new FetchException("error.unreachable", "Network I/O error: " + e.getMessage(), e);
		}
	}

	/**
	 * Reads strictly up to expectedLength bytes (and never more than maxBytes),
	 * stopping immediately at the first response boundary (prevents reading pipelined second responses).
	 */
	private static byte[] readExactOrBoundedBody(InputStream in, int expectedLength, int maxBytes, long deadlineNanos, SSLSocket socket, int readTimeoutMs)
			throws IOException, FetchException {
		int limit = Math.min(expectedLength, maxBytes);
		ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.min(limit, 65_536));
		byte[] buf = new byte[8192];
		int remaining = limit;
		while (remaining > 0) {
			socket.setSoTimeout(Math.min(readTimeoutMs, remainingMillis(deadlineNanos)));
			int n = in.read(buf, 0, Math.min(buf.length, remaining));
			if (n == -1) {
				break;
			}
			baos.write(buf, 0, n);
			remaining -= n;
		}
		return baos.toByteArray();
	}

	private static byte[] readBoundedUntilEof(InputStream in, int maxBytes, long deadlineNanos, SSLSocket socket, int readTimeoutMs)
			throws IOException, FetchException {
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		int total = 0;
		while (true) {
			socket.setSoTimeout(Math.min(readTimeoutMs, remainingMillis(deadlineNanos)));
			int n = in.read(buf);
			if (n == -1) {
				break;
			}
			total += n;
			if (total > maxBytes) {
				throw new FetchException("error.file_too_large", "Response body exceeded max bytes " + maxBytes);
			}
			baos.write(buf, 0, n);
		}
		return baos.toByteArray();
	}

	private static byte[] readChunkedBody(InputStream in, int maxBytes, long deadlineNanos, SSLSocket socket, int readTimeoutMs)
			throws IOException, FetchException {
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		int total = 0;
		int chunks = 0;
		while (true) {
			String sizeLine = readLine(in, deadlineNanos, socket, readTimeoutMs);
			if (sizeLine == null) {
				throw new FetchException("error.unreachable", "Unexpected EOF in chunked body");
			}
			int semi = sizeLine.indexOf(';');
			if (semi >= 0) {
				sizeLine = sizeLine.substring(0, semi);
			}
			String trimmed = sizeLine.trim();
			if (trimmed.isEmpty() || trimmed.length() > 8) {
				throw new FetchException("error.unreachable", "Malformed chunk size");
			}
			int chunkSize;
			try {
				chunkSize = Integer.parseInt(trimmed, 16);
			} catch (NumberFormatException e) {
				throw new FetchException("error.unreachable", "Malformed chunk size");
			}
			if (chunkSize < 0) {
				throw new FetchException("error.unreachable", "Negative chunk size");
			}
			if (chunkSize == 0) {
				break;
			}
			chunks++;
			if (chunks > MAX_CHUNKS) {
				throw new FetchException("error.unreachable", "Exceeded max chunk count (chunked bomb)");
			}
			if (total + chunkSize > maxBytes) {
				throw new FetchException("error.file_too_large", "Chunked body exceeded max bytes " + maxBytes);
			}
			byte[] buf = new byte[Math.min(chunkSize, 8192)];
			int remaining = chunkSize;
			while (remaining > 0) {
				socket.setSoTimeout(Math.min(readTimeoutMs, remainingMillis(deadlineNanos)));
				int n = in.read(buf, 0, Math.min(buf.length, remaining));
				if (n == -1) {
					throw new FetchException("error.unreachable", "Unexpected EOF inside chunk");
				}
				baos.write(buf, 0, n);
				remaining -= n;
				total += n;
			}
			readLine(in, deadlineNanos, socket, readTimeoutMs);
		}
		return baos.toByteArray();
	}

	private static String readLine(InputStream in, long deadlineNanos, SSLSocket socket, int readTimeoutMs)
			throws IOException, FetchException {
		ByteArrayOutputStream line = new ByteArrayOutputStream(128);
		while (true) {
			socket.setSoTimeout(Math.min(readTimeoutMs, remainingMillis(deadlineNanos)));
			int b = in.read();
			if (b == -1) {
				return line.size() == 0 ? null : line.toString(StandardCharsets.ISO_8859_1);
			}
			if (b == '\n') {
				byte[] bytes = line.toByteArray();
				int len = bytes.length;
				if (len > 0 && bytes[len - 1] == '\r') {
					len--;
				}
				return new String(bytes, 0, len, StandardCharsets.ISO_8859_1);
			}
			if (line.size() >= MAX_HEADER_LINE_BYTES) {
				throw new FetchException("error.unreachable", "HTTP header line exceeds max length");
			}
			line.write(b);
		}
	}

	private static boolean isRedirect(int statusCode) {
		return statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307 || statusCode == 308;
	}

	private static boolean isIpLiteral(String host) {
		return host.indexOf(':') >= 0 || host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$");
	}

	private static void checkDeadline(long deadlineNanos) throws FetchException {
		if (System.nanoTime() >= deadlineNanos) {
			throw new FetchException("error.timeout", "Total timeout exceeded");
		}
	}

	private static int remainingMillis(long deadlineNanos) throws FetchException {
		long remNanos = deadlineNanos - System.nanoTime();
		if (remNanos <= 0) {
			throw new FetchException("error.timeout", "Total timeout exceeded");
		}
		return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, remNanos / 1_000_000L));
	}

	private record HttpResponse(int statusCode, Map<String, String> headers, byte[] body) {
	}
}

package ua.smokedev1.endlesspaintings.image;

import ua.smokedev1.endlesspaintings.config.ServerConfig;

import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Bounded off-main-thread image download + validation + encoding service.
 * Enforces per-player cooldowns and bounded queue rejection ("error.server_busy").
 */
public final class ImagePipelineService {
	public record PipelineResult(
			boolean success,
			String errorKey,
			ImageValidatorAndEncoder.EncodedImage image
	) {
		public static PipelineResult ok(ImageValidatorAndEncoder.EncodedImage image) {
			return new PipelineResult(true, "", image);
		}

		public static PipelineResult error(String errorKey) {
			return new PipelineResult(false, errorKey, null);
		}
	}

	private final PinnedHttpsClient httpClient;
	private final Supplier<ServerConfig> configSupplier;
	private final ThreadPoolExecutor executor;
	private final ConcurrentHashMap<UUID, Long> lastRequestAtNanos = new ConcurrentHashMap<>();

	public ImagePipelineService(PinnedHttpsClient httpClient, Supplier<ServerConfig> configSupplier) {
		this.httpClient = httpClient;
		this.configSupplier = configSupplier;
		ServerConfig cfg = configSupplier.get();
		AtomicInteger counter = new AtomicInteger(1);
		ThreadFactory tf = r -> {
			Thread t = new Thread(r, "endless-paintings-img-" + counter.getAndIncrement());
			t.setDaemon(true);
			return t;
		};
		this.executor = new ThreadPoolExecutor(
				cfg.maxConcurrentDownloads(),
				cfg.maxConcurrentDownloads(),
				30L,
				TimeUnit.SECONDS,
				new ArrayBlockingQueue<>(cfg.maxQueuedDownloads()),
				tf
		);
		this.executor.allowCoreThreadTimeOut(true);
	}

	public CompletableFuture<PipelineResult> submitPreview(UUID playerUuid, String url) {
		ServerConfig cfg = configSupplier.get();
		long now = System.nanoTime();
		long cooldownNanos = cfg.playerCooldownSeconds() * 1_000_000_000L;

		if (cooldownNanos > 0) {
			Long prev = lastRequestAtNanos.get(playerUuid);
			if (prev != null && (now - prev) < cooldownNanos) {
				return CompletableFuture.completedFuture(PipelineResult.error("error.cooldown"));
			}
			lastRequestAtNanos.put(playerUuid, now);
		}

		CompletableFuture<PipelineResult> future = new CompletableFuture<>();
		try {
			executor.execute(() -> {
				try {
					PipelineResult res = runPipeline(url, cfg);
					future.complete(res);
				} catch (Throwable t) {
					future.complete(PipelineResult.error("error.corrupt_image"));
				}
			});
		} catch (RejectedExecutionException e) {
			// Refund cooldown on busy rejection so player isn't penalized
			lastRequestAtNanos.remove(playerUuid, now);
			future.complete(PipelineResult.error("error.server_busy"));
		}
		return future;
	}

	private PipelineResult runPipeline(String url, ServerConfig cfg) {
		PinnedHttpsClient.DomainPolicy policy = new PinnedHttpsClient.DomainPolicy(
				cfg.allowlistEnabled(),
				cfg.allowedDomains(),
				cfg.blockedDomains()
		);
		try {
			PinnedHttpsClient.FetchResult fetched = httpClient.fetch(
					url,
					policy,
					cfg.maxDownloadBytes(),
					cfg.connectTimeoutMs(),
					cfg.readTimeoutMs(),
					cfg.totalTimeoutMs()
			);
			ImageValidatorAndEncoder.EncodedImage encoded = ImageValidatorAndEncoder.validateAndEncode(
					fetched.body(),
					cfg.maxInputWidth(),
					cfg.maxInputHeight(),
					cfg.maxInputPixels(),
					cfg.maxOutputSide(),
					Math.max(3000, cfg.readTimeoutMs())
			);
			return PipelineResult.ok(encoded);
		} catch (PinnedHttpsClient.FetchException e) {
			return PipelineResult.error(e.errorKey());
		} catch (ImageValidatorAndEncoder.ImageValidationException e) {
			return PipelineResult.error(e.errorKey());
		}
	}

	public void onPlayerDisconnect(UUID playerUuid) {
		lastRequestAtNanos.remove(playerUuid);
	}

	public void shutdown() {
		executor.shutdownNow();
		lastRequestAtNanos.clear();
	}
}

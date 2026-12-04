package ua.smokedev1.endlesspaintings.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ServerConfigTest {

	@Test
	void clampsOutOfRangeValuesSafely(@TempDir Path tempDir) throws Exception {
		Path cfgPath = tempDir.resolve("server.json");
		Files.writeString(cfgPath, """
				{
				  "maxDownloadBytes": 999999999,
				  "maxOutputSide": 10,
				  "adminPermissionLevel": 99,
				  "createPermission": "INVALID_ENUM",
				  "allowedDomains": ["Good.Example.Com", "bad/path", "   "]
				}
				""");

		ServerConfig cfg = ServerConfig.loadOrCreate(cfgPath);
		assertEquals(26_214_400, cfg.maxDownloadBytes());
		assertEquals(128, cfg.maxOutputSide());
		assertEquals(4, cfg.adminPermissionLevel());
		assertEquals(ServerConfig.CreatePermission.ALL, cfg.createPermission());
		assertEquals(1, cfg.allowedDomains().size());
		assertEquals("good.example.com", cfg.allowedDomains().get(0));
	}

	@Test
	void brokenJsonFallsBackToDefaultsAndCreatesBackup(@TempDir Path tempDir) throws Exception {
		Path cfgPath = tempDir.resolve("server.json");
		Files.writeString(cfgPath, "{ broken json !!!");

		ServerConfig cfg = ServerConfig.loadOrCreate(cfgPath);
		assertEquals(ServerConfig.defaults(), cfg);
		assertTrue(Files.exists(tempDir.resolve("server.json.broken")));
	}
}

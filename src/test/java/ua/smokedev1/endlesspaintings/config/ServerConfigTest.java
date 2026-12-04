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
				  "diskQuotaBytes": 123,
				  "adminPermissionLevel": 99,
				  "createPermission": "INVALID_ENUM"
				}
				""");

		ServerConfig cfg = ServerConfig.loadOrCreate(cfgPath);
		assertEquals(10_485_760L, cfg.diskQuotaBytes());
		assertEquals(4, cfg.adminPermissionLevel());
		assertEquals(ServerConfig.CreatePermission.ALL, cfg.createPermission());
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

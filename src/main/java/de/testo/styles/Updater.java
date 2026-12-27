package de.testo.styles;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Locale;

/**
 * Auto-update from GitHub releases.
 * <p>
 * On start the mod asks GitHub for the newest release. If it is newer, the jar is downloaded next to the
 * running one as {@code *.jar.update} (Fabric ignores that ending, so nothing can load twice). When the game
 * closes, the old jar is replaced by the new one – the next start runs the new version.
 */
public final class Updater {
	/** GitHub "owner/repo" the releases come from. */
	/** Where the updates come from (written down encoded, so no name is readable in the mod file). */
	public static final String REPO = new String(java.util.Base64.getDecoder().decode("cGhpbGpvZWxibGFuay1jZWxsL1Rlc3RvaGQyMw=="),
			java.nio.charset.StandardCharsets.UTF_8);

	/** The GitHub name in {@link #REPO} – never written into the log. */
	static String owner() {
		int i = REPO.indexOf('/');
		return i > 0 ? REPO.substring(0, i) : REPO;
	}
	/** The 1.1 restart: only releases published from then on count. */
	static final String SERIES_START = "2026-12-17T16:40:00Z";
	/** Release that lifts old 1.16.x installs to 1.1 (their updater only takes higher numbers). */
	static final String BRIDGE_TAG = "v1.99.99";

	private static volatile Component pendingMessage;
	private static volatile String status = "";
	/** What the Mods menu shows: a language key and its value (version or reason). */
	private static volatile String stateKey = "packmixer.update.idle", stateArg = "";
	/** A downloaded update (active after a restart), so it is never downloaded twice. */
	private static volatile String readyVersion;
	private static final java.util.concurrent.atomic.AtomicBoolean RUNNING = new java.util.concurrent.atomic.AtomicBoolean();
	private static final java.util.Set<String> HOOKED = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static boolean loopStarted;
	/** While playing, look for a new version every 15 minutes (not only when the game starts). */
	private static final long INTERVAL_MS = 15 * 60 * 1000L;

	public static String status() {
		return status;
	}

	/** The line for the Mods menu, e.g. "Version 1.16.2 is up to date". */
	public static Component statusText() {
		String arg = stateArg == null || stateArg.isEmpty() ? currentVersion() : stateArg;
		return Component.translatable(stateKey, arg);
	}

	static String currentVersion() {
		return FabricLoader.getInstance().getModContainer(PackMixerClient.MOD_ID)
				.map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	private static void state(String key, String arg) {
		stateKey = "packmixer.update." + key;
		stateArg = arg == null ? "" : arg;
	}

	public static void checkAsync() {
		if (REPO.startsWith("OWNER/")) return;
		if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
			state("dev", currentVersion());
			return;
		}
		retryPendingInstall();
		if (PackMixerConfig.settings().autoUpdate) checkNow();
		if (!loopStarted) { // and again every 15 minutes while the game runs
			loopStarted = true;
			Thread loop = new Thread(() -> {
				while (true) {
					try {
						Thread.sleep(INTERVAL_MS);
					} catch (InterruptedException e) {
						return;
					}
					if (PackMixerConfig.settings().autoUpdate && readyVersion == null) checkNow();
				}
			}, "Testo Styles update timer");
			loop.setDaemon(true);
			loop.start();
		}
	}

	/** "Check now" in the Mods menu (also when automatic updates are off). */
	public static void checkNow() {
		if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
			state("dev", currentVersion());
			return;
		}
		if (!RUNNING.compareAndSet(false, true)) return; // already looking
		state("checking", "");
		Thread t = new Thread(() -> {
			try {
				check();
			} finally {
				RUNNING.set(false);
			}
		}, "Testo Styles updater");
		t.setDaemon(true);
		t.start();
	}

	/** Shows the "update downloaded" message once the player is in a world. */
	public static void tick(Minecraft mc) {
		if (pendingMessage != null && mc.player != null) {
			mc.gui.hud.getChat().addClientSystemMessage(pendingMessage);
			pendingMessage = null;
		}
	}

	private static void check() {
		try {
			ModContainer mod = FabricLoader.getInstance().getModContainer(PackMixerClient.MOD_ID).orElse(null);
			if (mod == null) return;
			String current = mod.getMetadata().getVersion().getFriendlyString();
			Path ownJar = mod.getOrigin().getPaths().stream().filter(p -> p.toString().endsWith(".jar")).findFirst().orElse(null);
			if (ownJar == null || !Files.isRegularFile(ownJar)) return; // not running from a jar

			HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
					.followRedirects(HttpClient.Redirect.NORMAL).build();
			// releases list (newest first). Every Minecraft version has its own jar:
			//   1.21.11 -> testohd-styles-X.jar        other versions -> testohd-styles-X+mc<version>.jar
			String mc = FabricLoader.getInstance().getModContainer("minecraft")
					.map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
			HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + REPO + "/releases?per_page=30"))
					.header("Accept", "application/vnd.github+json").header("User-Agent", "testohd-styles-updater")
					.timeout(Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (res.statusCode() != 200) {
				status = "GitHub: " + res.statusCode();
				state("failed", "GitHub " + res.statusCode());
				return;
			}
			String latest = null, url = null, fileName = null;
			String ownCurrent = current.replaceFirst("\\+.*$", "");
			for (JsonElement r : JsonParser.parseString(res.body()).getAsJsonArray()) {
				JsonObject release = r.getAsJsonObject();
				if (release.get("draft").getAsBoolean()) continue;
				// started over with 1.1: releases from before are an archive, the bridge only lifts old installs to 1.1
				JsonElement published = release.get("published_at");
				if (published == null || published.isJsonNull() || published.getAsString().compareTo(SERIES_START) < 0) continue;
				if (BRIDGE_TAG.equals(release.get("tag_name").getAsString())) continue;
				String version = release.get("tag_name").getAsString().replaceFirst("^[vV]", "").replaceFirst("-mc.*$", "");
				for (JsonElement e : release.getAsJsonArray("assets")) {
					String name = e.getAsJsonObject().get("name").getAsString();
					if (!name.endsWith(".jar") || name.contains("sources")) continue;
					boolean forThis = name.contains("+mc") ? name.endsWith("+mc" + mc + ".jar") : mc.equals("1.21.11");
					if (forThis && (latest == null || compare(version, latest) > 0)) {
						latest = version;
						url = e.getAsJsonObject().get("browser_download_url").getAsString();
						fileName = name;
					}
				}
			}
			if (latest == null || compare(latest, ownCurrent) <= 0) {
				status = "up to date (" + current + ")";
				state("uptodate", current);
				return;
			}
			if (url == null) return;
			if (latest.equals(readyVersion)) { // already downloaded, waits for the restart
				state("ready", latest);
				return;
			}

			Path modsDir = ownJar.getParent();
			Path newJar = modsDir.resolve(fileName);
			Path update = modsDir.resolve(fileName + ".update");
			Path tmp = modsDir.resolve(fileName + ".download");
			HttpResponse<InputStream> dl = http.send(HttpRequest.newBuilder(URI.create(url))
					.header("User-Agent", "testohd-styles-updater").timeout(Duration.ofMinutes(2)).GET().build(),
					HttpResponse.BodyHandlers.ofInputStream());
			if (dl.statusCode() != 200) {
				state("failed", "Download " + dl.statusCode());
				return;
			}
			try (InputStream in = dl.body()) {
				Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
			}
			if (Files.size(tmp) < 10_000) { // not a real jar
				Files.deleteIfExists(tmp);
				return;
			}
			Files.move(tmp, update, StandardCopyOption.REPLACE_EXISTING);
			installOnExit(ownJar, update, newJar);
			status = "update " + latest + " ready";
			readyVersion = latest;
			state("ready", latest);
			PackMixerClient.LOGGER.info("Testo Styles {} downloaded, will be installed when the game closes", latest);
			boolean de = Minecraft.getInstance().getLanguageManager().getSelected().toLowerCase(Locale.ROOT).startsWith("de");
			pendingMessage = Component.literal("[Testo Styles] ").withStyle(ChatFormatting.LIGHT_PURPLE)
					.append(Component.literal(de
							? "Update " + latest + " wurde geladen – starte Minecraft neu, dann ist es aktiv."
							: "Update " + latest + " downloaded – restart Minecraft to use it.").withStyle(ChatFormatting.WHITE));
		} catch (Exception e) {
			status = "check failed";
			state("failed", e.getClass().getSimpleName());
			PackMixerClient.LOGGER.warn("Update check failed: {}", e.toString());
		}
	}

	/** An update was downloaded earlier but could not be installed yet -> try again when the game closes. */
	private static void retryPendingInstall() {
		try {
			ModContainer mod = FabricLoader.getInstance().getModContainer(PackMixerClient.MOD_ID).orElse(null);
			if (mod == null) return;
			Path ownJar = mod.getOrigin().getPaths().stream().filter(p -> p.toString().endsWith(".jar")).findFirst().orElse(null);
			if (ownJar == null) return;
			try (var files = Files.list(ownJar.getParent())) {
				for (Path u : files.filter(p -> p.getFileName().toString().startsWith("testohd-styles-")
						&& p.getFileName().toString().endsWith(".jar.update")).toList()) {
					String name = u.getFileName().toString();
					installOnExit(ownJar, u, u.resolveSibling(name.substring(0, name.length() - ".update".length())));
				}
			}
		} catch (Exception ignored) {
		}
	}

	/** Swaps the jars after the game process has ended (on Windows a running jar is locked). */
	private static void installOnExit(Path oldJar, Path update, Path newJar) {
		if (!HOOKED.add(update.toString())) return; // only once per downloaded file
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			try {
				if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
					Path bat = Files.createTempFile("testohd-update", ".bat");
					String script = "@echo off\r\n"
							+ "for /l %%i in (1,1,60) do (\r\n"
							+ "  ping -n 2 127.0.0.1 >nul\r\n"
							+ "  del /f /q \"" + oldJar + "\" 2>nul\r\n"
							+ "  if not exist \"" + oldJar + "\" goto swap\r\n"
							+ ")\r\n"
							+ "exit /b\r\n"
							+ ":swap\r\n"
							+ "move /y \"" + update + "\" \"" + newJar + "\" >nul\r\n"
							+ "del \"%~f0\"\r\n";
					Files.writeString(bat, script, StandardCharsets.ISO_8859_1);
					new ProcessBuilder("cmd", "/c", bat.toString()).start(); // keeps running after Java has exited
				} else {
					Files.deleteIfExists(oldJar);
					Files.move(update, newJar, StandardCopyOption.REPLACE_EXISTING);
				}
			} catch (Exception e) {
				// keep the old version; the update is tried again next time
			}
		}, "Testo Styles update installer"));
	}

	/** Compares versions like 1.2.10 numerically. */
	static int compare(String a, String b) {
		String[] x = a.split("[.+-]"), y = b.split("[.+-]");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int p = i < x.length ? parse(x[i]) : 0, q = i < y.length ? parse(y[i]) : 0;
			if (p != q) return Integer.compare(p, q);
		}
		return 0;
	}

	private static int parse(String s) {
		try {
			return Integer.parseInt(s.replaceAll("\\D", ""));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private Updater() {
	}
}

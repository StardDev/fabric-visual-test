package CAMBIA.ESTO;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.network.ClientConnection;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Temporal: ejecuta las órdenes de run/cmd.txt (una por línea), para pruebas dirigidas desde fuera. Regístrala en el
 * inicializador de cliente y arranca el cliente con -Dagent=true. Yarn 1.21.1.
 */
final class ClientAgent {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("agent");
	private static final Deque<String> QUEUE = new ArrayDeque<>();
	private static int sleep, poll, cutTicks = -1;
	private static Float pitch, yaw;

	private ClientAgent() {
	}

	private static void log(String text, Object... args) {
		LOGGER.info("AGENT " + text, args);
	}

	static void register() {
		if (!Boolean.getBoolean("agent")) return;
		ClientTickEvents.START_CLIENT_TICK.register(client -> {
			client.options.pauseOnLostFocus = false;
			client.options.tutorialStep = net.minecraft.client.tutorial.TutorialStep.NONE;
			client.options.joinedFirstServer = true;
			client.getToastManager().clear();
			if (client.currentScreen instanceof AccessibilityOnboardingScreen) {
				client.options.onboardAccessibility = false;
				client.setScreen(new TitleScreen());
			}
			try {
				cut(client);
				run(client);
			} catch (Throwable e) {
				log("ERROR {}", e.toString());
			}
		});
	}

	/** Cierra el socket de golpe {@code cutTicks} ticks después de abrirse la conexión. */
	private static void cut(MinecraftClient client) throws Exception {
		if (cutTicks < 0) return;
		ClientConnection connection = null;
		if (client.currentScreen instanceof ConnectScreen screen) {
			var c = ConnectScreen.class.getDeclaredField("connection");
			c.setAccessible(true);
			connection = (ClientConnection) c.get(screen);
		} else if (client.getNetworkHandler() != null) connection = client.getNetworkHandler().getConnection();
		// Los ticks cuentan desde que hay conexión.
		if (connection == null || cutTicks-- > 0) return;
		var channel = ClientConnection.class.getDeclaredField("channel");
		channel.setAccessible(true);
		((io.netty.channel.Channel) channel.get(connection)).close();
		log("cut done on {}", client.currentScreen == null ? "world" : client.currentScreen.getClass().getSimpleName());
	}

	private static void run(MinecraftClient client) throws Exception {
		if (++poll % 5 == 0) {
			Path file = client.runDirectory.toPath().resolve("cmd.txt");
			if (Files.exists(file)) {
				QUEUE.addAll(Files.readAllLines(file));
				Files.delete(file);
			}
		}
		if (pitch != null && client.player != null) {
			client.player.setPitch(pitch);
			client.player.setYaw(yaw);
		}
		while (sleep == 0 && !QUEUE.isEmpty()) {
			String line = QUEUE.peek().strip();
			if (line.equals("waitworld") || line.equals("waittitle")) {
				boolean ok = client.getOverlay() == null && (line.equals("waitworld") ? client.player != null && client.currentScreen == null
						: client.world == null && client.currentScreen instanceof TitleScreen);
				if (!ok && client.currentScreen instanceof DisconnectedScreen) {
					log("DISCONNECTED {}", reason((DisconnectedScreen) client.currentScreen));
					if (line.equals("waittitle")) client.setScreen(new TitleScreen());
					QUEUE.poll();
					continue;
				}
				if (!ok) return;
			}
			QUEUE.poll();
			if (!line.isEmpty()) execute(client, line);
		}
		if (sleep > 0) sleep--;
	}

	private static String reason(DisconnectedScreen screen) throws Exception {
		var info = DisconnectedScreen.class.getDeclaredField("info");
		info.setAccessible(true);
		return ((net.minecraft.network.DisconnectionInfo) info.get(screen)).reason().getString();
	}

	private static void execute(MinecraftClient client, String line) throws Exception {
		String[] parts = line.split(" ", 2);
		String arg = parts.length > 1 ? parts[1] : "";
		switch (parts[0]) {
			case "waitworld", "waittitle" -> { }
			case "sleep" -> sleep = Integer.parseInt(arg);
			case "join" -> {
				client.setScreen(new TitleScreen());
				ConnectScreen.connect(new TitleScreen(), client, ServerAddress.parse("127.0.0.1:" + arg),
						new ServerInfo("t", "127.0.0.1:" + arg, ServerInfo.ServerType.OTHER), false, null);
			}
			case "cut" -> {
				cutTicks = Integer.parseInt(arg);
			}
			case "quit" -> {
				if (client.world != null) client.world.disconnect();
				client.disconnect(new TitleScreen());
			}
			case "cmd" -> client.getNetworkHandler().sendChatCommand(arg);
			case "shot" -> {
				client.inGameHud.getChatHud().clear(false);
				ScreenshotRecorder.saveScreenshot(client.runDirectory, arg + ".png", client.getFramebuffer(), m -> { });
			}
			case "clear" -> client.inGameHud.getChatHud().clear(false);
			case "view" -> client.options.setPerspective(Perspective.values()[Integer.parseInt(arg)]);
			case "look" -> {
				yaw = Float.parseFloat(arg.split(" ")[0]);
				pitch = Float.parseFloat(arg.split(" ")[1]);
			}
			case "slot" -> client.player.getInventory().selectedSlot = Integer.parseInt(arg);
			case "hold" -> client.options.useKey.setPressed(arg.equals("1"));
			case "click" -> KeyBinding.onKeyPressed((arg.equals("attack") ? client.options.attackKey : client.options.useKey).getDefaultKey());
			case "screen" -> {
				if (arg.equals("creative")) client.setScreen(new CreativeInventoryScreen(client.player, client.player.networkHandler.getEnabledFeatures(), true));
				else if (client.player != null) client.player.closeHandledScreen();
			}
			case "tab" -> {
				var group = Registries.ITEM_GROUP.get(net.minecraft.util.Identifier.of(arg));
				log("tab {} = {}", arg, group == null ? null : group.getDisplayStacks().size());
				var m = CreativeInventoryScreen.class.getDeclaredMethod("setSelectedTab", net.minecraft.item.ItemGroup.class);
				m.setAccessible(true);
				m.invoke(client.currentScreen, group);
			}
			// Un campo o método estático sin argumentos: "get paquete.Clase miembro".
			case "get" -> log("get {} = {}", arg, member(arg));
			// Clic izquierdo en la pantalla abierta, en coordenadas de GUI: "mouse x y".
			case "mouse" -> {
				String[] p = arg.split(" ");
				double x = Double.parseDouble(p[0]), y = Double.parseDouble(p[1]);
				log("mouse {} = {}", arg, client.currentScreen != null && client.currentScreen.mouseClicked(x, y, 0));
				if (client.currentScreen != null) client.currentScreen.mouseReleased(x, y, 0);
			}
			case "size" -> log("size {}x{}", client.getWindow().getScaledWidth(), client.getWindow().getScaledHeight());
			case "hitboxes" -> log("hitboxes {}", client.getEntityRenderDispatcher().shouldRenderHitboxes());
			case "hwnd" -> log("hwnd {}", org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(client.getWindow().getHandle()));
			case "keys" -> log("keys {}", java.util.Arrays.stream(client.options.allKeys).map(k -> k.getTranslationKey() + "=" + k.getBoundKeyTranslationKey()).filter(k -> k.contains(arg)).toList());
			case "state" -> log("state {}: screen={} world={} items={}", arg,
					client.currentScreen == null ? null : client.currentScreen.getClass().getSimpleName(), client.world != null, Registries.ITEM.size());
			case "hands" -> log("hands {}: main={} off={} using={} inv={}", arg, client.player.getMainHandStack(), client.player.getOffHandStack(),
					client.player.isUsingItem(), client.player.getInventory().main.stream().filter(s -> !s.isEmpty()).map(s -> s.getItem().toString() + "x" + s.getCount()).toList());
			case "block" -> {
				String[] p = arg.split(" ");
				log("block {} = {}", arg, Registries.BLOCK.getId(client.world.getBlockState(new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]))).getBlock()));
			}
			case "single" -> client.createIntegratedServerLoader().createAndStart("single-" + System.currentTimeMillis(),
					new LevelInfo("single", GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), DataConfiguration.SAFE_MODE),
					new GeneratorOptions(0, false, false),
					registries -> registries.get(RegistryKeys.WORLD_PRESET).entryOf(WorldPresets.FLAT).value().createDimensionsRegistryHolder(), new TitleScreen());
			case "stop" -> client.scheduleStop();
			case "done" -> log("done {}", arg);
			default -> log("unknown {}", line);
		}
	}

	private static Object member(String path) throws Exception {
		String[] p = path.split(" ");
		Class<?> type = Class.forName(p[0]);
		for (var f : type.getDeclaredFields()) {
			if (!f.getName().equals(p[1])) continue;
			f.setAccessible(true);
			return f.get(null);
		}
		var m = type.getDeclaredMethod(p[1]);
		m.setAccessible(true);
		return m.invoke(null);
	}
}

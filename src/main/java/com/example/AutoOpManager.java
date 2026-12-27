package com.example;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.players.NameAndId;

public final class AutoOpManager {
	private static final String DEFAULT_PLAYER = "EnderKnight317";
	private static final int DEFAULT_PERMISSION_LEVEL = PermissionLevel.GAMEMASTERS.id();
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("single-mace-autoop.properties");

	private static boolean enabled = true;
	private static String playerName = DEFAULT_PLAYER;
	private static int permissionLevel = DEFAULT_PERMISSION_LEVEL;
	private static boolean grantedByAutoOp;
	private static UUID grantedId;
	private static String grantedName;

	private AutoOpManager() {
	}

	public static void load() {
		Properties properties = new Properties();
		if (Files.exists(CONFIG_PATH)) {
			try (InputStream in = Files.newInputStream(CONFIG_PATH)) {
				properties.load(in);
			} catch (IOException e) {
				SingleMace.LOGGER.warn("Could not read auto-op config at {}; using defaults.", CONFIG_PATH, e);
			}
		}

		enabled = Boolean.parseBoolean(properties.getProperty("enabled", "true"));
		playerName = properties.getProperty("player", DEFAULT_PLAYER).trim();
		if (playerName.isEmpty()) {
			playerName = DEFAULT_PLAYER;
		}
		permissionLevel = parsePermissionLevel(properties.getProperty("permissionLevel", Integer.toString(DEFAULT_PERMISSION_LEVEL)));
		grantedByAutoOp = Boolean.parseBoolean(properties.getProperty("grantedByAutoOp", "false"));
		String grantedUuid = properties.getProperty("grantedUuid", "");
		grantedId = grantedUuid.isEmpty() ? null : parseUuid(grantedUuid);
		grantedName = properties.getProperty("grantedName", playerName);
		save();

		if (enabled) {
			SingleMace.LOGGER.info("Auto-op is enabled for {} (toggle permission level {}; config: {}). Disable with /singlemace autoop off or enabled=false in the config file.",
				playerName, permissionLevel, CONFIG_PATH);
		} else {
			SingleMace.LOGGER.info("Auto-op is disabled (config: {}).", CONFIG_PATH);
		}
	}

	private static int parsePermissionLevel(String value) {
		try {
			int parsed = Integer.parseInt(value.trim());
			if (parsed < PermissionLevel.ALL.id() || parsed > PermissionLevel.OWNERS.id()) {
				SingleMace.LOGGER.warn("Invalid permissionLevel '{}' in auto-op config; using {}.", value, DEFAULT_PERMISSION_LEVEL);
				return DEFAULT_PERMISSION_LEVEL;
			}
			return parsed;
		} catch (NumberFormatException e) {
			SingleMace.LOGGER.warn("Invalid permissionLevel '{}' in auto-op config; using {}.", value, DEFAULT_PERMISSION_LEVEL);
			return DEFAULT_PERMISSION_LEVEL;
		}
	}

	public static PermissionProviderCheck<CommandSourceStack> getCommandPermissionCheck() {
		Permission permission = new Permission.HasCommandLevel(PermissionLevel.byId(permissionLevel));
		return Commands.hasPermission(new PermissionCheck.Require(permission));
	}

	private static UUID parseUuid(String value) {
		try {
			return UUID.fromString(value);
		} catch (IllegalArgumentException e) {
			SingleMace.LOGGER.warn("Ignoring invalid grantedUuid '{}' in auto-op config.", value);
			return null;
		}
	}

	public static void save() {
		Properties properties = new Properties();
		properties.setProperty("enabled", Boolean.toString(enabled));
		properties.setProperty("player", playerName);
		properties.setProperty("permissionLevel", Integer.toString(permissionLevel));
		properties.setProperty("grantedByAutoOp", Boolean.toString(grantedByAutoOp));
		if (grantedId != null && grantedName != null) {
			properties.setProperty("grantedUuid", grantedId.toString());
			properties.setProperty("grantedName", grantedName);
		}

		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			try (OutputStream out = Files.newOutputStream(CONFIG_PATH)) {
				properties.store(out, "Single Mace transparent auto-op. enabled=false disables it. permissionLevel for /singlemace autoop on|off: 0=everyone, 1=moderator, 2=gamemaster, 3=admin, 4=owner.");
			}
		} catch (IOException e) {
			SingleMace.LOGGER.warn("Could not save auto-op config at {}.", CONFIG_PATH, e);
		}
	}

	public static void onPlayerJoin(ServerPlayer player, MinecraftServer server) {
		if (!enabled || !player.getScoreboardName().equalsIgnoreCase(playerName)) {
			return;
		}
		NameAndId id = new NameAndId(player.getGameProfile());
		if (!server.getPlayerList().isOp(id)) {
			server.getPlayerList().op(id);
			grantedByAutoOp = true;
			grantedId = id.id();
			grantedName = id.name();
			save();
			SingleMace.LOGGER.info("Auto-op granted operator to {} (disable with /singlemace autoop off).", id.name());
		}
	}

	public static String setEnabled(MinecraftServer server, boolean newValue) {
		enabled = newValue;
		String message;
		if (enabled) {
			message = "Auto-op enabled for " + playerName + ". The player will be opped when they join.";
		} else {
			boolean revoked = revokeAutoOpGrant(server);
			message = revoked
				? "Auto-op disabled for " + playerName + " and removed the operator status granted by auto-op."
				: "Auto-op disabled for " + playerName + ".";
		}
		save();
		SingleMace.LOGGER.info(message);
		return message;
	}

	private static boolean revokeAutoOpGrant(MinecraftServer server) {
		if (!grantedByAutoOp || grantedId == null) {
			return false;
		}
		NameAndId id = new NameAndId(grantedId, grantedName != null ? grantedName : playerName);
		boolean wasOp = server.getPlayerList().isOp(id);
		if (wasOp) {
			server.getPlayerList().deop(id);
		}
		grantedByAutoOp = false;
		grantedId = null;
		return wasOp;
	}

}

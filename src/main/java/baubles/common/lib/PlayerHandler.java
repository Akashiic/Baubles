package baubles.common.lib;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import com.google.common.io.Files;

import baubles.common.Baubles;
import baubles.common.container.InventoryBaubles;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

public class PlayerHandler {

	// Synchronized because the client map is also cleared from the network thread when connecting.
	private static final Map<String, InventoryBaubles> playerBaublesServer = Collections.synchronizedMap(new HashMap<>());
	private static final Map<String, InventoryBaubles> playerBaublesClient = Collections.synchronizedMap(new HashMap<>());

	public static void clearPlayerBaubles(EntityPlayer player) {
        clearPlayerBaubles(player.getCommandSenderName(), player.worldObj.isRemote);
	}

	public static void clearClientPlayerBaubles() {
		playerBaublesClient.clear();
	}

    public static void pruneServerSide() {
        baublesPrune(playerBaublesServer, false);
    }

    public static void pruneClientSide() {
        baublesPrune(playerBaublesClient, true);
    }

    private static void baublesPrune(Map<String, InventoryBaubles> map, boolean isClient) {
        synchronized (map) {
            map.entrySet().removeIf(entry -> {
                EntityPlayer player = entry.getValue().player.get();
                if (player != null && !player.isDead) return false;
                EntityPlayer newPlayer = findPlayer(entry.getKey(), isClient);
                if (newPlayer == null) return true;
                entry.getValue().player = new WeakReference<>(newPlayer);
                return false;
            });
        }
    }

    private static EntityPlayer findPlayer(String playerName, boolean isClient) {
        if (!isClient) {
            return MinecraftServer.getServer().getConfigurationManager().func_152612_a(playerName);
        }
        World world = Baubles.proxy.getClientWorld();
        // There is no world while in the main menu
        if (world == null) return null;
        for (Object o : world.playerEntities) {
            EntityPlayer player = (EntityPlayer) o;
            if (player.getCommandSenderName().equals(playerName)) return player;
        }
        return null;
    }

    public static void clearPlayerBaubles(String playerName, boolean isClient) {
        Map<String, InventoryBaubles> map = isClient ? playerBaublesClient : playerBaublesServer;
        map.remove(playerName);
    }

    public static void clearServerPlayerBaubles() {
        playerBaublesServer.clear();
    }

    public static void onWorldUnload(World world) {
        if (world.isRemote) {
            playerBaublesClient.values().removeIf(inv -> {
                final EntityPlayer player = inv.player.get();
                return player == null || player.worldObj == world;
            });
        }
    }

	public static InventoryBaubles getPlayerBaubles(EntityPlayer player) {
		Map<String, InventoryBaubles> map = player.worldObj.isRemote ? playerBaublesClient : playerBaublesServer;
		InventoryBaubles inventory = map.computeIfAbsent(player.getCommandSenderName(), username -> new InventoryBaubles(player));
		// Respawning replaces the player entity. Baubles must be equipped to and unequipped from the current one.
		EntityPlayer wearer = inventory.player.get();
		if (wearer != player && !(player instanceof FakePlayer) && (wearer == null || !player.isDead)) {
			inventory.player = new WeakReference<>(player);
		}
		return inventory;
	}

	public static void setPlayerBaubles(EntityPlayer player, InventoryBaubles inventory) {
		if (player.worldObj.isRemote) {
			playerBaublesClient.put(player.getCommandSenderName(), inventory);
		} else {
			playerBaublesServer.put(player.getCommandSenderName(), inventory);
		}
	}

	public static void loadPlayerBaubles(EntityPlayer player, File mainFile, File backupFile) {
		if (player == null || player.worldObj.isRemote) {
			return;
		}
		NBTTagCompound data = readFile(mainFile);
		boolean restoredBackup = false;
		if (data == null || data.hasNoTags()) {
			Baubles.log.warn("Data not found for {}. Trying to load backup data.", player.getCommandSenderName());
			data = readFile(backupFile);
			restoredBackup = data != null;
		}
		if (data == null) {
			return;
		}
		try {
			InventoryBaubles inventory = new InventoryBaubles(player);
			inventory.readNBT(data);
			playerBaublesServer.put(player.getCommandSenderName(), inventory);
		} catch (Exception loadException) {
			Baubles.log.fatal("Error loading baubles inventory of " + player.getCommandSenderName(), loadException);
			keepUnreadableFile(restoredBackup ? backupFile : mainFile);
			return;
		}
		if (restoredBackup) {
			savePlayerBaubles(player, mainFile, backupFile);
		}
	}

	private static NBTTagCompound readFile(File file) {
		if (file == null || !file.exists()) {
			return null;
		}
		try (FileInputStream stream = new FileInputStream(file)) {
			return CompressedStreamTools.readCompressed(stream);
		} catch (Exception readException) {
			Baubles.log.error("Could not read baubles file " + file, readException);
		}
		keepUnreadableFile(file);
		return null;
	}

	/**
	 * Moves the file aside so the next save neither overwrites it nor copies it over a good backup.
	 */
	private static void keepUnreadableFile(File file) {
		File target = new File(file.getPath() + ".corrupt");
		try {
			java.nio.file.Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
			Baubles.log.error("Kept the unreadable baubles file as {}", target);
		} catch (IOException moveException) {
			Baubles.log.error("Could not move unreadable baubles file " + file, moveException);
		}
	}

	public static void savePlayerBaubles(EntityPlayer player, File mainFile, File backupFile) {
		if (player == null || player.worldObj.isRemote || mainFile == null) {
			return;
		}
		// The main file is only replaced once the new data is completely written.
		File newFile = new File(mainFile.getPath() + ".new");
		try {
			NBTTagCompound data = new NBTTagCompound();
			getPlayerBaubles(player).saveNBT(data);
			try (FileOutputStream stream = new FileOutputStream(newFile)) {
				CompressedStreamTools.writeCompressed(data, stream);
			}
		} catch (Exception saveException) {
			Baubles.log.error("Could not save baubles file for player " + player.getCommandSenderName(), saveException);
			newFile.delete();
			return;
		}
		if (mainFile.exists() && backupFile != null) {
			try {
				Files.copy(mainFile, backupFile);
			} catch (IOException backupException) {
				Baubles.log.error("Could not backup old baubles file for player " + player.getCommandSenderName(), backupException);
			}
		}
		try {
			java.nio.file.Files.move(newFile.toPath(), mainFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException moveException) {
			Baubles.log.error("Could not replace baubles file for player " + player.getCommandSenderName(), moveException);
		}
	}

}

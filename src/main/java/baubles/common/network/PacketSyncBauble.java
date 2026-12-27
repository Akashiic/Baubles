package baubles.common.network;

import java.io.IOException;

import baubles.api.IBauble;
import baubles.common.Baubles;
import baubles.common.container.InventoryBaubles;
import baubles.common.lib.PlayerHandler;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.World;

public class PacketSyncBauble implements IMessage, IMessageHandler<PacketSyncBauble, IMessage> {

	int slot;
	int playerId;
	ItemStack bauble = null;
	// The same bauble with new data, not a bauble being equipped or unequipped.
	boolean modifiedInPlace;

	public PacketSyncBauble() {}

	public PacketSyncBauble(EntityPlayer player, int slot) {
		this(player, slot, false);
	}

	public PacketSyncBauble(EntityPlayer player, int slot, boolean modifiedInPlace) {
		this.modifiedInPlace = modifiedInPlace;
		this.slot = slot;
		this.bauble = PlayerHandler.getPlayerBaubles(player).getStackInSlot(slot);
		this.playerId = player.getEntityId();
	}

	@Override
	public void toBytes(ByteBuf buffer) {
		buffer.writeShort(slot);
		buffer.writeInt(playerId);
		buffer.writeBoolean(modifiedInPlace);
		PacketBuffer pb = new PacketBuffer(buffer);
		try { pb.writeItemStackToBuffer(bauble); } catch (IOException ignored) {}
	}

	@Override
	public void fromBytes(ByteBuf buffer) {
		slot = buffer.readUnsignedShort();
		playerId = buffer.readInt();
		modifiedInPlace = buffer.readBoolean();
		PacketBuffer pb = new PacketBuffer(buffer);
		try { bauble = pb.readItemStackFromBuffer(); } catch (IOException ignored) {}
	}

	@Override
	public IMessage onMessage(PacketSyncBauble message, MessageContext ctx) {
		World world = Baubles.proxy.getClientWorld();
		if (world == null) return null;
		Entity e = world.getEntityByID(message.playerId);
		if (e instanceof EntityPlayer player) {
            InventoryBaubles baubles = PlayerHandler.getPlayerBaubles(player);
            if (message.slot >= baubles.getSizeInventory()) return null;
            ItemStack current = baubles.getStackInSlot(message.slot);
            if (message.modifiedInPlace && current != null && message.bauble != null
                    && current.getItem() == message.bauble.getItem()) {
                // No onUnequipped and onEquipped for a bauble that stays on.
                baubles.stackList[message.slot] = message.bauble;
            } else {
                baubles.setInventorySlotContents(message.slot, message.bauble);
            }
		}
		return null;
	}
}

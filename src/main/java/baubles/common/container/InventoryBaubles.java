package baubles.common.container;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

import baubles.api.IBauble;
import baubles.api.expanded.BaubleExpandedSlots;
import baubles.common.Baubles;
import baubles.common.BaublesConfig;
import baubles.common.lib.BaubleTypeHelper;
import baubles.common.lib.ItemStackHelper;
import baubles.common.network.PacketHandler;
import baubles.common.network.PacketSyncBauble;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.MathHelper;

public class InventoryBaubles implements IInventory {
    public ItemStack[] stackList;
    private Container eventHandler;
    public WeakReference<EntityPlayer> player;
    public boolean blockEvents = false;

    public InventoryBaubles(EntityPlayer player) {
        stackList = new ItemStack[BaubleExpandedSlots.slotsCurrentlyUsed()];
        this.player = new WeakReference<>(player);
    }

    public Container getEventHandler() {
        return eventHandler;
    }

    public void setEventHandler(Container eventHandler) {
        this.eventHandler = eventHandler;
    }

    /**
     * Returns the number of slots in the inventory.
     */
    @Override
    public int getSizeInventory() {
        return stackList.length;
    }

    /**
     * Returns the stack in slot i
     */
    @Override
    public ItemStack getStackInSlot(int slot) {
        return isInBounds(slot) ? stackList[slot] : null;
    }

    private boolean isInBounds(int slot) {
        return slot >= 0 && slot < stackList.length;
    }

    /**
     * Returns the name of the inventory
     */
    @Override
    public String getInventoryName() {
        return "";
    }

    /**
     * Returns if the inventory is named
     */
    @Override
    public boolean hasCustomInventoryName() {
        return false;
    }

    /**
     * When some containers are closed they call this on each slot, then drop
     * whatever it returns as an EntityItem - like when you close a workbench
     * GUI.
     */
    @Override
    public ItemStack getStackInSlotOnClosing(int slot) {
        if(isInBounds(slot) && stackList[slot] != null) {
            ItemStack itemstack = this.stackList[slot];
            stackList[slot] = null;
            return itemstack;
        } else {
            return null;
        }
    }

    /**
     * Removes from an inventory slot (first arg) up to a specified number
     * (second arg) of items and returns them in a new stack.
     */
    @Override
    public ItemStack decrStackSize(int slot, int decrementBy) {
        if(isInBounds(slot) && stackList[slot] != null) {
            ItemStack itemstack;

            if(stackList[slot].stackSize <= decrementBy) {
                itemstack = stackList[slot];
                stackList[slot] = null;
            } else {
                itemstack = stackList[slot].splitStack(decrementBy);
            }
            fireUnequipped(itemstack);

            if(eventHandler != null)
                eventHandler.onCraftMatrixChanged(this);
            syncSlotToClients(slot);
            return itemstack;
        } else {
            return null;
        }
    }

    /**
     * Sets the given item stack to the specified slot in the inventory (can be
     * crafting or armor sections).
     */
    @Override
    public void setInventorySlotContents(int slot, ItemStack stack) {
        if (!isInBounds(slot)) {
            Baubles.log.warn("Ignoring {} for bauble slot {}, only {} slots exist", stack, slot, stackList.length);
            return;
        }
        if (!blockEvents) {
            fireUnequipped(stackList[slot]);
        }
        stackList[slot] = stack;
        if (!blockEvents && stack != null && stack.getItem() instanceof IBauble bauble) {
            final EntityPlayer wearer = player.get();
            if (wearer != null) {
                bauble.onEquipped(stack, wearer);
            }
        }
        if (eventHandler != null) {
            eventHandler.onCraftMatrixChanged(this);
        }
        syncSlotToClients(slot);
    }

    private void fireUnequipped(ItemStack stack) {
        final EntityPlayer wearer = player.get();
        if (wearer != null && stack != null && stack.getItem() instanceof IBauble bauble) {
            bauble.onUnequipped(stack, wearer);
        }
    }

    /**
     * Returns the maximum stack size for an inventory slot.
     */
    @Override
    public int getInventoryStackLimit() {
        return 1;
    }

    /**
     * For tile entities, ensures the chunk containing the tile entity is saved
     * to disk later - the game won't think it hasn't changed and skip it.
     */
    @Override
    public void markDirty() {
        try {
            player.get().inventory.markDirty();
        } catch (Exception ignored) {
        }
    }

    /**
     * Do not make give this method the name canInteractWith because it clashes
     * with Container
     */
    @Override
    public boolean isUseableByPlayer(EntityPlayer player) {
        return true;
    }

    @Override
    public void openInventory() {
    }

    @Override
    public void closeInventory() {
    }

    /**
     * Returns true if automation is allowed to insert the given stack (ignoring
     * stack size) into the given slot.
     */
    @Override
    public boolean isItemValidForSlot(int slot, ItemStack stack) {
        final EntityPlayer wearer = player.get();
        return isInBounds(slot) && wearer != null
            && stack != null && stack.getItem() instanceof IBauble bauble
            && BaubleTypeHelper.fitsSlotType(stack, BaubleExpandedSlots.getSlotType(slot))
            && bauble.canEquip(stack, wearer);
    }

    /**
     * Hands back items worn in unused slots. Those slots are hidden unless showUnusedSlots is enabled, so after a
     * change to the slot layout the player could not reach them.
     */
    public void returnItemsInHiddenSlots() {
        final EntityPlayer wearer = player.get();
        if (wearer == null || wearer.worldObj.isRemote || BaublesConfig.showUnusedSlots) {
            return;
        }
        for (int slot = 0; slot < stackList.length; slot++) {
            if (stackList[slot] == null || !BaubleExpandedSlots.unknownType.equals(BaubleExpandedSlots.getSlotType(slot))) {
                continue;
            }
            ItemStack stack = stackList[slot];
            setInventorySlotContents(slot, null);
            if (!wearer.inventory.addItemStackToInventory(stack)) {
                wearer.dropPlayerItemWithRandomChoice(stack, false);
            }
        }
    }

    public void saveNBT(EntityPlayer player) {
        NBTTagCompound tags = player.getEntityData();
        saveNBT(tags);
    }

    public void saveNBT(NBTTagCompound tags) {
        NBTTagList tagList = new NBTTagList();
        NBTTagCompound invSlot;
        for (int slot = 0; slot < stackList.length; ++slot) {
            if (stackList[slot] != null) {
                invSlot = new NBTTagCompound();
                invSlot.setByte("Slot", (byte) slot);
                stackList[slot].writeToNBT(invSlot);
                tagList.appendTag(invSlot);
            }
        }
        tags.setTag("Baubles.Inventory", tagList);
    }

    public void readNBT(EntityPlayer player) {
        NBTTagCompound tags = player.getEntityData();
        readNBT(tags);
    }

    public void readNBT(NBTTagCompound tags) {
        NBTTagList tagList = tags.getTagList("Baubles.Inventory", 10);
        for (int i = 0; i < tagList.tagCount(); ++i) {
            NBTTagCompound nbttagcompound = (NBTTagCompound) tagList.getCompoundTagAt(i);
            int slot = nbttagcompound.getByte("Slot") & 255;
            ItemStack itemstack = ItemStack.loadItemStackFromNBT(nbttagcompound);
            if (itemstack != null) {
                stackList[slot] = itemstack;
            }
        }
    }

    public void dropItems(ArrayList<EntityItem> drops) {
        final EntityPlayer wearer = player.get();
        if (wearer == null) return;
        for (int slot = 0; slot < stackList.length; ++slot) {
            if (stackList[slot] != null) {
                EntityItem item = new EntityItem(wearer.worldObj,
                    wearer.posX,
                    wearer.posY + wearer.eyeHeight, wearer.posZ,
                    stackList[slot].copy());
                item.delayBeforeCanPickup = 40;
                float f1 = wearer.worldObj.rand.nextFloat() * 0.5F;
                float f2 = wearer.worldObj.rand.nextFloat() * (float) Math.PI * 2.0F;
                item.motionX = (-MathHelper.sin(f2) * f1);
                item.motionZ = (MathHelper.cos(f2) * f1);
                item.motionY = 0.20000000298023224D;
                drops.add(item);
                stackList[slot] = null;
                syncSlotToClients(slot);
            }
        }
    }

    public void dropItemsAt(ArrayList<EntityItem> drops, Entity entity) {
        for (int slot = 0; slot < stackList.length; ++slot) {
            if (stackList[slot] != null && !ItemStackHelper.isSoulBound(stackList[slot])) {
                EntityItem item = new EntityItem(entity.worldObj,
                    entity.posX, entity.posY + entity.getEyeHeight(), entity.posZ,
                    stackList[slot].copy());
                item.delayBeforeCanPickup = 40;
                float f1 = entity.worldObj.rand.nextFloat() * 0.5F;
                float f2 = entity.worldObj.rand.nextFloat() * (float) Math.PI * 2.0F;
                item.motionX = (-MathHelper.sin(f2) * f1);
                item.motionZ = (MathHelper.cos(f2) * f1);
                item.motionY = 0.20000000298023224D;
                drops.add(item);
                stackList[slot] = null;
                syncSlotToClients(slot);
            }
        }
    }

    public void syncSlotToClients(int slot) {
        try {
            final EntityPlayer entityPlayer = this.player.get();
            if (entityPlayer instanceof EntityPlayerMP playerMP && !entityPlayer.worldObj.isRemote) {
                PacketHandler.sendToTracking(new PacketSyncBauble(playerMP, slot), playerMP, true);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

}

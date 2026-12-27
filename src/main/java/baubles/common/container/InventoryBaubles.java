package baubles.common.container;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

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
    // What clients were last told each slot holds.
    private final ItemStack[] syncedStacks;
    // Saved baubles whose slot no longer exists and that fit in no other one.
    private final List<ItemStack> displacedStacks = new ArrayList<>();

    public InventoryBaubles(EntityPlayer player) {
        stackList = new ItemStack[BaubleExpandedSlots.slotsCurrentlyUsed()];
        syncedStacks = new ItemStack[stackList.length];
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

        if (!displacedStacks.isEmpty()) {
            NBTTagList displacedList = new NBTTagList();
            for (ItemStack stack : displacedStacks) {
                displacedList.appendTag(stack.writeToNBT(new NBTTagCompound()));
            }
            tags.setTag("Baubles.Displaced", displacedList);
        } else {
            tags.removeTag("Baubles.Displaced");
        }
    }

    public void readNBT(EntityPlayer player) {
        NBTTagCompound tags = player.getEntityData();
        readNBT(tags);
    }

    public void readNBT(NBTTagCompound tags) {
        List<ItemStack> withoutSlot = new ArrayList<>();
        NBTTagList tagList = tags.getTagList("Baubles.Inventory", 10);
        for (int i = 0; i < tagList.tagCount(); ++i) {
            NBTTagCompound nbttagcompound = (NBTTagCompound) tagList.getCompoundTagAt(i);
            int slot = nbttagcompound.getByte("Slot") & 255;
            ItemStack itemstack = ItemStack.loadItemStackFromNBT(nbttagcompound);
            if (itemstack != null) {
                if (slot < stackList.length) {
                    stackList[slot] = itemstack;
                } else {
                    // There were more slots when this was saved, for example because a mod adding some was removed.
                    withoutSlot.add(itemstack);
                }
            }
        }

        NBTTagList displacedList = tags.getTagList("Baubles.Displaced", 10);
        for (int i = 0; i < displacedList.tagCount(); ++i) {
            ItemStack itemstack = ItemStack.loadItemStackFromNBT(displacedList.getCompoundTagAt(i));
            if (itemstack != null) {
                withoutSlot.add(itemstack);
            }
        }

        displacedStacks.clear();
        for (ItemStack itemstack : withoutSlot) {
            int slot = findFreeSlotFor(itemstack);
            if (slot >= 0) {
                stackList[slot] = itemstack;
            } else {
                displacedStacks.add(itemstack);
            }
        }
    }

    private int findFreeSlotFor(ItemStack stack) {
        for (int slot = 0; slot < stackList.length; slot++) {
            if (stackList[slot] == null && BaubleTypeHelper.fitsSlotType(stack, BaubleExpandedSlots.getSlotType(slot))) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * Gives the player the saved baubles that no longer have a slot, dropping what does not fit in their inventory.
     */
    public void returnDisplacedStacks(EntityPlayer player) {
        for (ItemStack stack : displacedStacks) {
            if (!player.inventory.addItemStackToInventory(stack)) {
                player.dropPlayerItemWithRandomChoice(stack, false);
            }
        }
        displacedStacks.clear();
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
        syncSlotToClients(slot, false);
    }

    /**
     * Sends the slots whose stack was modified in place (NBT, damage or size) to the clients. Without this the
     * client keeps showing and ticking the bauble as it was when equipped.
     */
    public void syncModifiedStacks() {
        for (int slot = 0; slot < stackList.length; slot++) {
            if (!ItemStack.areItemStacksEqual(stackList[slot], syncedStacks[slot])) {
                syncSlotToClients(slot, true);
            }
        }
    }

    private void syncSlotToClients(int slot, boolean modifiedInPlace) {
        try {
            final EntityPlayer entityPlayer = this.player.get();
            if (entityPlayer instanceof EntityPlayerMP playerMP && !entityPlayer.worldObj.isRemote) {
                syncedStacks[slot] = ItemStack.copyItemStack(stackList[slot]);
                PacketHandler.sendToTracking(new PacketSyncBauble(playerMP, slot, modifiedInPlace), playerMP, true);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

}

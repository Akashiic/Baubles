package baubles.common.container;

import baubles.api.IBauble;
import baubles.api.expanded.BaubleExpandedSlots;
import baubles.common.BaublesConfig;
import baubles.common.lib.BaubleTypeHelper;
import baubles.common.lib.PlayerHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCraftResult;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.inventory.SlotCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.util.IIcon;

import static baubles.common.BaublesConfig.maxColumns;
import static baubles.common.BaublesConfig.useOldGuiRendering;

public class ContainerPlayerExpanded extends Container {

    public InventoryCrafting craftMatrix = new InventoryCrafting(this, 2, 2);
    public IInventory craftResult = new InventoryCraftResult();
    public InventoryBaubles baubles;

    private final EntityPlayer thePlayer;

    private int slotsAdded = 0;

    private int baubleFirstSlotIndex = -1;
    /** Bauble slots shown in this container, less than the assigned slots when unused ones are hidden. */
    private final int baubleSlotCount;

    public ContainerPlayerExpanded(InventoryPlayer playerInv, boolean isClient, EntityPlayer player) {
        this.thePlayer = player;
        baubles = PlayerHandler.getPlayerBaubles(player);
        baubles.setEventHandler(this);

        int i;
        int j;

        // Crafting slots
        if (!useOldGuiRendering) {
            this.addSlotToContainer(new SlotCrafting(playerInv.player, this.craftMatrix, this.craftResult, 0, 144, 36));

            for (i = 0; i < 2; ++i) {
                for (j = 0; j < 2; ++j) {
                    this.addSlotToContainer(new Slot(this.craftMatrix, j + i * 2, 88 + j * 18, 26 + i * 18));
                }
            }
        }

        // Armor slots
        for (i = 0; i < 4; ++i) {
            final int k = i;
            this.addSlotToContainer(new Slot(playerInv, playerInv.getSizeInventory() - 1 - i, 8, 8 + i * 18) {
                @Override
                public int getSlotStackLimit() { return 1; }

                @Override
                public boolean isItemValid(ItemStack itemStack) {
                    if (itemStack == null || itemStack.getItem() == null) return false;
                    return itemStack.getItem().isValidArmor(itemStack, k, thePlayer);
                }

                @Override
                @SideOnly(Side.CLIENT)
                public IIcon getBackgroundIconIndex() {
                    return ItemArmor.func_94602_b(k);
                }
            });
        }

        final int slotOffset = 18;
        final int slotStartX = 80;
        final int slotStartY = 8;

        // Bauble slots
        baubleFirstSlotIndex = slotsAdded;
        String[] currentSlotAssignments = BaubleExpandedSlots.getCurrentSlotAssignments();
        baubleSlotCount = countVisibleSlots(currentSlotAssignments);
        final int columns = getColumns();
        int shown = 0;
        for (int baubleIndex = 0; baubleIndex < currentSlotAssignments.length; baubleIndex++) {
            String slotType = currentSlotAssignments[baubleIndex];
            if (!isSlotVisible(slotType)) {
                continue;
            }
            // The position depends on the shown slots, the inventory index must stay the assigned one.
            Slot slot = useOldGuiRendering
                ? new SlotBauble(baubles, slotType, baubleIndex, slotStartX + (slotOffset * (shown / 4)), slotStartY + (slotOffset * (shown % 4)))
                : new SlotBauble(baubles, slotType, baubleIndex, -18 - (18 * (shown % columns)), 12 + (slotOffset * (shown / columns)));
            addSlotToContainer(slot);
            shown++;
        }

        // Inventory slots
        for (i = 0; i < 3; ++i) {
            for (j = 0; j < 9; ++j) {
                this.addSlotToContainer(new Slot(playerInv, j + (i + 1) * 9, slotStartY + j * slotOffset, 84 + i * 18));
            }
        }

        // Hotbar slots
        for (i = 0; i < 9; ++i) {
            this.addSlotToContainer(new Slot(playerInv, i, slotStartY + i * slotOffset, 142));
        }

        if (!useOldGuiRendering) {
            this.onCraftMatrixChanged(this.craftMatrix);
            this.scrollTo(0);
        }
    }

    private static boolean isSlotVisible(String slotType) {
        return BaublesConfig.showUnusedSlots || !slotType.equals(BaubleExpandedSlots.unknownType);
    }

    private static int countVisibleSlots(String[] slotAssignments) {
        int visible = 0;
        for (String slotType : slotAssignments) {
            if (isSlotVisible(slotType)) visible++;
        }
        return visible;
    }

    @Override
    protected Slot addSlotToContainer(Slot slot) {
        // Count slots as we add them so we can determine what the first Bauble slot index will be
        slotsAdded++;
        return super.addSlotToContainer(slot);
    }

    @Override
    public void onCraftMatrixChanged(IInventory par1IInventory) {
        // Also called for every bauble change, which never affects the recipe.
        if (!useOldGuiRendering && par1IInventory != baubles) {
            this.craftResult.setInventorySlotContents(0, CraftingManager.getInstance().findMatchingRecipe(this.craftMatrix, this.thePlayer.worldObj));
        }
    }

    @Override
    public void onContainerClosed(EntityPlayer player) {
        super.onContainerClosed(player);

        if (baubles != null && baubles.getEventHandler() == this) {
            baubles.setEventHandler(null);
        }

        if (useOldGuiRendering) {
            return;
        }
        for (int i = 0; i < 4; ++i) {
            ItemStack itemstack = this.craftMatrix.getStackInSlotOnClosing(i);

            if (itemstack != null) {
                if (isInventoryLost(player) || !player.inventory.addItemStackToInventory(itemstack)) {
                    player.dropPlayerItemWithRandomChoice(itemstack, false);
                }
            }
        }

        this.craftResult.setInventorySlotContents(0, null);
    }

    /**
     * After death or once disconnected the player's inventory was already dropped or saved, items added to it now
     * would vanish.
     */
    private static boolean isInventoryLost(EntityPlayer player) {
        if (player.getHealth() <= 0 && !player.worldObj.getGameRules().getGameRuleBooleanValue("keepInventory")) {
            return true;
        }
        return player instanceof EntityPlayerMP playerMP && playerMP.playerNetServerHandler != null
            && !playerMP.playerNetServerHandler.netManager.isChannelOpen();
    }

    public int getBaubleSlotCount() {
        return this.baubleSlotCount;
    }

    public SlotBauble getBaubleSlot(int slotIndex) {
        if(slotIndex < 0 || slotIndex >= baubleSlotCount) return null;
        return (SlotBauble) inventorySlots.get(baubleFirstSlotIndex + slotIndex);
    }

    public void scrollTo(float offset) {
        if (!canScroll()) return;
        final int activeBaubleSlots = baubleSlotCount;
        final int columns = getColumns();

        offset = Math.max(0, Math.min(1, offset));

        int shownRows = 8;
        int totalRows = (activeBaubleSlots + columns - 1) / columns;
        int slotRowOffset = (int) (offset * (totalRows - shownRows) + 0.5F);

        if (slotRowOffset < 0) {
            slotRowOffset = 0;
        }

        for (int i = 0; i < activeBaubleSlots; i++) {
            Slot slot = (Slot) this.inventorySlots.get(baubleFirstSlotIndex + i);
            int row = i / columns;
            int scrolledRow = row - slotRowOffset;
            slot.yDisplayPosition = 12 + scrolledRow * 18;
            if (slot.yDisplayPosition < 12 || slot.yDisplayPosition > 8 * 18) {
                slot.yDisplayPosition = -2000;
            }
        }
    }

    public int getColumns() {
        int activeBaubleSlots = baubleSlotCount;
        for (int cols = 1; cols < maxColumns; cols++) {
            if ((activeBaubleSlots + cols - 1) / cols <= 8) {
                return cols;
            }
        }
        return maxColumns;
    }

    public boolean canScroll() {
        return baubleSlotCount > maxColumns * 8L && !useOldGuiRendering;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return true;
    }

    /**
     * Called when a player shift-clicks on a slot. You must override this, or you will crash when someone does that.
     */
    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int slotIndex) {
        ItemStack returnStack = null;
        Slot slot = (Slot) inventorySlots.get(slotIndex);
        int craftingActive = 5;
        if (useOldGuiRendering) {
            craftingActive = 0;
        }

        if (slot == null || !slot.getHasStack()) {
            return returnStack;
        }
        ItemStack originalStack = slot.getStack();
        returnStack = originalStack.copy();
        Item item = returnStack.getItem();

        final int baubleStart = 4 + craftingActive;
        final int baubleEnd   = baubleStart + baubleSlotCount;
        final int invEnd      = baubleEnd + 27;
        final int hotbarEnd   = invEnd + 9;

        if (!useOldGuiRendering && slotIndex == 0) {
            if (!mergeItemStack(originalStack, baubleEnd, hotbarEnd, true)) {
                return null;
            }
            slot.onSlotChange(originalStack, returnStack);
        } else if (!useOldGuiRendering && slotIndex < 5) {
            if (!mergeItemStack(originalStack, baubleEnd, hotbarEnd, false)) {
                return null;
            }
        } else if (slotIndex >= baubleStart && slotIndex < baubleEnd) {
            if (!hasRoomFor(originalStack, baubleEnd, hotbarEnd)) {
                return null;
            }
            // Unequip before moving, so that changes made by onUnequipped end up on the moved stack.
            slot.putStack(null);
            mergeItemStack(originalStack, baubleEnd, hotbarEnd, false);
            if (originalStack.stackSize > 0) {
                slot.putStack(originalStack);
            }
            slot.onPickupFromSlot(player, originalStack);
            return returnStack;
        } else if (item instanceof ItemArmor armor
                && !((Slot) inventorySlots.get(craftingActive + armor.armorType)).getHasStack()) {
            int armorSlot = craftingActive + armor.armorType;
            if (!mergeItemStack(originalStack, armorSlot, armorSlot + 1, false)) {
                returnStack = null;
            }
        } else if (item instanceof IBauble && equipIntoBaubleSlots(originalStack, baubleStart, baubleEnd)) {
            if (originalStack.stackSize > 0) {
                // Returning the stack would make slotClick retry and move the remainder to the hotbar.
                returnStack = null;
            }
        } else if (slotIndex >= baubleEnd && slotIndex < invEnd) {
            if (!mergeItemStack(originalStack, invEnd, hotbarEnd, false)) {
                returnStack = null;
            }
        } else if (slotIndex >= invEnd && slotIndex < hotbarEnd) {
            if (!mergeItemStack(originalStack, baubleEnd, invEnd, false)) {
                returnStack = null;
            }
        } else if (!mergeItemStack(originalStack, baubleEnd, hotbarEnd, false)) {
            returnStack = null;
        }

        if (originalStack.stackSize <= 0) {
            slot.putStack(null);
        } else {
            slot.onSlotChanged();
        }

        if (returnStack != null && originalStack.stackSize == returnStack.stackSize) {
            returnStack = null;
        }

        slot.onPickupFromSlot(player, originalStack);

        return returnStack;
    }

    /**
     * The vanilla check keeps double-click collecting away from the crafting result, which would take the result and
     * lose whatever does not fit in the held stack.
     */
    @Override
    public boolean func_94530_a(ItemStack stack, Slot slot) {
        return slot.inventory != this.craftResult && super.func_94530_a(stack, slot);
    }

    @Override
    public ItemStack slotClick(int slotId, int clickedButton, int mode, EntityPlayer player) {
        if (mode == 2 && clickedButton >= 0 && clickedButton < 9 && slotId >= 0 && slotId < inventorySlots.size()
            && inventorySlots.get(slotId) instanceof SlotBauble baubleSlot) {
            swapWithHotbar(baubleSlot, clickedButton, player);
            return null;
        }
        return super.slotClick(slotId, clickedButton, mode, player);
    }

    /**
     * Vanilla copies the stack before taking it, which loses changes made by onUnequipped, and ignores the slot limit.
     */
    private void swapWithHotbar(SlotBauble slot, int hotbarIndex, EntityPlayer player) {
        final InventoryPlayer inventory = player.inventory;
        final ItemStack worn = slot.getStack();
        final ItemStack held = inventory.getStackInSlot(hotbarIndex);

        if (worn == null) {
            if (held != null && slot.isItemValid(held)) {
                ItemStack equipped = held.splitStack(Math.min(held.stackSize, slot.getSlotStackLimit()));
                inventory.setInventorySlotContents(hotbarIndex, held.stackSize > 0 ? held : null);
                slot.putStack(equipped);
            }
            return;
        }
        if (!slot.canTakeStack(player)) {
            return;
        }

        final boolean equipHeld = held != null && held.stackSize <= slot.getSlotStackLimit() && slot.isItemValid(held);
        if (held != null && !equipHeld) {
            int emptyIndex = inventory.getFirstEmptyStack();
            if (emptyIndex < 0) {
                return;
            }
            inventory.setInventorySlotContents(emptyIndex, held);
        }
        ItemStack taken = slot.decrStackSize(worn.stackSize);
        inventory.setInventorySlotContents(hotbarIndex, taken);
        if (equipHeld) {
            slot.putStack(held);
        }
        slot.onPickupFromSlot(player, taken);
    }

    @Override
    public void putStacksInSlots(ItemStack[] stacks) {
        // This only mirrors the server's state, nothing is equipped or unequipped.
        baubles.blockEvents = true;
        try {
            // The server can have more slots when the slot configs do not match.
            for (int i = 0; i < stacks.length && i < inventorySlots.size(); i++) {
                getSlot(i).putStack(stacks[i]);
            }
        } finally {
            baubles.blockEvents = false;
        }
    }

    /**
     * @return If anything was equipped, sourceStack then holds what is left.
     */
    private boolean equipIntoBaubleSlots(ItemStack sourceStack, int baubleStart, int baubleEnd) {
        final int initialSize = sourceStack.stackSize;
        final String[] types = BaubleTypeHelper.getTypes(sourceStack);
        // Priority 2: direct slot matches (or universal items)
        // Priority 1: override matches (e.g. amulet/ring/belt into universal)
        for (int priority = 2; priority > 0; priority--) {
            // Fill up slots that already hold this item before using empty ones.
            equipIntoBaubleSlots(sourceStack, baubleStart, baubleEnd, types, priority, true);
            equipIntoBaubleSlots(sourceStack, baubleStart, baubleEnd, types, priority, false);
        }
        return sourceStack.stackSize != initialSize;
    }

    private void equipIntoBaubleSlots(ItemStack sourceStack, int baubleStart, int baubleEnd, String[] types, int priority, boolean occupied) {
        for (int index = baubleStart; index < baubleEnd && sourceStack.stackSize > 0; index++) {
            SlotBauble slot = (SlotBauble) inventorySlots.get(index);
            ItemStack worn = slot.getStack();
            if ((worn != null) != occupied || getBestMatchPriority(types, slot.getSlotType()) != priority || !slot.isItemValid(sourceStack)) {
                continue;
            }
            int limit = Math.min(slot.getSlotStackLimit(), sourceStack.getMaxStackSize());
            if (worn == null) {
                slot.putStack(sourceStack.splitStack(Math.min(limit, sourceStack.stackSize)));
            } else if (canStack(sourceStack, worn) && worn.stackSize < limit) {
                int moved = Math.min(limit - worn.stackSize, sourceStack.stackSize);
                sourceStack.stackSize -= moved;
                worn.stackSize += moved;
                slot.onSlotChanged();
            }
        }
    }

    private static boolean canStack(ItemStack first, ItemStack second) {
        return first.isStackable() && first.isItemEqual(second) && ItemStack.areItemStackTagsEqual(first, second);
    }

    private boolean hasRoomFor(ItemStack stack, int startIndex, int endIndex) {
        for (int index = startIndex; index < endIndex; index++) {
            ItemStack present = ((Slot) inventorySlots.get(index)).getStack();
            if (present == null || canStack(stack, present) && present.stackSize < present.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    private int getBestMatchPriority(String[] itemTypes, String slotType) {
        int best = 0;
        for (String type : itemTypes) {
            if (type == null) {
                continue;
            }
            if (type.equals(BaubleExpandedSlots.universalType) || type.equals(slotType)) {
                return 2;
            }
            if (BaublesConfig.canTypeFitSlot(type, slotType)) {
                best = 1;
            }
        }
        return best;
    }
}

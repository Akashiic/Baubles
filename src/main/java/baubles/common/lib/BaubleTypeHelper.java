package baubles.common.lib;

import baubles.api.IBauble;
import baubles.api.expanded.BaubleExpandedSlots;
import baubles.api.expanded.IBaubleExpanded;
import baubles.common.BaublesConfig;
import net.minecraft.item.ItemStack;

/**
 * Single place that decides which slot types an item has, for both legacy and expanded baubles.
 */
public final class BaubleTypeHelper {

    private static final String[] NO_TYPES = new String[0];

    private BaubleTypeHelper() {}

    /**
     * @return The slot types of the stack, empty if it is not a bauble or reports no types. Never null.
     */
    public static String[] getTypes(ItemStack stack) {
        if (stack == null) {
            return NO_TYPES;
        }
        if (stack.getItem() instanceof IBaubleExpanded bauble) {
            String[] types = bauble.getBaubleTypes(stack);
            return types == null ? NO_TYPES : types;
        }
        if (stack.getItem() instanceof IBauble bauble) {
            return new String[] {BaubleExpandedSlots.getTypeFromBaubleType(bauble.getBaubleType(stack))};
        }
        return NO_TYPES;
    }

    /**
     * Only compares types, {@link IBauble#canEquip} is not checked.
     */
    public static boolean fitsSlotType(ItemStack stack, String slotType) {
        for (String type : getTypes(stack)) {
            if (BaublesConfig.canTypeFitSlot(type, slotType)) {
                return true;
            }
        }
        return false;
    }

}

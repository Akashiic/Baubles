package baubles.client;

import codechicken.nei.api.API;
import net.minecraft.item.ItemStack;

/**
 * Only load this class when NotEnoughItems is present.
 */
final class NEICompat {

    private NEICompat() {}

    static void hideItem(ItemStack stack) {
        // The ItemStack overload exists in every NEI version, the String one only in the GTNH fork.
        API.hideItem(stack);
    }

}

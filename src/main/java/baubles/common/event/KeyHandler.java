package baubles.common.event;

import org.lwjgl.input.Keyboard;

import baubles.common.network.PacketHandler;
import baubles.common.network.PacketOpenBaublesInventory;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.client.settings.KeyBinding;

public class KeyHandler {

	public KeyBinding key = new KeyBinding("keybind.baublesinventory",
			Keyboard.KEY_NONE, "key.categories.inventory");

	public KeyHandler() {
		 ClientRegistry.registerKeyBinding(key);
	}

	@SubscribeEvent
	public void onKeyEvent(InputEvent.KeyInputEvent event) {
		openIfPressed();
	}

	@SubscribeEvent
	public void onMouseEvent(InputEvent.MouseInputEvent event) {
		openIfPressed();
	}

	private void openIfPressed() {
		if (key.isPressed()) {
			PacketHandler.INSTANCE.sendToServer(new PacketOpenBaublesInventory());
		}
	}
}


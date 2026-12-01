package api.ntm1of90.compat.fluid.nei;

import com.hbm.items.machine.ItemFluidIDMulti;

import codechicken.nei.api.API;
import codechicken.nei.api.IStackStringifyHandler;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

/**
 * Lets NEI, and AE2 / AE2FC filter slots through NEI's StackInfo, read the fluid an identifier is set to.
 * The identifier is deliberately not an IFluidContainerItem: anything that treats it as a container
 * (ME terminal quick transfer, foreign tanks) would pull its fluid out without draining anything.
 * Only load this class when GTNH NEI is present.
 */
public class IdentifierFluidStringifyHandler implements IStackStringifyHandler {

	private static boolean registered = false;

	public static void register() {
		if(registered) return;
		registered = true;
		API.registerStackStringifyHandler(new IdentifierFluidStringifyHandler());
	}

	@Override
	public FluidStack getFluid(ItemStack stack) {
		if(stack == null || !(stack.getItem() instanceof ItemFluidIDMulti)) return null;
		return ItemFluidIDMulti.getForgeFluid(stack);
	}
}

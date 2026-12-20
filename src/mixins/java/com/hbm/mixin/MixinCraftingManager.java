package com.hbm.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.world.World;

/**
 * Electronics rework: OpenComputers parts crafted on a crafting table take the quality of their worst chip/part
 * (visible in the result slot already), and damaged parts are refused for tier 3 / APU / server recipes.
 */
@Mixin(CraftingManager.class)
public abstract class MixinCraftingManager {

	@Inject(method = "findMatchingRecipe", at = @At("RETURN"), cancellable = true)
	private void ntnh$chipQuality(InventoryCrafting inv, World world, CallbackInfoReturnable<ItemStack> cir) {
		ItemStack result = cir.getReturnValue();
		if(result == null) return;
		ItemStack adjusted = OCQuality.adjustCraftingResult(result, inv);
		if(adjusted != result) cir.setReturnValue(adjusted);
	}
}

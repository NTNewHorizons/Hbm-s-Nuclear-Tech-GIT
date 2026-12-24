package com.hbm.mixin.late.projectred;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.hbm.handler.oc.OCQuality;

import net.minecraft.inventory.InventoryCraftResult;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;

/** The project bench asks the recipe itself for the result, so the chip quality rule is applied here. */
@Pseudo
@Mixin(targets = "mrtjp.projectred.expansion.TileProjectBench", remap = false)
public abstract class MixinPRProjectBench {

	@Shadow public abstract InventoryCrafting invCrafting();
	@Shadow public abstract InventoryCraftResult invResult();

	@Inject(method = "updateRecipe()V", at = @At("RETURN"), require = 0)
	private void ntnh$quality(CallbackInfo ci) {
		ItemStack result = invResult().getStackInSlot(0);
		ItemStack adjusted = OCQuality.adjustCraftingResult(result, invCrafting());
		if(adjusted != result) invResult().setInventorySlotContents(0, adjusted);
	}
}

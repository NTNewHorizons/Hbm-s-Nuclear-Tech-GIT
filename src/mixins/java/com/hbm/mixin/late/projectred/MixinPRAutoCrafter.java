package com.hbm.mixin.late.projectred;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.hbm.handler.oc.OCQuality;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;

/** The auto crafting bench asks the recipe itself for the result: it does not run plans whose result needs a quality. */
@Pseudo
@Mixin(targets = "mrtjp.projectred.expansion.TileAutoCrafter", remap = false)
public abstract class MixinPRAutoCrafter {

	@Shadow public abstract IRecipe currentRecipe();
	@Shadow public abstract void currentRecipe_$eq(IRecipe recipe);
	@Shadow public abstract InventoryCrafting mrtjp$projectred$expansion$TileAutoCrafter$$invCrafting();

	@Inject(method = "refreshRecipe()V", at = @At("RETURN"), require = 0)
	private void ntnh$quality(CallbackInfo ci) {
		if(currentRecipe() == null) return;
		InventoryCrafting inv = mrtjp$projectred$expansion$TileAutoCrafter$$invCrafting();
		ItemStack result = currentRecipe().getCraftingResult(inv);
		if(OCQuality.adjustCraftingResult(result, inv) != result) currentRecipe_$eq(null);
	}
}

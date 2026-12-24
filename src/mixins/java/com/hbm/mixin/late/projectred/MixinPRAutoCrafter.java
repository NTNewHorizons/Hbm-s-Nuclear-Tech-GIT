package com.hbm.mixin.late.projectred;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.hbm.config.ElectronicsConfig;
import com.hbm.handler.oc.OCQuality;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;

/**
 * The auto crafting bench asks the recipe itself for the result and cannot handle a recipe without one: plans with a
 * damaged part where it does not fit do not run, and neither do plans of recipes that ignore the quality.
 */
@Pseudo
@Mixin(targets = "mrtjp.projectred.expansion.TileAutoCrafter", remap = false)
public abstract class MixinPRAutoCrafter {

	@Shadow public abstract IRecipe currentRecipe();
	@Shadow public abstract void currentRecipe_$eq(IRecipe recipe);
	@Shadow public abstract InventoryCrafting mrtjp$projectred$expansion$TileAutoCrafter$$invCrafting();

	@Inject(method = "refreshRecipe()V", at = @At(value = "INVOKE", target = "Lmrtjp/core/item/ItemKeyStack$;getOrNull(Lnet/minecraft/item/ItemStack;)Lmrtjp/core/item/ItemKeyStack;"), cancellable = true, require = 0)
	private void ntnh$quality(CallbackInfo ci) {
		InventoryCrafting inv = mrtjp$projectred$expansion$TileAutoCrafter$$invCrafting();
		ItemStack result = currentRecipe().getCraftingResult(inv);
		if(result != null && OCQuality.adjustCraftingResult(result, inv) == result) return;
		currentRecipe_$eq(null);
		ci.cancel();
	}

	/** With ore dictionary matching it would use up parts of any quality */
	@ModifyArg(method = "refreshRecipe()V", at = @At(value = "INVOKE", target = "Lmrtjp/core/item/ItemEquality;matchOre_$eq(Z)V"), require = 0)
	private boolean ntnh$exactParts(boolean matchOre) {
		if(!ElectronicsConfig.ocChipQuality) return matchOre;
		InventoryCrafting inv = mrtjp$projectred$expansion$TileAutoCrafter$$invCrafting();
		for(int i = 0; i < inv.getSizeInventory(); i++) if(OCQuality.tier(inv.getStackInSlot(i)) >= 0) return false;
		return matchOre;
	}
}

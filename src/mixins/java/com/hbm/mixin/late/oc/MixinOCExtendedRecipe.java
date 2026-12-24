package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;

/** OC's own recipes follow the chip quality rule in every machine that asks the recipe for its result. */
@Pseudo
@Mixin(targets = "li.cil.oc.common.recipe.ExtendedRecipe$", remap = false)
public abstract class MixinOCExtendedRecipe {

	@Inject(method = "addNBTToResult(Lnet/minecraft/item/crafting/IRecipe;Lnet/minecraft/item/ItemStack;Lnet/minecraft/inventory/InventoryCrafting;)Lnet/minecraft/item/ItemStack;", at = @At("RETURN"), cancellable = true, require = 0)
	private void ntnh$quality(IRecipe recipe, ItemStack stack, InventoryCrafting inv, CallbackInfoReturnable<ItemStack> cir) {
		ItemStack result = cir.getReturnValue();
		ItemStack adjusted = OCQuality.adjustCraftingResult(result, inv);
		if(adjusted != result) cir.setReturnValue(adjusted);
	}
}

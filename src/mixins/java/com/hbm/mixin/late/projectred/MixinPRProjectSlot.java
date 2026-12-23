package com.hbm.mixin.late.projectred;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;
import com.hbm.util.ChipQuality;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;

/** The project bench takes ingredients from its storage without looking at their tags: OC parts need the same quality. */
@Pseudo
@Mixin(targets = "mrtjp.projectred.expansion.SlotProjectCrafting", remap = false)
public abstract class MixinPRProjectSlot {

	@Inject(method = "ingredientMatch(Lnet/minecraft/item/crafting/IRecipe;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z", at = @At("RETURN"), cancellable = true, require = 0)
	private void ntnh$sameQuality(IRecipe recipe, ItemStack wanted, ItemStack found, CallbackInfoReturnable<Boolean> cir) {
		if(cir.getReturnValue() && OCQuality.isOC(found) && ChipQuality.of(wanted) != ChipQuality.of(found)) cir.setReturnValue(false);
	}
}

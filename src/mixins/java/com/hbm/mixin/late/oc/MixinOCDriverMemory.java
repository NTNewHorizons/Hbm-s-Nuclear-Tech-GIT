package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import net.minecraft.item.ItemStack;

/** RAM size scales with the quality of its chips. */
@Pseudo
@Mixin(targets = "li.cil.oc.integration.opencomputers.DriverMemory$", remap = false)
public abstract class MixinOCDriverMemory {

	@Inject(method = "amount(Lnet/minecraft/item/ItemStack;)D", at = @At("RETURN"), cancellable = true, require = 0)
	private void ntnh$qualityAmount(ItemStack stack, CallbackInfoReturnable<Double> cir) {
		double factor = OCQuality.factor(stack);
		if(factor != 1D) cir.setReturnValue(cir.getReturnValue() * factor);
	}
}

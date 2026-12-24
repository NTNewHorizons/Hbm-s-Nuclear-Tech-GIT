package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import net.minecraft.item.ItemStack;

/** CPU and APU call budget scales with the quality of their chips (also covers DriverAPU, which extends DriverCPU). */
@Pseudo
@Mixin(targets = "li.cil.oc.integration.opencomputers.DriverCPU", remap = false)
public abstract class MixinOCDriverCPU {

	@Inject(method = "getCallBudget(Lnet/minecraft/item/ItemStack;)D", at = @At("RETURN"), cancellable = true, require = 0)
	private void ntnh$qualityBudget(ItemStack stack, CallbackInfoReturnable<Double> cir) {
		double factor = OCQuality.factor(stack);
		if(factor != 1D) cir.setReturnValue(cir.getReturnValue() * factor);
	}
}

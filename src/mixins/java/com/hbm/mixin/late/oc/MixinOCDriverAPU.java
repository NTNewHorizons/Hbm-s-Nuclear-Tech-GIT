package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.IComputeAware;
import com.hbm.handler.oc.OCQuality;

import li.cil.oc.api.network.EnvironmentHost;
import net.minecraft.item.ItemStack;

/** Hands the chip quality of the APU item to its graphics part (the CPU part is handled by MixinOCDriverCPU through DriverCPU). */
@Pseudo
@Mixin(targets = "li.cil.oc.integration.opencomputers.DriverAPU$", remap = false)
public abstract class MixinOCDriverAPU {

	@Inject(method = "createEnvironment(Lnet/minecraft/item/ItemStack;Lli/cil/oc/api/network/EnvironmentHost;)Lli/cil/oc/api/network/ManagedEnvironment;", at = @At("RETURN"), require = 0)
	private void ntnh$applyQuality(ItemStack stack, EnvironmentHost host, CallbackInfoReturnable<Object> cir) {
		Object env = cir.getReturnValue();
		if(env instanceof IComputeAware) ((IComputeAware) env).ntnh$setQuality(OCQuality.factor(stack));
	}
}

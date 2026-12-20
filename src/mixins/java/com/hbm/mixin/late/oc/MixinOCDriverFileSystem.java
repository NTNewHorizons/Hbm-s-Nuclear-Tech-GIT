package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import li.cil.oc.api.network.EnvironmentHost;
import net.minecraft.item.ItemStack;

/** Hard drive speed (read/write cost) scales with the quality of its chips. */
@Pseudo
@Mixin(targets = "li.cil.oc.integration.opencomputers.DriverFileSystem$", remap = false)
public abstract class MixinOCDriverFileSystem {

	private static final String TARGET = "createEnvironment(Lnet/minecraft/item/ItemStack;IILli/cil/oc/api/network/EnvironmentHost;I)Lli/cil/oc/api/network/ManagedEnvironment;";
	private static final ThreadLocal<ItemStack> ntnh$stack = new ThreadLocal<>();

	@Inject(method = TARGET, at = @At("HEAD"), require = 0)
	private void ntnh$captureStack(ItemStack stack, int capacity, int platterCount, EnvironmentHost host, int speed, CallbackInfoReturnable<Object> cir) {
		ntnh$stack.set(stack);
	}

	@ModifyVariable(method = TARGET, at = @At("HEAD"), ordinal = 2, argsOnly = true, require = 0)
	private int ntnh$qualitySpeed(int speed) {
		ItemStack stack = ntnh$stack.get();
		ntnh$stack.remove();
		double factor = OCQuality.factor(stack);
		if(factor == 1D) return speed;
		return Math.max(1, (int) Math.round(speed * factor));
	}
}

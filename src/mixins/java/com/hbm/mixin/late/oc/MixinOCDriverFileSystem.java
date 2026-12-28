package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hbm.handler.oc.OCQuality;

import li.cil.oc.api.network.EnvironmentHost;
import li.cil.oc.api.network.ManagedEnvironment;
import net.minecraft.item.ItemStack;

/**
 * Hard drive speed (read/write cost) scales with the quality of its chips. One injection: when the quality changes
 * the speed, the method is called again with the new speed and its result is used.
 * <p>
 * The speed is a whole step (hdd tier + 2, OC's cost tables go up to 5), so any quality moves it by at least one
 * step: better parts round up, worse parts round down, and it never leaves the table.
 */
@Pseudo
@Mixin(targets = "li.cil.oc.integration.opencomputers.DriverFileSystem$", remap = false)
public abstract class MixinOCDriverFileSystem {

	@Unique private static final String ntnh$TARGET = "createEnvironment(Lnet/minecraft/item/ItemStack;IILli/cil/oc/api/network/EnvironmentHost;I)Lli/cil/oc/api/network/ManagedEnvironment;";
	@Unique private static final int ntnh$MAX_SPEED = 5;
	@Unique private static final ThreadLocal<Boolean> ntnh$inside = new ThreadLocal<>();

	@Shadow
	private ManagedEnvironment createEnvironment(ItemStack stack, int capacity, int platterCount, EnvironmentHost host, int speed) {
		throw new AbstractMethodError();
	}

	@Inject(method = ntnh$TARGET, at = @At("HEAD"), cancellable = true, require = 0)
	private void ntnh$qualitySpeed(ItemStack stack, int capacity, int platterCount, EnvironmentHost host, int speed, CallbackInfoReturnable<ManagedEnvironment> cir) {
		if(Boolean.TRUE.equals(ntnh$inside.get())) return;
		double factor = OCQuality.factor(stack);
		if(factor == 1D) return;
		double scaled = speed * factor;
		int newSpeed = Math.max(1, Math.min(ntnh$MAX_SPEED, (int) (factor > 1D ? Math.ceil(scaled) : Math.floor(scaled))));
		if(newSpeed == speed) return;
		ntnh$inside.set(Boolean.TRUE);
		try {
			cir.setReturnValue(createEnvironment(stack, capacity, platterCount, host, newSpeed));
		} finally {
			ntnh$inside.remove();
		}
	}
}

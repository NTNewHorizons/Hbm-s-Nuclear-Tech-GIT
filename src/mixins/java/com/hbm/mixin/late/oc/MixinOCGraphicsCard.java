package com.hbm.mixin.late.oc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.hbm.handler.oc.IComputeAware;

/** Graphics cards (and the graphics part of APUs) draw faster or slower with the chip quality of the card. */
@Pseudo
@Mixin(targets = "li.cil.oc.server.component.GraphicsCard", remap = false)
public abstract class MixinOCGraphicsCard implements IComputeAware {

	@Unique private double ntnh$quality = 1D;

	@Override public void ntnh$setQuality(double factor) { this.ntnh$quality = factor; }
	@Override public double ntnh$getQuality() { return this.ntnh$quality; }

	/** Drawing limits: the call budget cost of set/fill/copy scales down with the card's chip quality */
	@ModifyVariable(method = "li$cil$oc$server$component$GraphicsCard$$resolveInvokeCosts(ILli/cil/oc/api/machine/Context;DID)Z", at = @At("HEAD"), ordinal = 0, argsOnly = true, require = 0)
	private double ntnh$drawCost(double budgetCost) {
		return ntnh$quality > 0D ? budgetCost / ntnh$quality : budgetCost;
	}
}

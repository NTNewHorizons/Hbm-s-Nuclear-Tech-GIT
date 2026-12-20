package com.hbm.mixin.late.oc;

import java.util.List;
import java.util.Random;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.hbm.handler.oc.OCQuality;
import com.hbm.util.ChipQuality;
import com.hbm.util.ContaminationUtil;

import li.cil.oc.api.machine.MachineHost;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

/**
 * Machine-wide effects of chip quality:
 * <ul>
 * <li>overclocked parts raise the computer's energy use (+50% of the base cost each);</li>
 * <li>cursed (digamma) parts make the call budget fluctuate between 40% and 140% every few seconds, now and then
 * crash the machine with "memory corrupted", and give off a little digamma radiation while it runs.</li>
 * </ul>
 */
@Pseudo
@Mixin(targets = "li.cil.oc.server.machine.Machine", remap = false)
public abstract class MixinOCMachine {

	@Shadow public abstract MachineHost host();
	@Shadow public abstract boolean crash(String message);
	@Shadow public abstract void setCostPerTick(double value);
	@Shadow public abstract double getCostPerTick();
	@Shadow private double maxCallBudget;
	@Shadow public abstract boolean isRunning();

	@Unique private static final Random ntnh$rand = new Random();
	@Unique private static final int ntnh$FLUCTUATION_INTERVAL = 60;
	/** Average ticks between "memory corrupted" crashes: about 20 minutes */
	@Unique private static final int ntnh$CRASH_ODDS = 24_000;

	@Unique private double ntnh$powerMult = 1D;
	@Unique private int ntnh$cursedParts;
	@Unique private double ntnh$budgetBase = -1D;
	@Unique private long ntnh$ticks;

	@Inject(method = "onHostChanged()V", at = @At("RETURN"), require = 0)
	private void ntnh$scanParts(CallbackInfo ci) {
		int overclocked = 0;
		int cursed = 0;
		MachineHost host = host();
		if(host != null && host.internalComponents() != null) {
			for(ItemStack stack : host.internalComponents()) {
				if(stack == null) continue;
				if(ChipQuality.isOverclocked(stack)) overclocked++;
				if(OCQuality.isCursed(stack)) cursed++;
			}
		}

		double mult = 1D + OCQuality.OVERCLOCK_POWER * overclocked;
		if(mult != ntnh$powerMult) {
			double base = getCostPerTick() / ntnh$powerMult;
			setCostPerTick(base * mult);
			ntnh$powerMult = mult;
		}

		ntnh$cursedParts = cursed;
		ntnh$budgetBase = cursed > 0 ? this.maxCallBudget : -1D;
	}

	@Inject(method = "update()V", at = @At("HEAD"), require = 0)
	private void ntnh$cursedTick(CallbackInfo ci) {
		if(ntnh$cursedParts <= 0 || ntnh$budgetBase < 0) return;
		MachineHost host = host();
		if(host == null || host.world() == null || host.world().isRemote || !isRunning()) return;
		ntnh$ticks++;

		// fluctuating call budget, 40% - 140% of the nominal value (the drivers already report 90% for cursed parts)
		if(ntnh$ticks % ntnh$FLUCTUATION_INTERVAL == 0) {
			this.maxCallBudget = ntnh$budgetBase * (0.4D + ntnh$rand.nextDouble()) / ChipQuality.CURSED.performance;
		}

		// "memory corrupted", more cursed parts crash more often
		if(ntnh$rand.nextInt(ntnh$CRASH_ODDS) < ntnh$cursedParts) {
			crash("memory corrupted");
			return;
		}

		// a little digamma for everyone standing close to the machine
		if(ntnh$ticks % 20 == 0) {
			World world = host.world();
			double x = host.xPosition(), y = host.yPosition(), z = host.zPosition();
			List<EntityLivingBase> list = world.getEntitiesWithinAABB(EntityLivingBase.class, AxisAlignedBB.getBoundingBox(x - 4, y - 4, z - 4, x + 4, y + 4, z + 4));
			for(EntityLivingBase entity : list) ContaminationUtil.applyDigammaData(entity, 0.002F * ntnh$cursedParts);
		}
	}
}

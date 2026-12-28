package com.hbm.entity.mob;

import net.minecraft.entity.EntityAgeable;
import net.minecraft.world.World;

/**
 * HONK
 */
public class EntityHonkos extends EntityQuackos {

	/**
	 * HONK
	 */
	public EntityHonkos(World world) {
		super(world);
		// only up to the back, that's where the rider sits
		this.setSize(0.5F * 25, 0.856F * 25);
		this.ignoreFrustumCheck = true;
	}

	/**
	 * HONK
	 */
	@Override
	public boolean isGoose() {
		return true;
	}

	/**
	 * HONK
	 */
	@Override
	protected String getLivingSound() {
		return "hbm:entity.megahonk";
	}

	/**
	 * HONK
	 */
	@Override
	protected String getHurtSound() {
		return "hbm:entity.megahonk";
	}

	/**
	 * HONK
	 */
	@Override
	protected String getDeathSound() {
		return "hbm:entity.megahonk";
	}

	/**
	 * HONK
	 */
	@Override
	public EntityHonkos createChild(EntityAgeable entity) {
		return new EntityHonkos(this.worldObj);
	}

	/**
	 * honk
	 */
	@Override
	protected EntityDuck createSmallForm() {
		return new EntityGoose(this.worldObj);
	}
}

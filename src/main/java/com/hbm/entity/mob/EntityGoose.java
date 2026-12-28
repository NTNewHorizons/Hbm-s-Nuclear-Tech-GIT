package com.hbm.entity.mob;

import net.minecraft.entity.EntityAgeable;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** A duck, but worse. Very rare, which is why there is no breeding them. */
public class EntityGoose extends EntityDuck {

	public EntityGoose(World world) {
		super(world);
		this.setSize(0.5F, 1.25F);
	}

	@Override
	public boolean isGoose() {
		return true;
	}

	@Override
	protected String getLivingSound() {
		return "hbm:entity.honk";
	}

	@Override
	protected String getHurtSound() {
		return "hbm:entity.honk";
	}

	@Override
	protected String getDeathSound() {
		return "hbm:entity.honk";
	}

	@Override
	public boolean isBreedingItem(ItemStack stack) {
		return false;
	}

	@Override
	public EntityGoose createChild(EntityAgeable entity) {
		return new EntityGoose(this.worldObj);
	}
}

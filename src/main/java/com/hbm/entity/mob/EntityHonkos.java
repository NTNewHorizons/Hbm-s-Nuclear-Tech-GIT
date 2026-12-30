package com.hbm.entity.mob;

import com.hbm.items.ModItems;
import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;

import net.minecraft.entity.EntityAgeable;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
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
	 * HONK
	 */
	@Override
	protected boolean acceptOffering(EntityPlayer player, ItemStack held) {
		return false;
	}

	/** Already sits high enough without any clothes on */
	@Override
	protected float getSeatOffset() {
		// the goose version is a lot thicker
		if(this.getOutfit() == DuckOutfit.ROYAL_CAPE) return 2.55F;
		return super.getSeatOffset() - 0.2F;
	}

	/** The golden eggs are a duck thing, geese deal in solid gold */
	@Override
	public EntityItem dropItem(Item item, int amount) {
		return super.dropItem(item == ModItems.spawn_duck ? Item.getItemFromBlock(Blocks.gold_block) : item, amount);
	}

	/**
	 * honk
	 */
	@Override
	protected EntityDuck createSmallForm() {
		return new EntityGoose(this.worldObj);
	}
}

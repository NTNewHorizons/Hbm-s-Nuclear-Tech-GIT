package com.hbm.entity.mob;

import com.hbm.config.GeneralConfig;
import com.hbm.handler.GooseRiteHandler;
import com.hbm.handler.threading.PacketThreading;
import com.hbm.items.ModItems;
import com.hbm.items.special.ItemClayTablet;
import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;
import com.hbm.packet.toclient.AuxParticlePacketNT;

import api.hbm.entity.IRadiationImmune;
import cpw.mods.fml.common.network.NetworkRegistry.TargetPoint;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.entity.EntityAgeable;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.IBossDisplayData;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/**
 * BOW
 */
public class EntityQuackos extends EntityDuck implements IBossDisplayData, IRadiationImmune {

	/**
	 * BOW
	 */
	public EntityQuackos(World world) {
		super(world);
		this.setSize(0.3F * 25, 0.7F * 25);
	}

	/**
	 * BOW
	 */
	protected String getLivingSound() {
		return "hbm:entity.megaquacc";
	}

	/**
	 * BOW
	 */
	protected String getHurtSound() {
		return "hbm:entity.megaquacc";
	}

	/**
	 * BOW
	 */
	protected String getDeathSound() {
		return "hbm:entity.megaquacc";
	}

	/**
	 * BOW
	 */
	public EntityQuackos createChild(EntityAgeable entity) {
		return new EntityQuackos(this.worldObj);
	}

	/**
	 * BOW
	 */
	public boolean isEntityInvulnerable() {
		return true;
	}

	/** What the duck was called before it turned, the elder ones go by their own name */
	private String formerName = "";

	@Override
	public void copyIdentity(EntityDuck duck) {
		super.copyIdentity(duck);
		this.formerName = duck.getCustomNameTag();
		this.setCustomNameTag("");
	}

	@Override
	public void writeEntityToNBT(NBTTagCompound nbt) {
		super.writeEntityToNBT(nbt);
		if(!formerName.isEmpty()) nbt.setString("duckFormerName", formerName);
	}

	@Override
	public void readEntityFromNBT(NBTTagCompound nbt) {
		super.readEntityFromNBT(nbt);
		this.formerName = nbt.getString("duckFormerName");
	}

	private int killCounter = 0;

	/**
	 * pluck
	 */
	public void setDead() {
		if(worldObj.isRemote) {
			super.setDead();
		} else if(GeneralConfig.enableSacrilege) {
			// if killed once per tick for a second OR if killed sequentially 10 times
			// this is so that if the software absolutely must kill the bastard, it eventually will get culled
			// sorry, invincibility is a burden on server operators
			killCounter += 2;
			if(killCounter > 20) {
				super.setDead();
			}
		}
	} //prank'd

	/**
	 * BOW
	 */
	public void setHealth(float f) {
		super.setHealth(this.getMaxHealth());
	} //prank'd

	/**
	 * BOW
	 */
	public boolean interact(EntityPlayer player) {

		if(this.acceptOffering(player, player.getHeldItem())) return true;

		if(super.interact(player)) {
			return true;

		} else {

			if(!this.worldObj.isRemote && (this.riddenByEntity == null || this.riddenByEntity == player)) {
				player.mountEntity(this);
				return true;
			}

			return false;
		}
	}

	/**
	 * BOW
	 */
	public void despawn() {

		if(!worldObj.isRemote) {
			for(int i = 0; i < 150; i++) {
				NBTTagCompound data = new NBTTagCompound();
				data.setString("type", "bf");
				PacketThreading.createAllAroundThreadedPacket(new AuxParticlePacketNT(data,
						posX + rand.nextDouble() * 20 - 10,
						posY + rand.nextDouble() * 25,
						posZ + rand.nextDouble() * 20 - 10),
						new TargetPoint(dimension, posX, posY, posZ, 150));
			}

			dropItem(ModItems.spawn_duck, 3);

			// wild ones are gone for good
			if(this.ownerName.isEmpty()) this.setCustomNameTag("");
			// if this used to be someone's duck then they get it back
			if(!this.ownerName.isEmpty() || this.hasCustomNameTag()) {
				EntityDuck duck = this.createSmallForm();
				duck.setLocationAndAngles(posX, posY, posZ, rotationYaw, 0.0F);
				duck.copyIdentity(this);
				if(!formerName.isEmpty()) duck.setCustomNameTag(formerName);
				worldObj.spawnEntityInWorld(duck);
			}
		}
		this.isDead = true;
	}

	/** Knowledge in exchange for shiny things, he sticks around afterwards */
	protected boolean acceptOffering(EntityPlayer player, ItemStack held) {
		if(held == null) return false;

		String rite = null;
		if(held.getItem() == Items.diamond) rite = ItemClayTablet.RITE_DUCK;
		if(held.getItem() == ModItems.egg_balefire) rite = ItemClayTablet.RITE_GOOSE;
		if(rite == null) return false;

		if(!worldObj.isRemote) {
			if(!player.capabilities.isCreativeMode) held.stackSize--;
			if(held.getItem() == ModItems.egg_balefire) GooseRiteHandler.setOffered(player);
			// at the feet of the player, otherwise it ends up underneath the duck
			player.entityDropItem(ItemClayTablet.withRite(rite), 0F);
			player.addChatMessage(new ChatComponentTranslation("chat.quackos.offering").setChatStyle(new ChatStyle().setColor(EnumChatFormatting.YELLOW)));
		}

		return true;
	}

	/** What's left once the peas have been fed */
	protected EntityDuck createSmallForm() {
		return new EntityDuck(worldObj);
	}

	/** The elder one does not follow, does not wear suits and does not fit on anyone's head */
	@Override
	protected boolean interactPet(EntityPlayer player, ItemStack held) {
		return false;
	}

	@Override
	public boolean canBeTamed() {
		return false;
	}

	@Override
	public boolean canBeCarried() {
		return false;
	}

	@Override
	public boolean isFollowing() {
		return false;
	}

	/** No wandering off with someone on top */
	@Override
	public boolean isStaying() {
		return this.riddenByEntity != null;
	}

	/** Goes where the rider is looking */
	@Override
	public void moveEntityWithHeading(float strafe, float forward) {

		if(!(this.riddenByEntity instanceof EntityLivingBase)) {
			this.stepHeight = 0.5F;
			super.moveEntityWithHeading(strafe, forward);
			return;
		}

		if(worldObj.isRemote) return;

		EntityLivingBase rider = (EntityLivingBase) this.riddenByEntity;
		strafe = rider.moveStrafing * 0.5F;
		forward = rider.moveForward;

		if(strafe != 0 || forward != 0) {
			float turn = MathHelper.wrapAngleTo180_float(rider.rotationYaw - this.rotationYaw);
			this.rotationYaw += MathHelper.clamp_float(turn, -5F, 5F);
			this.renderYawOffset = this.rotationYawHead = this.rotationYaw;
		}

		this.stepHeight = 3F;
		this.setAIMoveSpeed(0.2F);
		super.moveEntityWithHeading(strafe, forward);
	}

	/** Keeps the legs of the rider out of the feathers, and on top of whatever the elder one is wearing */
	protected float getSeatOffset() {
		if(this.getOutfit().isArmor()) return 0.75F;
		if(this.getOutfit() == DuckOutfit.CAPE) return 1.75F;
		if(this.getOutfit() == DuckOutfit.ROYAL_CAPE) return 1.5F;
		return 0.2F;
	}

	/**
	 * BOW
	 */
	public void updateRiderPosition() {

		super.updateRiderPosition();
		float f = MathHelper.sin(this.renderYawOffset * (float) Math.PI / 180.0F);
		float f1 = MathHelper.cos(this.renderYawOffset * (float) Math.PI / 180.0F);
		float f2 = 0.1F;
		float f3 = 0.0F;
		f3 += this.getSeatOffset();
		this.riddenByEntity.setPosition(this.posX + (double) (f2 * f), this.posY + (double) (this.height - 0.125F) + this.riddenByEntity.getYOffset() + (double) f3, this.posZ - (double) (f2 * f1));

		if(this.riddenByEntity instanceof EntityLivingBase) {
			((EntityLivingBase) this.riddenByEntity).renderYawOffset = this.renderYawOffset;
		}
	}

	/**
	 * BOW
	 */
	@SideOnly(Side.CLIENT)
	public float getShadowSize() {
		return 7.5F;
	}

	/**
	 * BOW
	 */
	@Override
	public void onLivingUpdate() {
		super.onLivingUpdate();

		if(!worldObj.isRemote && this.posY < -30) {
			this.setPosition(this.posX + rand.nextGaussian() * 30, 256, this.posZ + rand.nextGaussian() * 30);
		}

		if(killCounter > 0) killCounter--;

		// don't turn around to look at whoever is sitting on top
		if(this.riddenByEntity != null) {
			this.renderYawOffset = this.rotationYawHead = this.rotationYaw;
			this.rotationPitch = 0F;
		}
	}

	/**
	 * BOW
	 */
	@Override
	public void onDeath(DamageSource sourceOrRatherLackThereof) { }

	@Override
	public boolean allowLeashing() {
		return false;
	}
}

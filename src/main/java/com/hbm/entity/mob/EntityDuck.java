package com.hbm.entity.mob;

import com.hbm.entity.mob.ai.EntityAIDuckFollow;
import com.hbm.entity.mob.ai.EntityAIDuckStay;
import com.hbm.extprop.HbmLivingProps;
import com.hbm.items.ModItems;
import com.hbm.items.special.ItemDuckFeather;
import com.hbm.items.special.ItemDuckOutfit;
import com.hbm.items.special.ItemDuckOutfit.DuckOutfit;
import com.hbm.sound.MovingSoundRoyalDuck;
import com.hbm.util.DamageResistanceHandler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityAgeable;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityChicken;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityLargeFireball;
import net.minecraft.entity.projectile.EntityWitherSkull;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.Facing;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

public class EntityDuck extends EntityChicken {

	/** Whoever pressed the button to get this duck or tamed it, empty for wild ones */
	public String ownerName = "";

	public static final int WATCHER_STATE = 20;
	public static final int WATCHER_OWNER = 21;

	/** Never been told anything, wanders around like any other chicken */
	public static final int PET_FREE = 0;
	public static final int PET_FOLLOW = 1;
	public static final int PET_STAY = 2;
	private static final int HOP_TIME = 8;
	private static final double HOP_RANGE = 1.25D;
	private int hopTimer = 0;
	private static final double PANIC_RANGE = 10D;
	private static final byte STATE_ROYAL = 66;
	private int panicTimer = 0;

	/** How far above the feet of a player the duck sits, just over eye level so that it never gets between them and the crosshair */
	public static final double HEAD_OFFSET = 1.85D;

	public EntityDuck(World world) {
		super(world);
		this.tasks.addTask(0, new EntityAIDuckStay(this));
		this.tasks.addTask(1, new EntityAIDuckFollow(this, 1.5D));
	}

	@Override
	protected void entityInit() {
		super.entityInit();
		this.dataWatcher.addObject(WATCHER_STATE, Byte.valueOf((byte) 0));
		this.dataWatcher.addObject(WATCHER_OWNER, "");
	}

	public int getPetState() {
		return this.dataWatcher.getWatchableObjectByte(WATCHER_STATE) & 3;
	}

	public void setPetState(int state) {
		this.dataWatcher.updateObject(WATCHER_STATE, Byte.valueOf((byte) (state | getOutfit().ordinal() << 2)));
	}

	public DuckOutfit getOutfit() {
		return DuckOutfit.get(this.dataWatcher.getWatchableObjectByte(WATCHER_STATE) >> 2);
	}

	public void setOutfit(DuckOutfit outfit) {
		this.dataWatcher.updateObject(WATCHER_STATE, Byte.valueOf((byte) (getPetState() | outfit.ordinal() << 2)));
	}

	private void dropOutfit() {
		ItemStack stack = this.getOutfit().getStack();
		this.setOutfit(DuckOutfit.NONE);
		if(stack != null) this.entityDropItem(stack, 0.5F);
	}

	/** Damage threshold and resistance of whatever the duck is wearing, added up in DamageResistanceHandler */
	public float[] getOutfitDTDR(DamageSource damage) {
		DuckOutfit outfit = this.getOutfit();
		if(!outfit.isArmor() || damage.isDamageAbsolute()) return new float[] {0F, 0F};

		// drowning, starvation, magic and so on still get through, same as for everyone else
		String category = DamageResistanceHandler.typeToCategory(damage);
		boolean isBasicType = DamageResistanceHandler.CATEGORY_PHYSICAL.equals(category) || DamageResistanceHandler.CATEGORY_FIRE.equals(category)
				|| DamageResistanceHandler.CATEGORY_EXPLOSION.equals(category) || DamageResistanceHandler.CATEGORY_ENERGY.equals(category);
		if(damage.isUnblockable() && !isBasicType) return new float[] {0F, 0F};

		return new float[] {outfit.threshold, outfit.resistance};
	}

	public boolean isFollowing() {
		return getPetState() == PET_FOLLOW && this.ridingEntity == null;
	}

	public boolean isStaying() {
		return getPetState() == PET_STAY || this.ridingEntity instanceof EntityPlayer;
	}

	public boolean isGoose() {
		return false;
	}

	public boolean isOwner(EntityPlayer player) {
		String owner = worldObj.isRemote ? this.dataWatcher.getWatchableObjectString(WATCHER_OWNER) : ownerName;
		return !owner.isEmpty() && owner.equals(player.getCommandSenderName());
	}

	protected String getLivingSound() {
		return "hbm:entity.ducc";
	}

	protected String getHurtSound() {
		return "hbm:entity.ducc";
	}

	protected String getDeathSound() {
		return "hbm:entity.ducc";
	}

	public EntityDuck createChild(EntityAgeable entity) {
		// belongs to whoever owns the parents
		if(!this.isStray()) {
			EntityDuck child = new EntityDuck(this.worldObj);
			child.ownerName = this.ownerName;
			child.setPetState(PET_FOLLOW);
			return child;
		}
		return new EntityDuck(this.worldObj);
	}
	
	protected void damageEntity(DamageSource p_70665_1_, float p_70665_2_) {
		super.damageEntity(p_70665_1_, p_70665_2_);
	}

	public void onDeath(DamageSource p_70645_1_) {
		if(!worldObj.isRemote) MinecraftServer.getServer().getConfigurationManager().sendChatMsg(this.func_110142_aN().func_151521_b());
		super.onDeath(p_70645_1_);

		// only tamed ducks leave a feather, a pond full of wild ones does not
		if(!worldObj.isRemote && !ownerName.isEmpty()) {
			ItemDuckFeather.drop(this);
		}

		if(!worldObj.isRemote) this.dropOutfit();
	}

	/** Turning into something else and back doesn't make it a different duck */
	public void copyIdentity(EntityDuck duck) {
		this.ownerName = duck.ownerName;
		this.setPetState(duck.getPetState());
		this.setOutfit(duck.getOutfit());
		if(duck.hasCustomNameTag()) this.setCustomNameTag(duck.getCustomNameTag());
	}

	/** Seeds tame wild ducks, tamed ones can be bred with them. Just like wolves, minus the bones. */
	@Override
	public boolean interact(EntityPlayer player) {
		ItemStack held = player.getHeldItem();

		if(held != null && this.canBeTamed() && this.isBreedingItem(held)) {
			if(!worldObj.isRemote) {
				if(!player.capabilities.isCreativeMode && --held.stackSize <= 0) player.inventory.setInventorySlotContents(player.inventory.currentItem, null);
				if(rand.nextInt(3) == 0) this.tame(player);
				else this.spawnMoodParticles("smoke");
			}
			return true;
		}

		return super.interact(player) || this.interactPet(player, held);
	}

	public boolean canBeTamed() {
		return this.isStray();
	}

	public void tame(EntityPlayer player) {
		this.ownerName = player.getCommandSenderName();
		this.setPetState(PET_FOLLOW);
		this.spawnMoodParticles("heart");
	}

	private void spawnMoodParticles(String particle) {
		((WorldServer) worldObj).func_147487_a(particle, posX, posY + height * 0.75D, posZ, 7, width, height * 0.25D, width, 0.02D);
	}

	/** Only tamed ones that haven't been told to stay */
	@Override
	public boolean canMateWith(EntityAnimal animal) {
		return super.canMateWith(animal) && !this.isStray() && !((EntityDuck) animal).isStray() && !this.isStaying() && !((EntityDuck) animal).isStaying();
	}

	protected boolean interactPet(EntityPlayer player, ItemStack held) {

		// has to be tamed first
		if(held != null && held.getItem() instanceof ItemDuckOutfit && !this.isOwner(player)) return false;

		if(held != null && held.getItem() instanceof ItemDuckOutfit) {
			DuckOutfit outfit = ((ItemDuckOutfit) held.getItem()).outfit;
			if(this.getOutfit() == outfit || !(this.isOwner(player) || this.isStray())) return false;
			if(!worldObj.isRemote) {
				this.dropOutfit();
				this.setOutfit(outfit);
				this.playSound("mob.horse.leather", 0.5F, 1.5F);
				if(!player.capabilities.isCreativeMode) held.stackSize--;
				if(held.stackSize <= 0) player.inventory.setInventorySlotContents(player.inventory.currentItem, null);
			}
			return true;
		}

		if(held != null && held.getItem() == Items.shears && this.getOutfit() != DuckOutfit.NONE && (this.isOwner(player) || this.isStray())) {
			if(!worldObj.isRemote) {
				this.dropOutfit();
				this.playSound("mob.sheep.shear", 1.0F, 1.0F);
				held.damageItem(1, player);
			}
			return true;
		}

		if(!this.isOwner(player)) return false;
		if(held != null && (held.getItem() == Items.name_tag || held.getItem() == Items.lead || held.getItem() == ModItems.peas || this.isBreedingItem(held))) return false;

		// up on the head, or back down again
		if(this.ridingEntity == player) {
			if(!worldObj.isRemote) this.mountEntity(null);
			return true;
		}

		// other mods use this for petting animals
		if(player.isSneaking()) return false;

		// no need to say anything, sitting ducks are easy to spot
		if(!worldObj.isRemote) {
			this.setPetState(getPetState() == PET_STAY ? PET_FOLLOW : PET_STAY);
			this.getNavigator().clearPathEntity();
		}

		return true;
	}

	/** Sneak-right-clicking a block with an empty hand sets the duck on one's head down on that spot. Returns false if there is none. */
	public static boolean setDown(EntityPlayer player, int x, int y, int z, int side) {
		if(player.worldObj.isRemote || !player.isSneaking() || player.getHeldItem() != null || !(player.riddenByEntity instanceof EntityDuck)) return false;

		EntityDuck duck = (EntityDuck) player.riddenByEntity;
		x += Facing.offsetsXForSide[side];
		y += Facing.offsetsYForSide[side];
		z += Facing.offsetsZForSide[side];

		duck.mountEntity(null);
		// if there's no space then it just hops off right here
		if(!player.worldObj.getBlock(x, y, z).isNormalCube()) duck.setLocationAndAngles(x + 0.5D, y + 0.1D, z + 0.5D, player.rotationYaw, 0F);
		return true;
	}

	/** Crouching right next to a duck is an invitation to hop on. Only counts if it was already there when the crouching started. */
	private void updateHopOn() {
		EntityPlayer owner = this.isStray() || !this.canBeCarried() ? null : worldObj.getPlayerEntityByName(ownerName);

		if(owner == null || !owner.isSneaking()) {
			this.hopTimer = 0;
			return;
		}

		if(this.hopTimer < 0) return;

		if(this.ridingEntity != null || owner.riddenByEntity != null || owner.ridingEntity != null || this.getDistanceSqToEntity(owner) > HOP_RANGE * HOP_RANGE) {
			this.hopTimer = -1; // not until the next time
		} else if(++this.hopTimer >= HOP_TIME) {
			this.hopTimer = -1;
			this.clearLeashed(true, true);
			this.mountEntity(owner);
		}
	}

	/** A cape that has been struck by lightning turns into something greater, and lightning can't hurt whoever is wearing that */
	@Override
	public void onStruckByLightning(EntityLightningBolt bolt) {
		if(this.getOutfit() == DuckOutfit.CAPE) {
			if(worldObj.isRemote) return;
			this.setOutfit(DuckOutfit.ROYAL_CAPE);
			this.spawnMoodParticles("fireworksSpark");
			worldObj.setEntityState(this, STATE_ROYAL);
		}

		if(this.getOutfit() != DuckOutfit.ROYAL_CAPE) super.onStruckByLightning(bolt);
	}

	/** The sound has to be played by the client in order to stay with the duck */
	@Override
	@SideOnly(Side.CLIENT)
	public void handleHealthUpdate(byte state) {
		if(state == STATE_ROYAL) Minecraft.getMinecraft().getSoundHandler().playSound(new MovingSoundRoyalDuck(this));
		else super.handleHealthUpdate(state);
	}

	/** Neither can fire or lava */
	@Override
	public boolean attackEntityFrom(DamageSource source, float amount) {
		if(source.isFireDamage() && this.getOutfit() == DuckOutfit.ROYAL_CAPE) return false;
		return super.attackEntityFrom(source, amount);
	}

	public boolean canBeCarried() {
		return true;
	}

	/** Belongs to nobody */
	protected boolean isStray() {
		return (worldObj.isRemote ? this.dataWatcher.getWatchableObjectString(WATCHER_OWNER) : ownerName).isEmpty();
	}

	@Override
	public void onUpdate() {
		if(!worldObj.isRemote) {
			this.dataWatcher.updateObject(WATCHER_OWNER, ownerName);
			this.updateHopOn();
			// has to happen before the radiation effects are handled, or else one big burst would go right through the suit
			if(this.getOutfit() == DuckOutfit.HAZMAT) HbmLivingProps.setRadiation(this, 0F);
			if(this.getOutfit() == DuckOutfit.ROYAL_CAPE) this.extinguish();
		}
		super.onUpdate();
	}

	/** Whether this duck is on the move with something nearby that is about to blow up. The running itself is up to other mods, this is for the looks. */
	public boolean isFleeingExplosion() {
		double x = this.posX - this.prevPosX;
		double z = this.posZ - this.prevPosZ;
		if(this.ridingEntity != null || x * x + z * z < 0.0025D) return false;

		for(Object o : worldObj.getEntitiesWithinAABBExcludingEntity(this, this.boundingBox.expand(PANIC_RANGE, PANIC_RANGE, PANIC_RANGE))) {
			if(o instanceof EntityTNTPrimed || o instanceof EntityLargeFireball || o instanceof EntityWitherSkull) return true;
			if(o instanceof EntityCreeper && ((EntityCreeper) o).getCreeperState() > 0) return true;
		}
		return false;
	}

	/** Runs for its life with the wings going, even though the feet never leave the ground */
	@Override
	public void onLivingUpdate() {
		super.onLivingUpdate();
		if(!worldObj.isRemote) return;

		if(this.panicTimer > 0) this.panicTimer--;
		if(this.panicTimer <= 5 && this.isFleeingExplosion()) this.panicTimer = 10;

		if(this.panicTimer > 0) {
			this.destPos = Math.min(this.field_70884_g + 0.3F, 1F);
			this.field_70889_i = 1F;
		}
	}

	@Override
	public void updateRidden() {

		// whoever is carrying this duck went to another dimension, so it comes along
		if(!worldObj.isRemote && this.ridingEntity instanceof EntityPlayer && this.ridingEntity.worldObj != this.worldObj) {
			EntityPlayer player = (EntityPlayer) this.ridingEntity;
			player.riddenByEntity = null;
			this.ridingEntity = null;

			Entity duck = EntityList.createEntityByName(EntityList.getEntityString(this), player.worldObj);
			if(duck == null) return;
			duck.copyDataFrom(this, true);
			duck.setLocationAndAngles(player.posX, player.posY + player.height, player.posZ, player.rotationYaw, 0.0F);
			player.worldObj.spawnEntityInWorld(duck);
			duck.mountEntity(player);
			this.setDead();
			return;
		}

		super.updateRidden();

		if(this.ridingEntity instanceof EntityPlayer) {
			this.rotationYaw = this.renderYawOffset = this.rotationYawHead = ((EntityPlayer) this.ridingEntity).rotationYawHead;
			this.fallDistance = 0;
			// only flap if whoever is below is jumping or falling
			if(Math.abs(this.ridingEntity.posY - this.ridingEntity.prevPosY) < 0.1D) this.destPos = this.field_70888_h = 0F;
		}
	}

	/** Player positions are at eye level for the client's own player and at the feet for everyone else */
	@Override
	public double getYOffset() {
		if(!(this.ridingEntity instanceof EntityPlayer)) return super.getYOffset();
		return this.ridingEntity.boundingBox.minY + HEAD_OFFSET - this.ridingEntity.posY - this.ridingEntity.getMountedYOffset();
	}

	/** Low ceilings aren't a problem for a duck on someone's head */
	@Override
	public boolean isEntityInsideOpaqueBlock() {
		return !(this.ridingEntity instanceof EntityPlayer) && super.isEntityInsideOpaqueBlock();
	}

	@Override
	public void writeEntityToNBT(NBTTagCompound nbt) {
		super.writeEntityToNBT(nbt);
		if(!ownerName.isEmpty()) nbt.setString("duckOwner", ownerName);
		nbt.setInteger("duckState", getPetState());
		nbt.setInteger("duckOutfit", getOutfit().ordinal());
	}

	@Override
	public void readEntityFromNBT(NBTTagCompound nbt) {
		super.readEntityFromNBT(nbt);
		this.ownerName = nbt.getString("duckOwner");
		this.setPetState(nbt.getInteger("duckState") & 3);
		this.setOutfit(DuckOutfit.get(nbt.getInteger("duckOutfit")));
	}
}

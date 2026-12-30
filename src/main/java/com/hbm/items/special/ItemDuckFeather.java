package com.hbm.items.special;

import java.util.List;
import java.util.UUID;

import com.hbm.entity.mob.EntityDuck;
import com.hbm.entity.mob.EntityGoose;
import com.hbm.items.ModItems;
import com.hbm.lib.RefStrings;
import com.hbm.saveddata.DuckFeatherSavedData;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.ReflectionHelper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

/**
 * All that remains of a tamed duck. Remembers who that duck was, so that the pedestal ritual can bring
 * the very same one back. Lying on the ground it can't burn, blow up, despawn or be lost to the void.
 */
public class ItemDuckFeather extends Item {

	public static final String KEY_NAME = "duckName";
	public static final String KEY_OWNER = "duckOwner";

	/** Set while the feather is waiting to return to its owner, see {@link DuckFeatherSavedData} */
	public static final String KEY_RETURN = "duckReturn";

	/** Set if the duck in question is actually a goose */
	public static final String KEY_GOOSE = "duckGoose";

	/** How many blank golden eggs it takes on average until there's a goose in one of them */
	public static final int GOOSE_EGG_CHANCE = 10_000;
	/** Same thing but for pressing O */
	public static final int GOOSE_DUCK_CHANCE = 100;

	@SideOnly(Side.CLIENT)
	private IIcon iconGoose;

	public static ItemStack make(String name, String owner, boolean goose) {
		ItemStack stack = new ItemStack(ModItems.duck_feather);
		stack.stackTagCompound = new NBTTagCompound();
		if(!name.isEmpty()) stack.stackTagCompound.setString(KEY_NAME, name);
		if(!owner.isEmpty()) stack.stackTagCompound.setString(KEY_OWNER, owner);
		if(goose) stack.stackTagCompound.setBoolean(KEY_GOOSE, true);
		return stack;
	}

	/** Drops the feather where the duck died. If it has an owner then that's where it's going to go in a few seconds. */
	public static void drop(EntityDuck duck) {
		String name = duck.hasCustomNameTag() ? duck.getCustomNameTag() : "";
		ItemStack stack = make(name, duck.ownerName, duck.isGoose());

		if(!duck.ownerName.isEmpty()) {
			String id = UUID.randomUUID().toString();
			stack.stackTagCompound.setString(KEY_RETURN, id);
			DuckFeatherSavedData.get().add(id, duck.ownerName, name, duck.isGoose());
		}

		EntityItem feather = duck.entityDropItem(stack, 0.5F);
		if(feather == null) return;
		makeInvulnerable(feather);
		if(!duck.ownerName.isEmpty()) feather.func_145797_a(duck.ownerName); // only the owner may pick this up
	}

	/** Whoever got a hold of a returning feather without being its owner is left with an ordinary one */
	@Override
	public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean held) {
		if(world.isRemote || !(entity instanceof EntityPlayer)) return;
		String id = getString(stack, KEY_RETURN);
		if(id.isEmpty()) return;

		EntityPlayer player = (EntityPlayer) entity;
		if(player.getCommandSenderName().equals(getString(stack, KEY_OWNER)) && DuckFeatherSavedData.get().claim(id)) {
			stack.stackTagCompound.removeTag(KEY_RETURN);
		} else {
			player.inventory.setInventorySlotContents(slot, new ItemStack(Items.feather));
		}
	}

	/** A golden egg that is guaranteed to be a goose */
	public static ItemStack makeGooseEgg() {
		ItemStack egg = new ItemStack(ModItems.spawn_duck);
		egg.stackTagCompound = new NBTTagCompound();
		egg.stackTagCompound.setBoolean(KEY_GOOSE, true);
		return egg;
	}

	/** Copies the identity of the duck from one stack to another, i.e. from the feather to the egg */
	public static void copyDuck(ItemStack from, ItemStack to) {
		// the rite of the goose uses up an egg, if someone was in there then they get to be the goose
		if(from != null && to != null && from.getItem() == ModItems.spawn_duck && isGoose(to)) {
			if(!getString(from, KEY_NAME).isEmpty()) to.stackTagCompound.setString(KEY_NAME, getString(from, KEY_NAME));
			if(!getString(from, KEY_OWNER).isEmpty()) to.stackTagCompound.setString(KEY_OWNER, getString(from, KEY_OWNER));
			return;
		}

		if(from == null || to == null || !getString(from, KEY_RETURN).isEmpty() || from.getItem() != ModItems.duck_feather || to.getItem() != ModItems.spawn_duck) return;
		String name = getString(from, KEY_NAME);
		String owner = getString(from, KEY_OWNER);
		boolean goose = isGoose(from);
		if(name.isEmpty() && owner.isEmpty() && !goose) return;
		if(!to.hasTagCompound()) to.stackTagCompound = new NBTTagCompound();
		if(!name.isEmpty()) to.stackTagCompound.setString(KEY_NAME, name);
		if(!owner.isEmpty()) to.stackTagCompound.setString(KEY_OWNER, owner);
		if(goose) to.stackTagCompound.setBoolean(KEY_GOOSE, true);
	}

	/** Turns a freshly hatched duck into the one that the stack remembers */
	public static void applyDuck(ItemStack stack, EntityDuck duck) {
		String name = getString(stack, KEY_NAME);
		String owner = getString(stack, KEY_OWNER);
		if(!name.isEmpty()) duck.setCustomNameTag(name);
		if(!owner.isEmpty()) {
			duck.ownerName = owner;
			duck.setPetState(EntityDuck.PET_FOLLOW);
		}
	}

	/** Called when a golden egg hatches. If it's a blank one then there's a tiny chance that it wasn't a duck egg after all. */
	public static void hatch(ItemStack stack, EntityDuck duck, EntityPlayer player) {
		String name = getString(stack, KEY_NAME);
		String owner = getString(stack, KEY_OWNER);
		boolean goose = isGoose(stack);
		boolean blank = name.isEmpty() && owner.isEmpty() && !goose && !stack.hasDisplayName();

		if(goose || (blank && duck.worldObj.rand.nextInt(GOOSE_EGG_CHANCE) == 0)) {
			EntityGoose honk = new EntityGoose(duck.worldObj);
			honk.setLocationAndAngles(duck.posX, duck.posY, duck.posZ, duck.rotationYaw, 0F);
			honk.rotationYawHead = honk.renderYawOffset = honk.rotationYaw;
			honk.ownerName = player.getCommandSenderName(); // too rare to end up as anyone else's
			honk.setPetState(EntityDuck.PET_FOLLOW);
			if(duck.hasCustomNameTag()) honk.setCustomNameTag(duck.getCustomNameTag());
			duck.setDead();
			duck.worldObj.spawnEntityInWorld(honk);
			duck.worldObj.playSoundAtEntity(honk, "hbm:entity.honk", 1F, 1F);
			duck = honk;
		}

		applyDuck(stack, duck);
	}

	public static boolean isGoose(ItemStack stack) {
		return stack.hasTagCompound() && stack.stackTagCompound.getBoolean(KEY_GOOSE);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerIcons(IIconRegister reg) {
		super.registerIcons(reg);
		this.iconGoose = reg.registerIcon(RefStrings.MODID + ":goose_feather");
	}

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIconIndex(ItemStack stack) {
		return isGoose(stack) ? this.iconGoose : super.getIconIndex(stack);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIcon(ItemStack stack, int pass) {
		return isGoose(stack) ? this.iconGoose : super.getIcon(stack, pass);
	}

	public static String getString(ItemStack stack, String key) {
		return stack.hasTagCompound() ? stack.stackTagCompound.getString(key) : "";
	}

	public static void makeInvulnerable(EntityItem entity) {
		if(!entity.isEntityInvulnerable()) ReflectionHelper.setPrivateValue(Entity.class, entity, true, "field_83001_bt", "invulnerable");
	}

	@Override
	public int getEntityLifespan(ItemStack stack, World world) {
		return Integer.MAX_VALUE;
	}

	@Override
	public boolean onEntityItemUpdate(EntityItem entity) {

		if(!entity.worldObj.isRemote) {
			String id = getString(entity.getEntityItem(), KEY_RETURN);
			if(!id.isEmpty() && !DuckFeatherSavedData.get().isPending(id)) {
				entity.setDead();
				return true;
			}

			makeInvulnerable(entity);
			entity.lifespan = Integer.MAX_VALUE;

			// the void doesn't get to keep it either
			if(entity.posY < 1) {
				int height = entity.worldObj.getHeightValue(MathHelper.floor_double(entity.posX), MathHelper.floor_double(entity.posZ));
				entity.motionX = entity.motionY = entity.motionZ = 0;
				entity.fallDistance = 0;
				entity.setPosition(entity.posX, height > 0 ? height + 1 : 64, entity.posZ);
			}
		}

		return false;
	}

	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		String name = getString(stack, KEY_NAME);
		if(name.isEmpty() && isGoose(stack)) return StatCollector.translateToLocal(this.getUnlocalizedName() + ".goose");
		return name.isEmpty() ? super.getItemStackDisplayName(stack) : StatCollector.translateToLocalFormatted(this.getUnlocalizedName() + ".named", name);
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		String owner = getString(stack, KEY_OWNER);
		if(!owner.isEmpty()) list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey(this.getUnlocalizedName() + ".owner", owner));
		for(String s : I18nUtil.resolveKeyArray(this.getUnlocalizedName() + ".desc")) list.add(EnumChatFormatting.YELLOW + s);
	}
}

package com.hbm.util;

import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;

/**
 * Quality of lithography products (wafers, crystals, chips) and of the OpenComputers parts made from them.
 * <ul>
 * <li>Imprecise is the default: chips from the press and every old chip count as imprecise.</li>
 * <li>Perfect chips are regular circuits with the {@link #NBT_KEY} tag, so every recipe still accepts them.</li>
 * <li>Damaged chips are a separate item ({@code ModItems.circuit_damaged}), so no regular recipe accepts them.</li>
 * <li>Cursed is the quality of digamma chips.</li>
 * </ul>
 */
public enum ChipQuality {

	NONE(0F, EnumChatFormatting.GRAY),
	PERFECT(1.25F, EnumChatFormatting.AQUA),
	IMPRECISE(1.0F, EnumChatFormatting.YELLOW),
	DAMAGED(0.6F, EnumChatFormatting.RED),
	CURSED(0.9F, EnumChatFormatting.DARK_RED);

	public static final String NBT_KEY = "ntnhQuality";
	/**
	 * Quality slots in the metadata of wafers and crystals. Fixed: the ordinal is stored in the metadata, so new
	 * qualities may only be appended while there is room, and the existing ones must keep their order.
	 */
	public static final int META_RANGE = 5;

	static {
		if(values().length > META_RANGE) throw new IllegalStateException("ChipQuality has more values than the lithography metadata can hold");
	}
	/** Set on overclocked OpenComputers parts (perfect parts only) */
	public static final String NBT_OVERCLOCK = "ntnhOverclock";

	/** Average performance factor of OpenComputers parts made with this quality. Cursed fluctuates around its value. */
	public final float performance;
	public final EnumChatFormatting color;

	ChipQuality(float performance, EnumChatFormatting color) {
		this.performance = performance;
		this.color = color;
	}

	public String getUnlocalized() {
		return "lithography.quality." + this.name().toLowerCase(java.util.Locale.US);
	}

	/** Lower rank = worse. Used by the "worst chip decides" rule. */
	public int rank() {
		switch(this) {
		case DAMAGED: return 0;
		case CURSED: return 1;
		case IMPRECISE: return 2;
		case PERFECT: return 3;
		default: return 2;
		}
	}

	public static ChipQuality byOrdinal(int i) {
		ChipQuality[] all = values();
		return i >= 0 && i < all.length ? all[i] : NONE;
	}

	/** The worse of two qualities, NONE is ignored. */
	public static ChipQuality worst(ChipQuality a, ChipQuality b) {
		if(a == null || a == NONE) return b != null ? b : NONE;
		if(b == null || b == NONE) return a;
		return a.rank() <= b.rank() ? a : b;
	}

	/**
	 * Quality a stack carries for the "worst chip decides" rule, or NONE if the stack is not quality-bearing
	 * (plain materials, wires, redstone...).
	 */
	public static ChipQuality of(ItemStack stack) {
		if(stack == null) return NONE;
		if(stack.getItem() == ModItems.circuit_damaged) return DAMAGED;
		if(stack.hasTagCompound() && stack.stackTagCompound.hasKey(NBT_KEY)) return byOrdinal(stack.stackTagCompound.getInteger(NBT_KEY));
		if(stack.getItem() == ModItems.circuit) {
			int meta = stack.getItemDamage();
			if(meta == EnumCircuitType.CHIP_DIGAMMA.ordinal()) return CURSED;
			if(isChip(meta)) return IMPRECISE;
		}
		return NONE;
	}

	public static boolean isChip(int circuitMeta) {
		EnumCircuitType[] all = EnumCircuitType.values();
		if(circuitMeta < 0 || circuitMeta >= all.length) return false;
		switch(all[circuitMeta]) {
		case CHIP:
		case CHIP_LOGIC:
		case CHIP_BISMOID:
		case CHIP_QUANTUM:
		case CHIP_DENSE:
		case CHIP_DIGAMMA:
		case GASCHIP:
		case HFCHIP:
		case MOLYCHIP:
			return true;
		default:
			return false;
		}
	}

	/** Writes the quality tag. Imprecise and NONE remove it so these stacks keep stacking with old chips. */
	public static ItemStack apply(ItemStack stack, ChipQuality quality) {
		if(stack == null) return null;
		if(quality == null || quality == NONE || quality == IMPRECISE) {
			if(stack.hasTagCompound()) {
				stack.stackTagCompound.removeTag(NBT_KEY);
				if(stack.stackTagCompound.hasNoTags()) stack.stackTagCompound = null;
			}
			return stack;
		}
		if(stack.stackTagCompound == null) stack.stackTagCompound = new NBTTagCompound();
		stack.stackTagCompound.setInteger(NBT_KEY, quality.ordinal());
		return stack;
	}

	/** Recipe input that only accepts perfect chips of the given type */
	public static com.hbm.inventory.RecipesCommon.NBTStack perfectInput(EnumCircuitType type, int amount) {
		return new com.hbm.inventory.RecipesCommon.NBTStack(ModItems.circuit, amount, type.ordinal()).setInt(NBT_KEY, PERFECT.ordinal());
	}

	public static boolean isOverclocked(ItemStack stack) {
		return stack != null && stack.hasTagCompound() && stack.stackTagCompound.getBoolean(NBT_OVERCLOCK);
	}

	/** A perfect version of the given circuit type. */
	public static ItemStack perfectCircuit(EnumCircuitType type, int amount) {
		return apply(new ItemStack(ModItems.circuit, amount, type.ordinal()), PERFECT);
	}
}

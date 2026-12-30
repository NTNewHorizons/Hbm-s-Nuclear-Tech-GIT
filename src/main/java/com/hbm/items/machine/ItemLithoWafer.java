package com.hbm.items.machine;

import java.util.List;

import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.items.ModItems;
import com.hbm.lib.RefStrings;
import com.hbm.util.ChipQuality;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IIcon;

/**
 * A wafer on its way through the lithography chain. The whole state lives in the metadata so that wafers stack,
 * work as plain {@code ComparableStack} recipe inputs and show up in NEI and AE2 as separate types.
 * The original four phases keep their metadata layout. New preparation phases use a separate range.
 * layersDone counts the exposures already made, quality is set by the last exposure only.
 */
public class ItemLithoWafer extends Item {

	public static final int PHASE_CLEAN = 0;
	public static final int PHASE_COATED = 1;
	public static final int PHASE_EXPOSED = 2;
	/** Doped by ion implantation in the cyclotron (528 bare wafer or an intermediate prep layer) */
	public static final int PHASE_IMPLANTED = 3;
	/** Heat treated in an electric furnace to repair the lattice and activate dopants */
	public static final int PHASE_ANNEALED = 4;
	/** Surface passivated in a chemical plant before the next layer */
	public static final int PHASE_PASSIVATED = 5;
	/** Planarized (CMP) in an assembly machine for the next layer */
	public static final int PHASE_POLISHED = 6;

	private static final int Q = ChipQuality.META_RANGE;
	private static final int LEGACY_PHASES = 4;
	private static final int EXTRA_PHASES = 3;
	private static final int EXTRA_PHASE_OFFSET = 16_000;
	private static final int LAYERS = 16;

	@SideOnly(Side.CLIENT) private IIcon[] phaseIcons;
	@SideOnly(Side.CLIENT) private IIcon markIcon;

	public ItemLithoWafer() {
		this.setHasSubtypes(true);
		this.setMaxDamage(0);
	}

	public static int encode(CrystalKind kind, int layers, int phase, ChipQuality quality) {
		int wafer = kind.ordinal() * LAYERS + layers;
		if(phase < LEGACY_PHASES) return (wafer * LEGACY_PHASES + phase) * Q + quality.ordinal();
		return EXTRA_PHASE_OFFSET + (wafer * EXTRA_PHASES + phase - LEGACY_PHASES) * Q + quality.ordinal();
	}

	public static ItemStack make(CrystalKind kind, int layers, int phase, ChipQuality quality) {
		return new ItemStack(ModItems.litho_wafer, 1, encode(kind, layers, phase, quality));
	}

	private static int waferIndex(int meta) {
		if(meta >= EXTRA_PHASE_OFFSET) return (meta - EXTRA_PHASE_OFFSET) / (Q * EXTRA_PHASES);
		return Math.max(0, meta) / (Q * LEGACY_PHASES);
	}

	public static CrystalKind getKind(int meta) { return CrystalKind.byOrdinal(waferIndex(meta) / LAYERS); }
	public static int getLayers(int meta) { return waferIndex(meta) % LAYERS; }
	public static int getPhase(int meta) {
		if(meta >= EXTRA_PHASE_OFFSET) return LEGACY_PHASES + ((meta - EXTRA_PHASE_OFFSET) / Q) % EXTRA_PHASES;
		return (Math.max(0, meta) / Q) % LEGACY_PHASES;
	}
	public static ChipQuality getQuality(int meta) {
		int payload = meta >= EXTRA_PHASE_OFFSET ? meta - EXTRA_PHASE_OFFSET : meta;
		return ChipQuality.byOrdinal(payload % Q);
	}

	public static CrystalKind getKind(ItemStack stack) { return getKind(stack.getItemDamage()); }
	public static int getLayers(ItemStack stack) { return getLayers(stack.getItemDamage()); }
	public static int getPhase(ItemStack stack) { return getPhase(stack.getItemDamage()); }
	public static ChipQuality getQuality(ItemStack stack) { return getQuality(stack.getItemDamage()); }

	@Override
	public String getItemStackDisplayName(ItemStack stack) {
		CrystalKind kind = getKind(stack);
		return I18nUtil.resolveKey("item.litho_wafer.name", I18nUtil.resolveKey(kind.getUnlocalized()));
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		CrystalKind kind = getKind(stack);
		int phase = getPhase(stack);
		ChipQuality quality = getQuality(stack);
		list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.phase." + phase));
		if(phase != PHASE_EXPOSED || getLayers(stack) > 0) {
			list.add(EnumChatFormatting.GRAY + LithographyRecipes.getStepLabel(stack.getItemDamage(), false));
		}
		if(quality != ChipQuality.NONE) list.add(quality.color + I18nUtil.resolveKey(quality.getUnlocalized()));
		if(phase == PHASE_COATED) list.add(kind.wavelength.textColor + I18nUtil.resolveKey("lithography.wavelength", I18nUtil.resolveKey(kind.wavelength.name)));
		String next = nextStep(stack.getItemDamage());
		if(next != null) list.add(EnumChatFormatting.DARK_AQUA + I18nUtil.resolveKey(next));
	}

	/** Lang key of what to do with a wafer next, so the chain can be followed without a quest book; null if nothing */
	public static String nextStep(int meta) {
		CrystalKind kind = getKind(meta);
		int layers = getLayers(meta);
		int phase = getPhase(meta);
		ChipQuality quality = getQuality(meta);
		if(quality == ChipQuality.DAMAGED && !LithographyRecipes.isEtchable(meta)) return "lithography.next.scrap";
		if(LithographyRecipes.isDiceable(meta)) return "lithography.next.dice";
		if(LithographyRecipes.isCoatable(meta)) return "lithography.next.coat";
		if(layers < kind.getLayers() && phase != PHASE_COATED && phase != PHASE_EXPOSED) {
			LithographyRecipes.Prep prep = LithographyRecipes.prep(kind, layers);
			if(prep != LithographyRecipes.Prep.NONE && phase == PHASE_CLEAN) return "lithography.next." + prep.key;
		}
		if(phase == PHASE_COATED) return "lithography.next.expose";
		if(phase == PHASE_EXPOSED) return "lithography.next.etch";
		return null;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void getSubItems(Item item, CreativeTabs tab, List list) {
		for(CrystalKind kind : CrystalKind.values()) if(kind.isEnabled()) list.add(make(kind, 0, PHASE_CLEAN, ChipQuality.NONE));
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerIcons(IIconRegister reg) {
		IIcon clean = reg.registerIcon(RefStrings.MODID + ":litho_wafer_clean");
		IIcon coated = reg.registerIcon(RefStrings.MODID + ":litho_wafer_coated");
		IIcon exposed = reg.registerIcon(RefStrings.MODID + ":litho_wafer_exposed");
		IIcon implanted = reg.registerIcon(RefStrings.MODID + ":litho_wafer_implanted");
		this.phaseIcons = new IIcon[] {
				clean,
				coated,
				exposed,
				implanted,
				implanted, // annealed
				coated, // passivated
				clean // polished
		};
		this.markIcon = reg.registerIcon(RefStrings.MODID + ":litho_wafer_mark");
		this.itemIcon = phaseIcons[0];
	}

	@Override
	@SideOnly(Side.CLIENT)
	public boolean requiresMultipleRenderPasses() {
		return true;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIconFromDamageForRenderPass(int meta, int pass) {
		return pass == 0 ? phaseIcons[getPhase(meta)] : markIcon;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int getColorFromItemStack(ItemStack stack, int pass) {
		return pass == 0 ? 0xFFFFFF : getKind(stack).color;
	}
}

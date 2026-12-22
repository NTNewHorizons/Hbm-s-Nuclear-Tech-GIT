package com.hbm.items.machine;

import java.util.List;

import com.hbm.config.ElectronicsConfig;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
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
 * <pre>meta = ((kind * 16 + layersDone) * 4 + phase) * 5 + quality</pre>
 * layersDone counts the exposures already made, quality is set by the last exposure only.
 */
public class ItemLithoWafer extends Item {

	public static final int PHASE_CLEAN = 0;
	public static final int PHASE_COATED = 1;
	public static final int PHASE_EXPOSED = 2;
	/** 528 only: a bare wafer doped by ion implantation in the cyclotron, required before the first coat */
	public static final int PHASE_IMPLANTED = 3;

	private static final int Q = ChipQuality.META_RANGE;
	private static final int PHASES = 4;
	private static final int LAYERS = 16;

	@SideOnly(Side.CLIENT) private IIcon[] phaseIcons;
	@SideOnly(Side.CLIENT) private IIcon markIcon;

	public ItemLithoWafer() {
		this.setHasSubtypes(true);
		this.setMaxDamage(0);
	}

	public static int encode(CrystalKind kind, int layers, int phase, ChipQuality quality) {
		return ((kind.ordinal() * LAYERS + layers) * PHASES + phase) * Q + quality.ordinal();
	}

	public static ItemStack make(CrystalKind kind, int layers, int phase, ChipQuality quality) {
		return new ItemStack(com.hbm.items.ModItems.litho_wafer, 1, encode(kind, layers, phase, quality));
	}

	public static CrystalKind getKind(int meta) { return CrystalKind.byOrdinal(meta / (Q * PHASES * LAYERS)); }
	public static int getLayers(int meta) { return (meta / (Q * PHASES)) % LAYERS; }
	public static int getPhase(int meta) { return (meta / Q) % PHASES; }
	public static ChipQuality getQuality(int meta) { return ChipQuality.byOrdinal(meta % Q); }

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
		int layers = getLayers(stack);
		int phase = getPhase(stack);
		ChipQuality quality = getQuality(stack);
		list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.phase." + phase));
		list.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.layers", layers, kind.getLayers()));
		if(quality != ChipQuality.NONE) list.add(quality.color + I18nUtil.resolveKey(quality.getUnlocalized()));
		if(phase == PHASE_COATED) list.add(kind.wavelength.textColor + I18nUtil.resolveKey("lithography.wavelength", I18nUtil.resolveKey(kind.wavelength.name)));
		String next = nextStep(stack.getItemDamage());
		if(next != null) for(String line : I18nUtil.resolveKeyArray(next, kind.getEtchant().getLocalizedName())) list.add(EnumChatFormatting.DARK_AQUA + line);
	}

	/** Lang key of what to do with a wafer next, so the chain can be followed without a quest book; null if nothing */
	public static String nextStep(int meta) {
		CrystalKind kind = getKind(meta);
		int layers = getLayers(meta);
		int phase = getPhase(meta);
		ChipQuality quality = getQuality(meta);
		if(quality == ChipQuality.DAMAGED) {
			if(LithographyRecipes.isEtchable(kind, meta)) return "lithography.next.etch";
			if(phase == PHASE_CLEAN && layers == kind.getLayers()) return kind.getLowerKind() != null ? "lithography.next.damagedFinishedLower" : "lithography.next.damagedFinished";
			return "lithography.next.scrap";
		}
		if(LithographyRecipes.isDiceable(meta)) return "lithography.next.dice";
		if(phase == PHASE_CLEAN && layers == 0 && kind.needsImplantation()) return "lithography.next.implant";
		if(LithographyRecipes.isCoatable(meta)) return "lithography.next.coat";
		if(phase == PHASE_COATED) return "lithography.next.expose";
		if(phase == PHASE_EXPOSED) return "lithography.next.etch";
		return null;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void getSubItems(Item item, CreativeTabs tab, List list) {
		for(CrystalKind kind : CrystalKind.values()) if(ElectronicsConfig.cursedChips || !kind.isCursed()) list.add(make(kind, 0, PHASE_CLEAN, ChipQuality.NONE));
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerIcons(IIconRegister reg) {
		this.phaseIcons = new IIcon[] {
				reg.registerIcon(RefStrings.MODID + ":litho_wafer_clean"),
				reg.registerIcon(RefStrings.MODID + ":litho_wafer_coated"),
				reg.registerIcon(RefStrings.MODID + ":litho_wafer_exposed"),
				reg.registerIcon(RefStrings.MODID + ":litho_wafer_implanted")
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

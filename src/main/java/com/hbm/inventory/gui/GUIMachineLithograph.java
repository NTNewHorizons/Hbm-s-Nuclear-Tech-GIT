package com.hbm.inventory.gui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.container.ContainerMachineLithograph;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;
import com.hbm.lib.RefStrings;
import com.hbm.module.machine.ModuleMachineBase;
import com.hbm.tileentity.machine.TileEntityMachineLithograph;
import com.hbm.tileentity.machine.TileEntityMachineLithograph.Exposure;
import com.hbm.util.BobMathUtil;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;

/**
 * Built on the chemical plant GUI (texture derived from gui_chemplant.png): coolant tanks on the left and right,
 * the beam screen where the extra input tanks were, the quality gauges where the extra output tanks were,
 * recipe selector and photomask at the bottom.
 */
public class GUIMachineLithograph extends GuiInfoContainerProcessor {

	private static final ResourceLocation texture = new ResourceLocation(RefStrings.MODID + ":textures/gui/processing/gui_lithograph.png");
	private final TileEntityMachineLithograph litho;

	public GUIMachineLithograph(InventoryPlayer invPlayer, TileEntityMachineLithograph te) {
		super(new ContainerMachineLithograph(invPlayer, te));
		this.litho = te;
		this.processorModule = new ModuleMachineBase[] {te.module};
		this.xSize = 176;
		this.ySize = 256;
	}

	@Override public int[][] getSelectorPositions() { return new int[][] {{7, 125, TileEntityMachineLithograph.SLOT_MASK}}; }
	@Override public IControlReceiver getControlReceiver() { return this.litho; }
	@Override public ResourceLocation getTexture() { return texture; }

	private boolean cursed() {
		return litho.activeKind == CrystalKind.DIGAMMA.ordinal();
	}

	private static String pct(double d) {
		return String.format(Locale.US, Math.abs(d) < 10 ? "%.1f" : "%.0f", d);
	}

	private static String signed(double d) {
		return (d >= 0 ? "+" : "") + pct(d);
	}

	private static String factor(double d) {
		return String.format(Locale.US, "%.2f", d);
	}

	/** Output slots and where they are, for the hints and the "no room" marker */
	private static final int[][] OUTPUTS = {
			{TileEntityMachineLithograph.SLOT_OUT_PERFECT, 62, 99},
			{TileEntityMachineLithograph.SLOT_OUT, 80, 99},
			{TileEntityMachineLithograph.SLOT_OUT_DAMAGED, 98, 99},
			{TileEntityMachineLithograph.SLOT_OUT_SCRAP, 116, 99}
	};

	private String slotKey(int slot) {
		if(slot == TileEntityMachineLithograph.SLOT_OUT_PERFECT) return cursed() ? "cursed" : "perfect";
		if(slot == TileEntityMachineLithograph.SLOT_OUT) return "normal";
		if(slot == TileEntityMachineLithograph.SLOT_OUT_DAMAGED) return "damaged";
		return "scrap";
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float f) {
		super.drawScreen(mouseX, mouseY, f);

		Exposure exposure = litho.getShownExposure();

		litho.coolantIn.renderTankInfo(this, mouseX, mouseY, guiLeft + 8, guiTop + 18, 16, 34);
		litho.coolantOut.renderTankInfo(this, mouseX, mouseY, guiLeft + 80, guiTop + 18, 16, 34);
		this.drawElectricityInfo(this, mouseX, mouseY, guiLeft + 152, guiTop + 18, 16, 61, litho.power, litho.maxPower);

		// beam screen: status, beam, layer, maturity
		List<String> screen = new ArrayList<>();
		screen.add((litho.status == TileEntityMachineLithograph.STATUS_RUNNING ? EnumChatFormatting.GREEN : EnumChatFormatting.YELLOW) + I18nUtil.resolveKey("lithography.status." + litho.status));
		if(litho.blockedSlot >= 0) {
			screen.add(EnumChatFormatting.RED + I18nUtil.resolveKey("lithography.gui.blocked", I18nUtil.resolveKeyArray("lithography.slot." + slotKey(litho.blockedSlot))[0]));
			screen.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.reserve"));
		}
		screen.add(litho.hasBeamClient() ? litho.beam.textColor + I18nUtil.resolveKey(litho.beam.name) : EnumChatFormatting.RED + I18nUtil.resolveKey("lithography.status.2"));
		screen.add(litho.waferLayer >= 0 ? I18nUtil.resolveKey("lithography.gui.layer", litho.waferLayer + 1, litho.waferLayers) : "-");
		if(litho.maturityKind >= 0 && litho.maturity > 0) {
			String kind = I18nUtil.resolveKey(CrystalKind.byOrdinal(litho.maturityKind).getUnlocalized());
			if(litho.activeKind < 0 || litho.activeKind == litho.maturityKind) {
				screen.add(I18nUtil.resolveKey("lithography.gui.maturity", litho.maturity, TileEntityMachineLithograph.MATURITY_CAP, kind, litho.maturity * 50 / TileEntityMachineLithograph.MATURITY_CAP));
			} else {
				screen.add(EnumChatFormatting.GOLD + I18nUtil.resolveKey("lithography.gui.maturityOther", litho.maturity, kind));
			}
		}
		screen.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.maturityDesc"));
		this.drawCustomInfoStat(mouseX, mouseY, guiLeft + 26, guiTop + 18, 34, 34, mouseX, mouseY, screen.toArray(new String[0]));

		// quality gauges, shift for where the numbers come from
		List<String> gauges = new ArrayList<>();
		if(exposure == null) {
			gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.levers"));
		} else {
			gauges.add(cursed()
					? I18nUtil.resolveKey("lithography.gui.chancesCursed", pct(100 - exposure.damaged), pct(exposure.damaged))
					: I18nUtil.resolveKey("lithography.gui.chances", pct(exposure.perfect), pct(100 - exposure.perfect - exposure.damaged), pct(exposure.damaged)));
			if(Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)) {
				CrystalKind kind = exposure.kind;
				gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.base", I18nUtil.resolveKey(kind.getUnlocalized()), kind.basePerfect, kind.baseDamaged));
				gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.coolant", signed(exposure.coolantPerfect), signed(exposure.coolantDamaged)));
				if(exposure.overdriveDamaged > 0) gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.overdrive", signed(exposure.overdriveDamaged)));
				if(exposure.speedFactor != 1D) gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.speed", factor(exposure.speedFactor)));
				if(exposure.modeFactor != 1D) gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.mode", factor(exposure.modeFactor)));
				if(exposure.effectFactor != 1D) gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.effect", factor(exposure.effectFactor)));
				if(exposure.maturityFactor != 1D) gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.maturity", factor(exposure.maturityFactor)));
				double ticks = exposure.getTicks();
				gauges.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("lithography.gui.b.time", String.format(Locale.US, "%.1f", ticks / 20D), BobMathUtil.getShortNumber(exposure.consumption), BobMathUtil.getShortNumber((long) (exposure.consumption * Math.ceil(ticks)))));
				gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.b.fel"));
			} else {
				gauges.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.levers"));
				gauges.add(EnumChatFormatting.DARK_GRAY + I18nUtil.resolveKey("lithography.gui.shift"));
			}
		}
		this.drawCustomInfoStat(mouseX, mouseY, guiLeft + 98, guiTop + 18, 34, 34, mouseX, mouseY, gauges.toArray(new String[0]));

		// what every empty slot is for
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_IN, 8, 99, "in");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_MASK, 35, 126, "mask");
		for(int[] out : OUTPUTS) hint(mouseX, mouseY, out[0], out[1], out[2], slotKey(out[0]));
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_COOLANT_IN_FILL, 8, 54, "coolantIn");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_COOLANT_IN_EMPTY, 8, 72, "emptied");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_COOLANT_OUT_FILL, 80, 54, "coolantOut");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_COOLANT_OUT_EMPTY, 80, 72, "filled");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_BATTERY, 152, 81, "battery");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_UPGRADE_1, 152, 108, "upgrade");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_UPGRADE_2, 152, 126, "upgrade");
	}

	private void hint(int mouseX, int mouseY, int slot, int x, int y, String key) {
		if(litho.getStackInSlot(slot) != null || this.mc.thePlayer.inventory.getItemStack() != null) return;
		String[] lines = I18nUtil.resolveKeyArray("lithography.slot." + key);
		for(int i = 0; i < lines.length; i++) lines[i] = (i == 0 ? EnumChatFormatting.YELLOW : EnumChatFormatting.GRAY) + lines[i];
		this.drawCustomInfoStat(mouseX, mouseY, guiLeft + x, guiTop + y, 16, 16, mouseX, mouseY, lines);
	}

	@Override
	protected void drawGuiContainerForegroundLayer(int i, int j) {
		String name = this.litho.hasCustomInventoryName() ? this.litho.getInventoryName() : I18nUtil.resolveKey(this.litho.getInventoryName());
		this.fontRendererObj.drawString(name, 70 - this.fontRendererObj.getStringWidth(name) / 2, 6, 4210752);
		this.fontRendererObj.drawString(I18nUtil.resolveKey("container.inventory"), 8, this.ySize - 96 + 2, 4210752);
	}

	@Override
	protected void drawGuiContainerBackgroundLayer(float partial, int mouseX, int mouseY) {
		GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
		Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
		drawTexturedModalRect(guiLeft, guiTop, 0, 0, xSize, ySize);

		int p = (int) (litho.power * 61 / Math.max(1, litho.maxPower));
		drawTexturedModalRect(guiLeft + 152, guiTop + 79 - p, 176, 61 - p, 16, p);

		if(litho.module.progress > 0) {
			int j = (int) Math.ceil(70 * litho.module.progress);
			drawTexturedModalRect(guiLeft + 62, guiTop + 126, 176, 61, j, 16);
		}

		Exposure exposure = litho.getShownExposure();
		// the real consumption depends on the wafer and the upgrades, not on the recipe's logic crystal value
		this.renderStandardLEDs(litho.module.didProcess, litho.module.getRecipe() != null, exposure != null && litho.power >= exposure.consumption, 51, 121, 195, 0);
		this.renderRecipeIcons();

		litho.coolantIn.renderTank(guiLeft + 8, guiTop + 52, this.zLevel, 16, 34);
		litho.coolantOut.renderTank(guiLeft + 80, guiTop + 52, this.zLevel, 16, 34);

		// the output slot that keeps the machine from starting
		for(int[] out : OUTPUTS) if(out[0] == litho.blockedSlot) drawRect(guiLeft + out[1], guiTop + out[2], guiLeft + out[1] + 16, guiTop + out[2] + 16, 0x80FF0000);

		// quality gauges: perfect (or cursed) left, damaged right
		if(exposure != null) {
			double good = cursed() ? 100 - exposure.damaged : exposure.perfect;
			int goodH = Math.min(34, (int) Math.ceil(good * 34 / 100D));
			int badH = Math.min(34, (int) Math.ceil(exposure.damaged * 34 / 100D));
			if(goodH > 0) drawRect(guiLeft + 98, guiTop + 52 - goodH, guiLeft + 114, guiTop + 52, cursed() ? 0xFF8B0000 : 0xFF40E0E0);
			if(badH > 0) drawRect(guiLeft + 116, guiTop + 52 - badH, guiLeft + 132, guiTop + 52, 0xFFC02020);
		}

		// beam screen
		if(litho.hasBeamClient() && litho.beam != EnumWavelengths.NULL) {
			int color = litho.beam != EnumWavelengths.VISIBLE ? litho.beam.guiColor : Color.HSBtoRGB(litho.getWorldObj().getTotalWorldTime() / 50.0F, 0.5F, 1F) & 0xFFFFFF;
			float freq = 0.15F * (float) Math.pow(1.4, litho.beam.ordinal());
			drawWave(27, 35, 12, 32, 1F, freq, color, 2F, litho.getWorldObj().getTotalWorldTime());
		}
	}
}

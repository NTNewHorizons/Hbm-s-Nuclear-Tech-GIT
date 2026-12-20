package com.hbm.inventory.gui;

import java.awt.Color;

import org.lwjgl.opengl.GL11;

import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.container.ContainerMachineLithograph;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;
import com.hbm.lib.RefStrings;
import com.hbm.module.machine.ModuleMachineBase;
import com.hbm.tileentity.machine.TileEntityMachineLithograph;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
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

	@Override
	public void drawScreen(int mouseX, int mouseY, float f) {
		super.drawScreen(mouseX, mouseY, f);

		litho.coolantIn.renderTankInfo(this, mouseX, mouseY, guiLeft + 8, guiTop + 18, 16, 34);
		litho.coolantOut.renderTankInfo(this, mouseX, mouseY, guiLeft + 80, guiTop + 18, 16, 34);
		this.drawElectricityInfo(this, mouseX, mouseY, guiLeft + 152, guiTop + 18, 16, 61, litho.power, litho.maxPower);

		// beam screen: status, beam, layer, maturity
		String beam = litho.hasBeamClient() ? litho.beam.textColor + I18nUtil.resolveKey(litho.beam.name) : EnumChatFormatting.RED + I18nUtil.resolveKey("lithography.status.2");
		String layer = litho.waferLayer >= 0 ? I18nUtil.resolveKey("lithography.gui.layer", litho.waferLayer + 1, litho.waferLayers) : "-";
		this.drawCustomInfoStat(mouseX, mouseY, guiLeft + 26, guiTop + 18, 34, 34, mouseX, mouseY,
				(litho.status == TileEntityMachineLithograph.STATUS_RUNNING ? EnumChatFormatting.GREEN : EnumChatFormatting.YELLOW) + I18nUtil.resolveKey("lithography.status." + litho.status),
				beam, layer,
				I18nUtil.resolveKey("lithography.gui.maturity", litho.maturity, TileEntityMachineLithograph.MATURITY_CAP, litho.maturity * 50 / TileEntityMachineLithograph.MATURITY_CAP),
				EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.maturityDesc"));

		// quality gauges
		String chances = cursed()
				? I18nUtil.resolveKey("lithography.gui.chancesCursed", 100 - litho.damagedChance, litho.damagedChance)
				: I18nUtil.resolveKey("lithography.gui.chances", litho.perfectChance, 100 - litho.perfectChance - litho.damagedChance, litho.damagedChance);
		this.drawCustomInfoStat(mouseX, mouseY, guiLeft + 98, guiTop + 18, 34, 34, mouseX, mouseY,
				chances, EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.gui.levers"));

		// what every empty slot is for
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_IN, 8, 99, "in");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_MASK, 35, 126, "mask");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_OUT_PERFECT, 62, 99, cursed() ? "cursed" : "perfect");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_OUT, 80, 99, "normal");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_OUT_DAMAGED, 98, 99, "damaged");
		hint(mouseX, mouseY, TileEntityMachineLithograph.SLOT_OUT_SCRAP, 116, 99, "scrap");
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

		if(litho.progress > 0) {
			int j = (int) Math.ceil(70 * litho.progress);
			drawTexturedModalRect(guiLeft + 62, guiTop + 126, 176, 61, j, 16);
		}

		GenericRecipe recipe = litho.module.getRecipe();
		this.renderStandardLEDs(litho.didProcess, recipe, litho.power, 51, 121, 195, 0);
		this.renderRecipeIcons();

		litho.coolantIn.renderTank(guiLeft + 8, guiTop + 52, this.zLevel, 16, 34);
		litho.coolantOut.renderTank(guiLeft + 80, guiTop + 52, this.zLevel, 16, 34);

		// quality gauges: perfect (or cursed) left, damaged right
		int good = cursed() ? 100 - litho.damagedChance : litho.perfectChance;
		int goodH = Math.min(34, (int) Math.ceil(good * 34 / 100D));
		int badH = Math.min(34, (int) Math.ceil(litho.damagedChance * 34 / 100D));
		if(goodH > 0) drawRect(guiLeft + 98, guiTop + 52 - goodH, guiLeft + 114, guiTop + 52, cursed() ? 0xFF8B0000 : 0xFF40E0E0);
		if(badH > 0) drawRect(guiLeft + 116, guiTop + 52 - badH, guiLeft + 132, guiTop + 52, 0xFFC02020);

		// beam screen
		if(litho.hasBeamClient() && litho.beam != EnumWavelengths.NULL) {
			int color = litho.beam != EnumWavelengths.VISIBLE ? litho.beam.guiColor : Color.HSBtoRGB(litho.getWorldObj().getTotalWorldTime() / 50.0F, 0.5F, 1F) & 0xFFFFFF;
			float freq = 0.15F * (float) Math.pow(1.4, litho.beam.ordinal());
			drawWave(27, 35, 12, 32, freq, color);
		}
	}

	private void drawWave(int x, int y, int height, int width, float freq, int color) {
		float scale = height / 2F;
		float offset = (float) (litho.getWorldObj().getTotalWorldTime() % 1000);
		GL11.glPushMatrix();
		GL11.glDisable(GL11.GL_TEXTURE_2D);
		GL11.glDisable(GL11.GL_LIGHTING);
		GL11.glLineWidth(2F);
		Tessellator tess = Tessellator.instance;
		tess.startDrawing(GL11.GL_LINE_STRIP);
		tess.setColorOpaque_I(color);
		for(int i = 0; i <= width; i++) {
			double dy = scale * Math.sin(freq * (i + offset));
			tess.addVertex(guiLeft + x + i, guiTop + y + dy, this.zLevel);
		}
		tess.draw();
		GL11.glEnable(GL11.GL_TEXTURE_2D);
		GL11.glPopMatrix();
	}
}

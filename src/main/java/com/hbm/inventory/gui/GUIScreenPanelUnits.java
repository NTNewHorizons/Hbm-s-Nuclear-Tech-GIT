package com.hbm.inventory.gui;

import java.util.Arrays;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.hbm.lib.RefStrings;
import com.hbm.packet.PacketDispatcher;
import com.hbm.packet.toserver.NBTControlPacket;
import com.hbm.tileentity.machine.rbmk.IPanelUnits;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;

/** Settings for panels with several identical controls, one tab per control. Also saves when closed. */
@SideOnly(Side.CLIENT)
public class GUIScreenPanelUnits extends GuiScreen {

	public static final ResourceLocation texture = new ResourceLocation(RefStrings.MODID + ":textures/gui/machine/gui_rbmk_units.png");

	protected static final int HEADER = 46;
	protected static final int ROW = 18;

	protected final TileEntity tile;
	protected final IPanelUnits panel;
	protected final NBTTagCompound settings = new NBTTagCompound();
	protected final String[] fields;
	protected final String[] toggles;
	protected GuiTextField[] inputs;
	protected int unit;
	protected final int xSize = 256;
	protected final int ySize;
	protected int guiLeft;
	protected int guiTop;

	public GUIScreenPanelUnits(TileEntity tile, IPanelUnits panel) {
		this.tile = tile;
		this.panel = panel;
		this.fields = panel.getTextFields();
		this.toggles = panel.getToggles();
		this.ySize = HEADER + fields.length * ROW + 9;
		panel.writeSettings(settings);
	}

	@Override
	public void initGui() {
		super.initGui();
		Keyboard.enableRepeatEvents(true);
		this.guiLeft = (this.width - this.xSize) / 2;
		this.guiTop = (this.height - this.ySize) / 2;
		if(inputs != null) this.storeUnit();
		this.loadUnit();
	}

	protected void loadUnit() {
		this.inputs = new GuiTextField[fields.length];
		for(int i = 0; i < fields.length; i++) {
			this.inputs[i] = new GuiTextField(this.fontRendererObj, guiLeft + 104, guiTop + HEADER + 5 + i * ROW, 140, 14);
			GUIScreenRBMKKeyPad.setupTextFieldStandard(inputs[i], fields[i].equals("rtty") || fields[i].equals("feedback") ? GUIScreenRadioTorch.MAX_CHAN_LENGTH : 32, settings.getString(fields[i] + unit));
		}
	}

	protected void storeUnit() {
		for(int i = 0; i < fields.length; i++) settings.setString(fields[i] + unit, inputs[i].getText());
	}

	protected void save() {
		this.storeUnit();
		settings.setBoolean("settings", true);
		PacketDispatcher.wrapper.sendToServer(new NBTControlPacket(settings, tile.xCoord, tile.yCoord, tile.zCoord));
	}

	private int getToggleX(int i) {
		return guiLeft + 104 + i * 20;
	}

	private boolean isOver(int mouseX, int mouseY, int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float f) {
		this.drawDefaultBackground();
		GL11.glDisable(GL11.GL_LIGHTING);
		GL11.glColor4f(1F, 1F, 1F, 1F);
		mc.getTextureManager().bindTexture(texture);

		drawTexturedModalRect(guiLeft, guiTop, 0, 0, xSize, HEADER);
		for(int i = 0; i < fields.length; i++) drawTexturedModalRect(guiLeft, guiTop + HEADER + i * ROW, 0, HEADER, xSize, ROW);
		drawTexturedModalRect(guiLeft, guiTop + ySize - 9, 0, HEADER + ROW, xSize, 9);

		for(int i = 0; i < panel.getUnitCount(); i++) drawTexturedModalRect(guiLeft + 7 + i * 20, guiTop + 21, i * 18, i == unit ? 188 : 170, 18, 18);
		for(int i = 0; i < toggles.length; i++) {
			boolean on = settings.getBoolean(toggles[i] + unit);
			if(toggles[i].equals("active")) drawTexturedModalRect(getToggleX(i) + 1, guiTop + 22, 80, on ? 188 : 170, 16, 16);
			else drawTexturedModalRect(getToggleX(i), guiTop + 21, 100, on ? 188 : 170, 18, 18);
		}

		String name = tile.getBlockType().getLocalizedName();
		this.fontRendererObj.drawString(name, guiLeft + xSize / 2 - fontRendererObj.getStringWidth(name) / 2, guiTop + 6, 4210752);
		for(int i = 0; i < fields.length; i++) {
			this.fontRendererObj.drawString(fontRendererObj.trimStringToWidth(I18nUtil.resolveKey("gui.panelUnits." + fields[i]), 86), guiLeft + 11, guiTop + HEADER + 5 + i * ROW, 0x00ff00);
			this.inputs[i].drawTextBox();
		}

		for(int i = 0; i < fields.length; i++) {
			if(!isOver(mouseX, mouseY, guiLeft + 7, guiTop + HEADER + i * ROW, 92, ROW)) continue;
			String key = "gui.panelUnits." + fields[i] + ".desc";
			String text = I18nUtil.resolveKey(key);
			if(!text.equals(key)) this.drawHoveringText(Arrays.asList(text.split("\\|")), mouseX, mouseY, fontRendererObj);
		}
		for(int i = 0; i < toggles.length; i++) {
			if(isOver(mouseX, mouseY, getToggleX(i), guiTop + 21, 18, 18)) this.drawHoveringText(Arrays.asList(I18nUtil.resolveKey("gui.panelUnits." + toggles[i])), mouseX, mouseY, fontRendererObj);
		}
	}

	private void click(float pitch) {
		mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), pitch));
	}

	@Override
	protected void mouseClicked(int x, int y, int button) {
		super.mouseClicked(x, y, button);

		for(int i = 0; i < panel.getUnitCount(); i++) {
			if(i == unit || !isOver(x, y, guiLeft + 7 + i * 20, guiTop + 21, 18, 18)) continue;
			this.storeUnit();
			this.unit = i;
			this.loadUnit();
			this.click(1F);
			return;
		}

		for(int i = 0; i < toggles.length; i++) {
			if(!isOver(x, y, getToggleX(i), guiTop + 21, 18, 18)) continue;
			boolean on = !settings.getBoolean(toggles[i] + unit);
			settings.setBoolean(toggles[i] + unit, on);
			this.click(on ? 0.75F : 0.5F);
			return;
		}

		if(isOver(x, y, guiLeft + 230, guiTop + 21, 18, 18)) {
			this.click(1F);
			this.save();
			return;
		}

		for(GuiTextField input : inputs) input.mouseClicked(x, y, button);
	}

	@Override
	protected void keyTyped(char c, int key) {
		if(key == Keyboard.KEY_TAB) {
			int focused = -1;
			for(int i = 0; i < inputs.length; i++) if(inputs[i].isFocused()) focused = i;
			for(int i = 0; i < inputs.length; i++) inputs[i].setFocused(i == (focused + 1) % inputs.length);
			return;
		}
		for(GuiTextField input : inputs) if(input.textboxKeyTyped(c, key)) return;
		if(key == 1 || key == this.mc.gameSettings.keyBindInventory.getKeyCode()) {
			this.mc.displayGuiScreen(null);
			this.mc.setIngameFocus();
		}
	}

	@Override
	public void onGuiClosed() {
		Keyboard.enableRepeatEvents(false);
		this.save();
	}

	@Override public boolean doesGuiPauseGame() { return false; }
}

package com.hbm.inventory.gui;

import java.util.Arrays;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.hbm.packet.PacketDispatcher;
import com.hbm.packet.toserver.NBTControlPacket;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKPanelBase;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;

@SideOnly(Side.CLIENT)
public class GUIPanelTilt extends GuiScreen {

	private static final int[] STEPS = {-15, -5, -1, 1, 5, 15};
	private static final int[] PRESETS = {-30, 0, 30, 60, 90};

	protected final TileEntityRBMKPanelBase panel;
	protected final int xSize = 176;
	protected final int ySize = 84;
	protected int guiLeft;
	protected int guiTop;
	protected GuiTextField angle;

	public GUIPanelTilt(TileEntityRBMKPanelBase panel) {
		this.panel = panel;
	}

	@Override
	public void initGui() {
		super.initGui();
		Keyboard.enableRepeatEvents(true);
		this.guiLeft = (this.width - this.xSize) / 2;
		this.guiTop = (this.height - this.ySize) / 2;
		this.angle = new GuiTextField(this.fontRendererObj, guiLeft + 61, guiTop + 25, 46, 14);
		GUIScreenRBMKKeyPad.setupTextFieldStandard(angle, 3, "" + panel.getTilt());
		this.angle.setFocused(true);
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float f) {
		this.drawDefaultBackground();
		GL11.glDisable(GL11.GL_LIGHTING);
		GL11.glColor4f(1F, 1F, 1F, 1F);
		mc.getTextureManager().bindTexture(GUIScreenPanelUnits.texture);
		drawTexturedModalRect(guiLeft, guiTop, 0, 80, xSize, ySize);
		this.drawPicture();

		String name = I18nUtil.resolveKey("gui.panelTilt.title");
		this.fontRendererObj.drawString(name, guiLeft + xSize / 2 - fontRendererObj.getStringWidth(name) / 2, guiTop + 6, 4210752);
		this.angle.drawTextBox();

		if(mouseX >= guiLeft + 7 && mouseX < guiLeft + 51 && mouseY >= guiTop + 20 && mouseY < guiTop + 76) {
			this.drawHoveringText(Arrays.asList(I18nUtil.resolveKey("gui.panelTilt.info")), mouseX, mouseY, fontRendererObj);
		}
	}

	/** Side view of the panel, the player stands on the left */
	private void drawPicture() {
		double x = guiLeft + 30, y = guiTop + 48;
		double rad = Math.toRadians(getAngle());
		double dX = Math.sin(rad) * 15D, dY = -Math.cos(rad) * 15D;
		double nX = -Math.cos(rad), nY = -Math.sin(rad);

		GL11.glDisable(GL11.GL_TEXTURE_2D);
		GL11.glLineWidth(2F);
		Tessellator tess = Tessellator.instance;
		tess.startDrawing(GL11.GL_LINES);
		tess.setColorOpaque_I(0x2a7a2a);
		tess.addVertex(x, y - 20, this.zLevel); tess.addVertex(x, y + 20, this.zLevel);
		tess.addVertex(x - 17, y, this.zLevel); tess.addVertex(x + 17, y, this.zLevel);
		tess.setColorOpaque_I(0x00ff00);
		tess.addVertex(x - dX, y - dY, this.zLevel); tess.addVertex(x + dX, y + dY, this.zLevel);
		// the side with the controls
		tess.addVertex(x, y, this.zLevel); tess.addVertex(x + nX * 7, y + nY * 7, this.zLevel);
		tess.draw();
		GL11.glColor4f(1F, 1F, 1F, 1F);
		GL11.glEnable(GL11.GL_TEXTURE_2D);
	}

	private int getAngle() {
		try { return MathHelper.clamp_int(Integer.parseInt(this.angle.getText()), -90, 90); } catch(NumberFormatException ex) { return panel.getTilt(); }
	}

	private void send(int value) {
		NBTTagCompound data = new NBTTagCompound();
		data.setInteger("panelTilt", value);
		PacketDispatcher.wrapper.sendToServer(new NBTControlPacket(data, panel.xCoord, panel.yCoord, panel.zCoord));
	}

	private void setAngle(int value) {
		value = MathHelper.clamp_int(value, -90, 90);
		mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
		this.angle.setText("" + value);
		this.send(value);
	}

	@Override
	protected void mouseClicked(int x, int y, int button) {
		super.mouseClicked(x, y, button);
		this.angle.mouseClicked(x, y, button);

		for(int i = 0; i < STEPS.length; i++) {
			int left = guiLeft + 56 + i * 19;
			if(x >= left && x < left + 18 && y >= guiTop + 41 && y < guiTop + 58) this.setAngle(getAngle() + STEPS[i]);
		}
		for(int i = 0; i < PRESETS.length; i++) {
			int left = guiLeft + 56 + i * 23;
			if(x >= left && x < left + 21 && y >= guiTop + 59 && y < guiTop + 76) this.setAngle(PRESETS[i]);
		}
	}

	@Override
	protected void keyTyped(char c, int key) {
		if(key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
			this.mc.displayGuiScreen(null);
			this.mc.setIngameFocus();
			return;
		}
		if(this.angle.textboxKeyTyped(c, key)) return;
		if(key == 1 || key == this.mc.gameSettings.keyBindInventory.getKeyCode()) {
			this.mc.displayGuiScreen(null);
			this.mc.setIngameFocus();
		}
	}

	@Override
	public void onGuiClosed() {
		Keyboard.enableRepeatEvents(false);
		if(getAngle() != panel.getTilt()) this.send(getAngle());
	}

	@Override public boolean doesGuiPauseGame() { return false; }
}

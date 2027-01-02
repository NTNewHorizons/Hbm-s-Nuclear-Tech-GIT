package com.hbm.inventory.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.gui.element.GUIElements;
import com.hbm.lib.RefStrings;
import com.hbm.packet.PacketDispatcher;
import com.hbm.packet.toserver.NBTControlPacket;
import com.hbm.tileentity.machine.TileEntityChungus;
import com.hbm.util.BobMathUtil;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;

@SideOnly(Side.CLIENT)
public class GUIChungus extends GuiScreen {

	private static final ResourceLocation texture = new ResourceLocation(RefStrings.MODID + ":textures/gui/generators/gui_leviathan.png");

	protected static final int RAIL_TOP = 17;
	protected static final int RAIL_LENGTH = 60;
	protected static final int VALVE_X = 36;
	protected static final int BYPASS_X = 169;

	protected final int xSize = 236;
	protected final int ySize = 195;
	protected int guiLeft;
	protected int guiTop;

	protected final TileEntityChungus turbine;

	// what the commands are sent to, either the turbine or a control panel that is linked to it
	protected final IControlReceiver receiver;
	protected final int receiverX;
	protected final int receiverY;
	protected final int receiverZ;

	/** Name of the valve that is being dragged */
	protected String dragged;
	protected double dragValue;
	protected int pressTimer;
	protected double phase;
	protected double lastPhase;

	public GUIChungus(TileEntityChungus turbine) {
		this(turbine, turbine, turbine.xCoord, turbine.yCoord, turbine.zCoord);
	}

	public GUIChungus(TileEntityChungus turbine, IControlReceiver receiver, int x, int y, int z) {
		this.turbine = turbine;
		this.receiver = receiver;
		this.receiverX = x;
		this.receiverY = y;
		this.receiverZ = z;
		this.phase = this.lastPhase = turbine.phase;
	}

	@Override
	public void initGui() {
		super.initGui();
		this.guiLeft = (this.width - this.xSize) / 2;
		this.guiTop = (this.height - this.ySize) / 2;
	}

	@Override
	public void updateScreen() {
		super.updateScreen();

		if(turbine.damaged || !receiver.hasPermission(mc.thePlayer) || !mc.thePlayer.isEntityAlive()) {
			mc.thePlayer.closeScreen();
			return;
		}

		if(pressTimer > 0) pressTimer--;
		this.lastPhase = this.phase;
		this.phase += MathHelper.wrapAngleTo180_double((turbine.synced ? 0D : turbine.phase) - phase) * 0.6D;
	}

	/// INPUT ///

	protected boolean isOver(int mouseX, int mouseY, int x, int y, int w, int h) {
		return mouseX >= guiLeft + x && mouseX < guiLeft + x + w && mouseY >= guiTop + y && mouseY < guiTop + y + h;
	}

	protected String getValveAt(int mouseX, int mouseY) {
		if(isOver(mouseX, mouseY, VALVE_X - 6, RAIL_TOP - 3, 26, 85)) return "valve";
		if(isOver(mouseX, mouseY, BYPASS_X - 6, RAIL_TOP - 3, 26, 85)) return "bypass";
		return null;
	}

	protected void send(NBTTagCompound data) {
		PacketDispatcher.wrapper.sendToServer(new NBTControlPacket(data, receiverX, receiverY, receiverZ));
	}

	protected void press(String command, boolean value) {
		mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
		NBTTagCompound data = new NBTTagCompound();
		data.setBoolean(command, value);
		this.send(data);
	}

	protected void drag(int mouseY) {
		double value = MathHelper.clamp_double(Math.round((guiTop + RAIL_TOP + RAIL_LENGTH - 3 - mouseY) * 100D / (RAIL_LENGTH - 6)), 0D, 100D);
		if(value == dragValue) return;
		this.dragValue = value;
		NBTTagCompound data = new NBTTagCompound();
		data.setDouble("set" + dragged, value);
		this.send(data);
	}

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int button) {
		super.mouseClicked(mouseX, mouseY, button);

		String valve = getValveAt(mouseX, mouseY);
		if(valve != null && mouseY < guiTop + RAIL_TOP + RAIL_LENGTH + 3) {
			this.dragged = valve;
			this.dragValue = -1;
			this.drag(mouseY);
			return;
		}

		if(isOver(mouseX, mouseY, 114, 83, 28, 13)) this.press("sync", true);
		else if(isOver(mouseX, mouseY, 67, 83, 28, 13) && turbine.tripped) this.press("reset", true);
		else if(isOver(mouseX, mouseY, 207, 156, 21, 21)) {
			this.press("trip", true);
			this.pressTimer = 4;
		}
		else if(isOver(mouseX, mouseY, 6, 152, 20, 40) && turbine.autoLevel > 0) this.press("auto", !turbine.auto);
		else if(isOver(mouseX, mouseY, 30, 152, 20, 40)) this.press("autoBypass", !turbine.autoBypass);
		else if(isOver(mouseX, mouseY, 54, 152, 20, 40)) this.press("autoTrip", !turbine.autoTrip);
	}

	@Override
	protected void mouseClickMove(int mouseX, int mouseY, int button, long time) {
		super.mouseClickMove(mouseX, mouseY, button, time);
		if(dragged != null) this.drag(mouseY);
	}

	@Override
	protected void mouseMovedOrUp(int mouseX, int mouseY, int button) {
		super.mouseMovedOrUp(mouseX, mouseY, button);
		if(button >= 0) this.dragged = null;
	}

	@Override
	public void handleMouseInput() {
		super.handleMouseInput();
		int scroll = Mouse.getEventDWheel();
		if(scroll == 0) return;

		String valve = getValveAt(Mouse.getEventX() * this.width / this.mc.displayWidth, this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1);
		if(valve == null) return;
		NBTTagCompound data = new NBTTagCompound();
		data.setDouble(valve, (isShiftKeyDown() ? 0.1D : 1D) * Integer.signum(scroll));
		this.send(data);
	}

	@Override
	protected void keyTyped(char typedChar, int keyCode) {
		if(keyCode == 1 || keyCode == this.mc.gameSettings.keyBindInventory.getKeyCode()) this.mc.thePlayer.closeScreen();
	}

	/// DRAWING ///

	@Override
	public void drawScreen(int mouseX, int mouseY, float interp) {
		this.drawDefaultBackground();
		GL11.glDisable(GL11.GL_LIGHTING);
		this.drawBackground(interp);
		this.drawLabels();

		List<String> tooltip = getTooltip(mouseX, mouseY);
		if(!tooltip.isEmpty()) this.drawHoveringText(tooltip, mouseX, mouseY, fontRendererObj);
	}

	protected void drawBackground(float interp) {
		GL11.glColor4f(1F, 1F, 1F, 1F);
		mc.getTextureManager().bindTexture(texture);
		drawTexturedModalRect(guiLeft, guiTop, 0, 0, xSize, ySize);

		boolean blink = System.currentTimeMillis() % 1000 < 500;
		boolean canSync = turbine.canSync();

		GUIElements.drawSmoothTextureModalCircle(guiLeft + 57, guiTop + 16, this.zLevel, 0, 200, 48, 48, turbine.rpm / 4000D);
		drawTexturedModalRect(guiLeft + 73, guiTop + 32, turbine.synced ? 80 : turbine.rpm >= 10D && !turbine.tripped ? 64 : 48, 208, 16, 16);
		drawDigits(68, 65, 4, "" + Math.round(turbine.rpm));
		drawDigits(34, 85, 3, getPercent(turbine.valve));
		drawDigits(167, 85, 3, getPercent(turbine.bypass));
		drawDigits(110, 145, 7, turbine.powerBuffer > 9999999 ? BobMathUtil.getShortNumber(turbine.powerBuffer).replaceAll("[^0-9.]", "") : "" + turbine.powerBuffer);

		drawHandle(VALVE_X, turbine.valve, "valve".equals(dragged) ? dragValue : turbine.valveTarget);
		drawHandle(BYPASS_X, turbine.bypass, "bypass".equals(dragged) ? dragValue : turbine.bypassTarget);

		if(turbine.synced) drawTexturedModalRect(guiLeft + 123, guiTop + 62, 200, 200, 10, 10);
		else if(canSync && blink) drawTexturedModalRect(guiLeft + 123, guiTop + 62, 210, 200, 10, 10);
		drawTexturedModalRect(guiLeft + 114, guiTop + 83, canSync ? 125 : 155, 200, 28, 13);
		drawTexturedModalRect(guiLeft + 67, guiTop + 83, turbine.tripped ? 125 : 155, 214, 28, 13);

		boolean waiting = turbine.auto && !turbine.synced && turbine.autoRemaining < 0;
		drawSwitch(0, turbine.auto, waiting);
		drawSwitch(1, turbine.autoBypass, turbine.isBypassBlocked());
		drawSwitch(2, turbine.autoTrip, false);

		drawTexturedModalRect(guiLeft + 168, guiTop + 142, 190, turbine.getFoundationPercent() < 100 ? 200 : 208, 8, 8);
		if(turbine.damage <= 50) drawTexturedModalRect(guiLeft + 184, guiTop + 142, 190, turbine.damage > 0 ? 200 : 208, 8, 8);
		if(pressTimer > 0) {
			drawTexturedModalRect(guiLeft + 208, guiTop + 158, 222, 200, 18, 17);
		}

		GUIElements.drawSmoothGauge(guiLeft + 106, guiTop + 177, this.zLevel, turbine.vibration / (TileEntityChungus.TRIP_VIBRATION * 1.2D), 5, 2, 1, 0xA00000);
		GUIElements.drawSmoothGauge(guiLeft + 140, guiTop + 177, this.zLevel, (turbine.currentEfficiency - 0.5D) / 0.7D, 5, 2, 1, 0xA00000);
		GUIElements.drawSmoothGauge(guiLeft + 174, guiTop + 177, this.zLevel, turbine.flow / TileEntityChungus.ratedFlow, 5, 2, 1, 0xA00000);

		boolean active = !turbine.synced && turbine.rpm > 2500D;
		drawNeedle(guiLeft + 128.5D, guiTop + 37.5D, turbine.synced || active ? lastPhase + MathHelper.wrapAngleTo180_double(phase - lastPhase) * interp : 180D);

		turbine.tanks[0].renderTank(guiLeft + 8, guiTop + 66, this.zLevel, 16, 48);
		turbine.tanks[2].renderTank(guiLeft + 195, guiTop + 70, this.zLevel, 16, 52);
		turbine.tanks[1].renderTank(guiLeft + 213, guiTop + 70, this.zLevel, 16, 52);
	}

	protected void drawLabels() {
		String name = I18nUtil.resolveKey("gui.leviathan.title");
		fontRendererObj.drawString(name, guiLeft + 77 - fontRendererObj.getStringWidth(name) / 2, guiTop + 5, 4210752);

		String status = I18nUtil.resolveKey(turbine.isBypassBlocked() ? "gui.leviathan.bypassBlocked" : turbine.getStatusKey());
		if(turbine.auto && turbine.autoRemaining > 0) status += " (" + I18nUtil.resolveKey("gui.leviathan.remaining", String.format(Locale.US, "%d:%02d", turbine.autoRemaining / 60, turbine.autoRemaining % 60)) + ")";
		List<String> lines = new ArrayList<String>(fontRendererObj.listFormattedStringToWidth(status, 128));
		if(lines.size() == 1) {
			if(turbine.synced) lines.add(I18nUtil.resolveKey("gui.leviathan.pressure", "" + Math.round(turbine.getPressure() * 100D)));
			else if(turbine.rpm > 2500D) lines.add(I18nUtil.resolveKey("gui.leviathan.phase", String.format(Locale.US, "%+.0f", turbine.phase)));
		}
		int color = turbine.tripped || turbine.isBypassBlocked() ? 0xff4040 : 0x00ff00;
		for(int i = 0; i < Math.min(lines.size(), 2); i++) fontRendererObj.drawString(lines.get(i), guiLeft + 99, guiTop + 119 + i * 10, color);
		GL11.glColor4f(1F, 1F, 1F, 1F);
	}

	protected static String getPercent(double value) {
		return value >= 99.95D ? "100" : String.format(Locale.US, "%.1f", value);
	}

	/** Seven segment digits, aligned to the right. A dot doesn't take up a digit */
	protected void drawDigits(int x, int y, int count, String value) {
		int pos = count - 1;
		for(int i = value.length() - 1; i >= 0 && pos >= 0; i--) {
			char c = value.charAt(i);
			if(c == '.') {
				drawTexturedModalRect(guiLeft + x + pos * 7 + 5, guiTop + y + 10, 228, 196, 1, 1);
			} else if(c >= '0' && c <= '9') {
				drawTexturedModalRect(guiLeft + x + pos * 7, guiTop + y, 48 + (c - '0') * 5, 196, 5, 11);
				pos--;
			}
		}
	}

	/** The handle shows where the valve is supposed to be, the red arrow is the real position */
	protected void drawHandle(int x, double position, double target) {
		int travel = RAIL_LENGTH - 6;
		drawTexturedModalRect(guiLeft + x, guiTop + RAIL_TOP + travel - (int) Math.round(target * travel / 100D), 104, 196, 16, 6);
		drawTexturedModalRect(guiLeft + x - 4, guiTop + RAIL_TOP + travel - (int) Math.round(position * travel / 100D), 104, 203, 5, 5);
	}

	protected void drawSwitch(int index, boolean on, boolean warning) {
		if(!on) return;
		drawTexturedModalRect(guiLeft + 6 + index * 24, guiTop + 152, 200, 210, 20, 40);
		if(!warning) drawTexturedModalRect(guiLeft + 11 + index * 24, guiTop + 115, 200, 200, 10, 10);
		else if(System.currentTimeMillis() % 1000 < 500) drawTexturedModalRect(guiLeft + 11 + index * 24, guiTop + 115, 210, 200, 10, 10);
	}

	/** Same look as the small gauges, but the synchroscope turns all the way around */
	protected void drawNeedle(double x, double y, double degrees) {
		double sin = Math.sin(Math.toRadians(degrees)), cos = Math.cos(Math.toRadians(degrees));
		GL11.glDisable(GL11.GL_TEXTURE_2D);
		GL11.glDisable(GL11.GL_CULL_FACE);
		Tessellator tess = Tessellator.instance;
		tess.startDrawing(GL11.GL_TRIANGLES);
		for(int i = 0; i < 2; i++) {
			double side = i == 0 ? 2.5D : 1.5D, tip = i == 0 ? 15D : 13D, back = i == 0 ? 5D : 4D;
			tess.setColorOpaque_I(i == 0 ? 0x000000 : 0xA00000);
			tess.addVertex(x + sin * tip, y - cos * tip, this.zLevel);
			tess.addVertex(x - sin * back - cos * side, y + cos * back - sin * side, this.zLevel);
			tess.addVertex(x - sin * back + cos * side, y + cos * back + sin * side, this.zLevel);
		}
		tess.draw();
		GL11.glColor4f(1F, 1F, 1F, 1F);
		GL11.glEnable(GL11.GL_CULL_FACE);
		GL11.glEnable(GL11.GL_TEXTURE_2D);
	}

	/// TOOLTIPS ///

	protected List<String> getTooltip(int mouseX, int mouseY) {
		List<String> list = new ArrayList<String>();

		if(isOver(mouseX, mouseY, 7, 17, 22, 50)) this.addTankInfo(list, "gui.leviathan.input", turbine.tanks[0]);
		else if(isOver(mouseX, mouseY, 194, 17, 18, 54)) this.addTankInfo(list, "gui.leviathan.bypass", turbine.tanks[2]);
		else if(isOver(mouseX, mouseY, 212, 17, 18, 54)) this.addTankInfo(list, "gui.leviathan.exhaust", turbine.tanks[1]);
		else if(getValveAt(mouseX, mouseY) != null) {
			boolean valve = getValveAt(mouseX, mouseY).equals("valve");
			list.add(valve ? I18nUtil.resolveKey("gui.leviathan.valve", getPercent(turbine.valve), getPercent(turbine.valveTarget)) : I18nUtil.resolveKey("gui.leviathan.bypassValve", getPercent(turbine.bypass), getPercent(turbine.bypassTarget)));
			for(String line : I18nUtil.resolveKeyArray("gui.leviathan.valve.desc")) list.add(EnumChatFormatting.GRAY + line);
		}
		else if(isOver(mouseX, mouseY, 67, 83, 28, 13)) list.add(I18nUtil.resolveKey("gui.leviathan.reset"));
		else if(isOver(mouseX, mouseY, 57, 16, 48, 64)) list.add(I18nUtil.resolveKey("gui.leviathan.rpm", String.format(Locale.US, "%,d", Math.round(turbine.rpm))));
		else if(isOver(mouseX, mouseY, 114, 83, 28, 13)) list.add(I18nUtil.resolveKey("gui.leviathan.sync"));
		else if(isOver(mouseX, mouseY, 108, 17, 41, 57)) {
			list.add(I18nUtil.resolveKey("gui.leviathan.synchroscope"));
			list.add(I18nUtil.resolveKey(turbine.synced ? "gui.leviathan.breakerClosed" : "gui.leviathan.breakerOpen"));
		}
		else if(isOver(mouseX, mouseY, 6, 115, 20, 78)) {
			list.add(getToggle("gui.leviathan.auto", turbine.auto));
			list.addAll(Arrays.asList(I18nUtil.resolveKeyArray(turbine.autoLevel >= 2 ? "gui.leviathan.module.advanced" : turbine.autoLevel == 1 ? "gui.leviathan.module.basic" : "gui.leviathan.module.none")));
		}
		else if(isOver(mouseX, mouseY, 30, 115, 20, 78)) list.add(getToggle("gui.leviathan.autoBypass", turbine.autoBypass));
		else if(isOver(mouseX, mouseY, 54, 115, 20, 78)) list.add(getToggle("gui.leviathan.autoTrip", turbine.autoTrip));
		else if(isOver(mouseX, mouseY, 95, 142, 66, 17)) list.add(I18nUtil.resolveKey("gui.leviathan.output", BobMathUtil.getShortNumber(turbine.powerBuffer)));
		else if(isOver(mouseX, mouseY, 166, 142, 12, 17)) list.add(I18nUtil.resolveKey("gui.leviathan.foundation", "" + turbine.getFoundationPercent()));
		else if(isOver(mouseX, mouseY, 182, 142, 12, 17)) list.add(I18nUtil.resolveKey("gui.leviathan.damage", "" + (int) Math.ceil(turbine.damage)));
		else if(isOver(mouseX, mouseY, 95, 165, 33, 23)) list.add(I18nUtil.resolveKey("gui.leviathan.vibration", String.format(Locale.US, "%.1f", turbine.vibration)));
		else if(isOver(mouseX, mouseY, 129, 165, 33, 23)) list.add(I18nUtil.resolveKey("gui.leviathan.efficiency", "" + Math.round(turbine.currentEfficiency * 100D)));
		else if(isOver(mouseX, mouseY, 163, 165, 36, 23)) list.add(I18nUtil.resolveKey("gui.leviathan.flow", String.format(Locale.US, "%,d", Math.round(turbine.flow))));
		else if(isOver(mouseX, mouseY, 203, 152, 29, 29)) list.add(I18nUtil.resolveKey("gui.leviathan.trip"));
		return list;
	}

	protected void addTankInfo(List<String> list, String key, FluidTank tank) {
		list.add(I18nUtil.resolveKey(key) + ": " + tank.getTankType().getLocalizedName());
		list.add(tank.getFill() + "/" + tank.getMaxFill() + "mB");
		if(tank == turbine.tanks[0]) list.add(I18nUtil.resolveKey("gui.leviathan.pressure", "" + Math.round(turbine.getPressure() * 100D)));
		tank.getTankType().addInfo(list);
	}

	protected static String getToggle(String key, boolean on) {
		return I18nUtil.resolveKey(key) + ": " + (on ? EnumChatFormatting.GREEN : EnumChatFormatting.RED) + I18nUtil.resolveKey(on ? "gui.leviathan.on" : "gui.leviathan.off");
	}

	@Override public boolean doesGuiPauseGame() { return false; }
}

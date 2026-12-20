package com.hbm.tileentity.machine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.hbm.blocks.BlockDummyable;
import com.hbm.blocks.ModBlocks;
import com.hbm.module.portmanager.ModulePortManFluidAdaptive;
import com.hbm.module.portmanager.ModulePortManPower;
import com.hbm.blocks.machine.MachineLithograph;
import com.hbm.config.GeneralConfig;
import com.hbm.inventory.UpgradeManagerNT;
import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.module.machine.ModuleMachineLithograph;
import com.hbm.inventory.container.ContainerMachineLithograph;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.gui.GUIMachineLithograph;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographExposureRecipes;
import com.hbm.inventory.FluidContainerRegistry;
import com.hbm.inventory.fluid.FluidType;
import api.hbm.energymk2.IBatteryItem;
import api.hbm.fluidmk2.IFillableItem;
import com.hbm.inventory.recipes.LithographyRecipes.Coolant;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.items.machine.ItemMachineUpgrade.UpgradeType;
import com.hbm.items.machine.ItemPhotomask;
import com.hbm.lib.Library;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.IUpgradeInfoProvider;
import com.hbm.tileentity.TileEntityMachineBase;
import com.hbm.tileentity.TilePort.PortDef;
import com.hbm.util.BufferUtil;
import com.hbm.util.ChipQuality;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.energymk2.IEnergyReceiverMK2;
import api.hbm.fluidmk2.IFluidStandardTransceiverMK2;
import api.hbm.tile.IFELReceiver;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * Exposes coated wafers with the FEL beam. One exposure = one layer. The quality is rolled once, when the last layer
 * is exposed; everything before that is deterministic. A beam loss during an exposure scraps the wafer.
 */
public class TileEntityMachineLithograph extends TileEntityMachineBase implements IEnergyReceiverMK2, IFluidStandardTransceiverMK2, IFELReceiver, IUpgradeInfoProvider, IGUIProvider, IControlReceiver {

	// slots
	public static final int SLOT_BATTERY = 0;
	public static final int SLOT_MASK = 1;
	public static final int SLOT_IN = 2;
	public static final int SLOT_OUT = 3;
	public static final int SLOT_UPGRADE_1 = 4;
	public static final int SLOT_UPGRADE_2 = 5;
	/** Unused since the coolant is picked by recipe (kept so saved inventories keep their slot numbers) */
	public static final int SLOT_FLUID_ID = 6;
	public static final int SLOT_COOLANT_IN_FILL = 7;
	public static final int SLOT_COOLANT_IN_EMPTY = 8;
	public static final int SLOT_COOLANT_OUT_FILL = 9;
	public static final int SLOT_COOLANT_OUT_EMPTY = 10;
	/** Output slots by result: SLOT_OUT takes intermediate layers and imprecise wafers */
	public static final int SLOT_OUT_PERFECT = 11;
	public static final int SLOT_OUT_DAMAGED = 12;
	/** Wafers ruined by a beam or coolant loss */
	public static final int SLOT_OUT_SCRAP = 13;

	public static final int MATURITY_CAP = 32;

	public long power;
	public long maxPower = 1_000_000;
	public static final long MIN_BUFFER = 1_000_000;

	public FluidTank coolantIn;
	public FluidTank coolantOut;

	/** Last wavelength received and when, the beam counts as present for a couple of ticks (FEL and lithograph tick order is not fixed) */
	public EnumWavelengths beam = EnumWavelengths.NULL;
	public long lastBeamTick = -100;

	public double progress;
	public boolean didProcess;
	/** Metadata of the wafer the current progress belongs to, -1 if none. Swapping the wafer resets the progress. */
	public int activeMeta = -1;
	/** After a reload the FEL may tick later than the lithograph: no beam-loss penalty for a moment */
	private int beamGrace;
	/** GUI: kind of the wafer in the machine, -1 if none */
	public int activeKind = -1;
	/** Quality rolled when the final exposure started, NONE for intermediate layers */
	public ChipQuality pending = ChipQuality.NONE;

	/** Process maturity (yield learning): consecutive final exposures of the same kind */
	public int maturity;
	public int maturityKind = -1;

	// GUI info, synced
	public int perfectChance;
	public int damagedChance;
	public int status;
	/** GUI: layer the wafer in the machine is at (exposures done) and how many it needs, -1 if no wafer */
	public int waferLayer = -1;
	public int waferLayers;

	public static final int STATUS_IDLE = 0;
	public static final int STATUS_RUNNING = 1;
	public static final int STATUS_NO_BEAM = 2;
	public static final int STATUS_WRONG_BEAM = 3;
	public static final int STATUS_NO_MASK = 4;
	public static final int STATUS_NO_COOLANT = 5;
	public static final int STATUS_NO_POWER = 6;
	public static final int STATUS_OUTPUT_FULL = 7;
	public static final int STATUS_BEAM_LOST = 8;
	public static final int STATUS_NEEDS_IMPLANT = 9;
	public static final int STATUS_OVERHEATED = 10;
	public static final int STATUS_NO_RECIPE = 11;

	public UpgradeManagerNT upgradeManager = new UpgradeManagerNT(this);
	/** Selected exposure recipe (selector GUI, auto-switch by wafer) */
	public ModuleMachineLithograph module;

	public TileEntityMachineLithograph() {
		super(14);
		this.coolantIn = new FluidTank(Fluids.WATER, 16_000);
		this.coolantOut = new FluidTank(Fluids.SPENTSTEAM, 16_000);
		this.module = new ModuleMachineLithograph(0, this, slots, SLOT_IN, SLOT_OUT, coolantIn, coolantOut);
	}

	@Override
	public String getName() {
		return "container.machineLithograph";
	}

	@Override
	public void receiveBeam(EnumWavelengths wavelength) {
		this.beam = wavelength;
		this.lastBeamTick = worldObj.getTotalWorldTime();
	}

	public boolean hasBeam() {
		return beam != EnumWavelengths.NULL && worldObj.getTotalWorldTime() - lastBeamTick <= 2;
	}

	protected PortDef[] cachedPorts;
	protected ModulePortManFluidAdaptive moduleFluidPorts;
	protected ModulePortManPower modulePowerPorts;

	/** Same positions as the block's getAllPorts(), which the placement hologram shows */
	public PortDef[] getPorts() {
		if(cachedPorts == null) {
			ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
			MachineLithograph block = (MachineLithograph) ModBlocks.machine_lithograph;
			int[][] ports = block.getAllPorts(dir);
			// getAllPorts() is relative to the clicked block (rotatePorts subtracts the placement offset), make it core relative
			int o = block.getOffset();
			cachedPorts = new PortDef[ports.length];
			for(int i = 0; i < ports.length; i++) {
				cachedPorts[i] = PortDef.make(xCoord + ports[i][0] + dir.offsetX * o, yCoord + ports[i][1], zCoord + ports[i][2] + dir.offsetZ * o, ForgeDirection.getOrientation(ports[i][3]));
			}
		}
		return cachedPorts;
	}

	@Override
	public void invalidate() {
		super.invalidate();
		if(moduleFluidPorts != null) moduleFluidPorts.destroy();
		if(modulePowerPorts != null) modulePowerPorts.destroy();
	}

	@Override
	public void onChunkUnload() {
		super.onChunkUnload();
		if(moduleFluidPorts != null) moduleFluidPorts.destroy();
		if(modulePowerPorts != null) modulePowerPorts.destroy();
	}

	@Override
	public void updateEntity() {

		if(worldObj.isRemote) return;

		if(moduleFluidPorts == null) moduleFluidPorts = new ModulePortManFluidAdaptive(this).setInputTanks(coolantIn).setOutputTanks(coolantOut);
		if(modulePowerPorts == null) modulePowerPorts = new ModulePortManPower(this).onlyInput();
		moduleFluidPorts.update(getPorts());
		modulePowerPorts.update(getPorts());

		this.power = Library.chargeTEFromItems(slots, SLOT_BATTERY, power, maxPower);
		if(beamGrace > 0) beamGrace--;
		upgradeManager.checkSlots(slots, SLOT_UPGRADE_1, SLOT_UPGRADE_2);

		// the selected recipe is the coolant, like the supercomputer: it types both tanks
		GenericRecipe recipe = module.getRecipe();
		Coolant coolant = LithographExposureRecipes.coolantOf(recipe);
		module.setupTanks(recipe);
		coolantIn.loadTank(SLOT_COOLANT_IN_FILL, SLOT_COOLANT_IN_EMPTY, slots);
		coolantOut.unloadTank(SLOT_COOLANT_OUT_FILL, SLOT_COOLANT_OUT_EMPTY, slots);

		this.didProcess = false;
		ItemStack wafer = slots[SLOT_IN];
		// any kind runs on any coolant recipe, the wafer decides the kind
		CrystalKind kind = coolant != null && isExposable(wafer) ? ItemLithoWafer.getKind(wafer) : null;
		this.recipeDuration = recipe != null ? Math.max(1, recipe.duration) : 0;
		this.recipePower = recipe != null ? recipe.power : 0;

		// progress belongs to one wafer: a swapped wafer does not inherit it (nor its pending quality roll)
		if(this.progress > 0D && (kind == null || wafer.getItemDamage() != this.activeMeta)) resetProgress();

		// the buffer must hold at least a second of the most expensive exposure this machine can run right now
		if(kind != null) this.maxPower = Math.max(MIN_BUFFER, getConsumption(kind) * 20);
		this.maxPower = Math.max(this.maxPower, this.power);

		updateChances(kind, coolant);
		this.waferLayer = kind != null ? ItemLithoWafer.getLayers(wafer) : -1;
		this.waferLayers = kind != null ? kind.getLayers() : 0;
		this.activeKind = kind != null ? kind.ordinal() : -1;

		if(kind == null) {
			resetProgress();
			this.status = coolant == null && isExposable(wafer) ? STATUS_NO_RECIPE : STATUS_IDLE;
		} else {
			this.status = checkRequirements(kind, wafer, coolant);

			if(this.status == STATUS_RUNNING) {
				double speed = getSpeed();
				long consumption = getConsumption(kind);
				int layers = ItemLithoWafer.getLayers(wafer) + 1;
				boolean finalLayer = layers >= kind.getLayers();

				if(this.progress <= 0D) {
					this.activeMeta = wafer.getItemDamage();
					if(finalLayer) this.pending = rollQuality(kind);
				}

				this.power -= consumption;
				this.progress += speed / getDuration(kind);
				this.didProcess = true;

				if(this.progress >= 1D) {
					finishExposure(kind, wafer, coolant, layers, finalLayer);
				}
			} else if(this.progress > 0D && beamGrace <= 0 && (this.status == STATUS_NO_BEAM || this.status == STATUS_WRONG_BEAM || this.status == STATUS_NO_COOLANT)) {
				// the beam went away or the coolant ran out in the middle of an exposure: the batch is scrapped
				boolean overheat = this.status == STATUS_NO_COOLANT;
				scrap(kind, wafer);
				this.status = overheat ? STATUS_OVERHEATED : STATUS_BEAM_LOST;
			}
		}

		this.networkPackNT(50);
	}

	/** A coated wafer that still has layers to expose */
	public static boolean isExposable(ItemStack stack) {
		if(stack == null || stack.getItem() != ModItems.litho_wafer) return false;
		CrystalKind kind = ItemLithoWafer.getKind(stack);
		return ItemLithoWafer.getPhase(stack) == ItemLithoWafer.PHASE_COATED && ItemLithoWafer.getLayers(stack) < kind.getLayers();
	}

	protected int checkRequirements(CrystalKind kind, ItemStack wafer, Coolant coolant) {
		if(!hasBeam()) return STATUS_NO_BEAM;
		if(beam != kind.wavelength) return STATUS_WRONG_BEAM; // every kind needs exactly its own FEL crystal
		ItemStack mask = slots[SLOT_MASK];
		if(mask == null || mask.getItem() != ModItems.photomask || ItemPhotomask.getKind(mask) != kind) return STATUS_NO_MASK;
		if(coolant == null || coolantIn.getFill() < LithographyRecipes.COOLANT_PER_EXPOSURE) return STATUS_NO_COOLANT;
		if(coolant.getOutput() != null && (coolantOut.getTankType() != coolant.getOutput() || coolantOut.getFill() + LithographyRecipes.COOLANT_PER_EXPOSURE > coolantOut.getMaxFill())) return STATUS_OUTPUT_FULL;
		if(this.power < getConsumption(kind)) return STATUS_NO_POWER;

		int layers = ItemLithoWafer.getLayers(wafer) + 1;
		boolean finalLayer = layers >= kind.getLayers();
		// a ruined exposure must always have somewhere to go
		if(!canOutput(scrapOf(kind, wafer), SLOT_OUT_SCRAP)) return STATUS_OUTPUT_FULL;
		if(finalLayer && this.progress <= 0D) {
			// the quality is not rolled yet: every possible result needs room in its slot
			for(ChipQuality q : LithographyRecipes.finalQualities(kind)) {
				if(!canOutput(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, q), slotFor(q))) return STATUS_OUTPUT_FULL;
			}
		} else {
			ChipQuality q = finalLayer ? this.pending : ChipQuality.NONE;
			if(!canOutput(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, q), slotFor(q))) return STATUS_OUTPUT_FULL;
		}
		return STATUS_RUNNING;
	}

	/** Output slot of an exposure result: perfect (and cursed), damaged, everything else in the main slot */
	public static int slotFor(ChipQuality q) {
		if(q == ChipQuality.PERFECT || q == ChipQuality.CURSED) return SLOT_OUT_PERFECT;
		if(q == ChipQuality.DAMAGED) return SLOT_OUT_DAMAGED;
		return SLOT_OUT;
	}

	protected boolean canOutput(ItemStack stack, int slot) {
		ItemStack out = slots[slot];
		if(out == null) return true;
		return out.getItem() == stack.getItem() && out.getItemDamage() == stack.getItemDamage() && ItemStack.areItemStackTagsEqual(out, stack) && out.stackSize + stack.stackSize <= out.getMaxStackSize();
	}

	protected static ItemStack scrapOf(CrystalKind kind, ItemStack wafer) {
		return ItemLithoWafer.make(kind, ItemLithoWafer.getLayers(wafer), ItemLithoWafer.PHASE_EXPOSED, ChipQuality.DAMAGED);
	}

	protected void finishExposure(CrystalKind kind, ItemStack wafer, Coolant coolant, int layers, boolean finalLayer) {
		ChipQuality quality = finalLayer ? this.pending : ChipQuality.NONE;
		ItemStack result = ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, quality);
		output(result, slotFor(quality));
		this.decrStackSize(SLOT_IN, 1);

		coolantIn.setFill(coolantIn.getFill() - LithographyRecipes.COOLANT_PER_EXPOSURE);
		if(coolant.getOutput() != null) coolantOut.setFill(coolantOut.getFill() + LithographyRecipes.COOLANT_PER_EXPOSURE);

		if(finalLayer) {
			if(this.maturityKind == kind.ordinal()) {
				this.maturity = Math.min(MATURITY_CAP, this.maturity + 1);
			} else {
				this.maturityKind = kind.ordinal();
				this.maturity = this.maturity / 2; // switching recipes lets the bonus decay instead of wiping it
			}
		}

		resetProgress();
		this.markDirty();
	}

	/**
	 * Beam or coolant loss: the wafer becomes damaged scrap that keeps its real layer count, so it can only be stripped
	 * or recycled. It never counts as a finished wafer (no dicing, no downgrade): ruining an exposure on purpose is no
	 * shortcut. Photomasks are reusable tools and do not wear.
	 */
	protected void scrap(CrystalKind kind, ItemStack wafer) {
		output(scrapOf(kind, wafer), SLOT_OUT_SCRAP);
		this.decrStackSize(SLOT_IN, 1);
		resetProgress();
		this.markDirty();
	}

	/** Room was checked before the exposure started (checkRequirements), so this always fits */
	protected void output(ItemStack stack, int slot) {
		ItemStack out = slots[slot];
		if(out == null) {
			slots[slot] = stack;
		} else if(canOutput(stack, slot)) {
			out.stackSize += stack.stackSize;
		} else {
			// cannot happen unless something else filled the slot: keep the wafer rather than delete it
			worldObj.spawnEntityInWorld(new net.minecraft.entity.item.EntityItem(worldObj, xCoord + 0.5, yCoord + 1.5, zCoord + 0.5, stack));
		}
	}

	protected void resetProgress() {
		this.progress = 0D;
		this.pending = ChipQuality.NONE;
		this.activeMeta = -1;
	}

	/*
	 * Quality model
	 */

	protected ChipQuality rollQuality(CrystalKind kind) {
		int roll = worldObj.rand.nextInt(100);
		if(kind.isCursed()) return roll < this.damagedChance ? ChipQuality.DAMAGED : ChipQuality.CURSED;
		if(roll < this.perfectChance) return ChipQuality.PERFECT;
		if(roll < this.perfectChance + this.damagedChance) return ChipQuality.DAMAGED;
		return ChipQuality.IMPRECISE;
	}

	/** Computes the current perfect / damaged chances in percent from every lever the player controls. */
	protected void updateChances(CrystalKind kind, Coolant coolant) {
		if(kind == null) {
			ItemStack mask = slots[SLOT_MASK];
			kind = mask != null && mask.getItem() == ModItems.photomask ? ItemPhotomask.getKind(mask) : null;
		}
		if(kind == null) { perfectChance = 0; damagedChance = 0; return; }

		double perfect = kind.basePerfect;
		double damaged = kind.baseDamaged;

		if(coolant != null) {
			perfect += coolant.perfectBonus;
			damaged += coolant.damagedBonus;
		}

		int effect = Math.min(upgradeManager.getLevel(UpgradeType.EFFECT), 3);
		int speed = Math.min(upgradeManager.getLevel(UpgradeType.SPEED), 3);
		damaged += 5 * Math.min(upgradeManager.getLevel(UpgradeType.OVERDRIVE), 3); // overdriven optics run hot
		damaged *= 1D - 0.15D * effect;
		perfect *= 1D - 0.15D * speed;

		if(this.maturityKind == kind.ordinal()) damaged *= 1D - 0.5D * this.maturity / MATURITY_CAP;

		if(GeneralConfig.enable528) perfect *= 0.6D;
		if(kind.isCursed()) perfect = 0;

		this.perfectChance = (int) Math.max(0, Math.round(perfect));
		this.damagedChance = (int) Math.max(0, Math.min(100 - this.perfectChance, Math.round(damaged)));
	}

	public double getSpeed() {
		double speed = 1D;
		speed += Math.min(upgradeManager.getLevel(UpgradeType.SPEED), 3) / 3D;
		speed += Math.min(upgradeManager.getLevel(UpgradeType.OVERDRIVE), 3);
		speed /= 1D + 0.25D * Math.min(upgradeManager.getLevel(UpgradeType.EFFECT), 3);
		return speed;
	}

	/**
	 * Duration and power of the selected coolant recipe. They are the values for a logic crystal (hbmLithograph.json
	 * can change them); other kinds scale by their own time and power.
	 */
	public int recipeDuration;
	public long recipePower;

	/** Exposure time of one layer in ticks, before upgrades */
	public double getDuration(CrystalKind kind) {
		int base = recipeDuration > 0 ? recipeDuration : CrystalKind.LOGIC.duration;
		return Math.max(1D, kind.duration * (double) base / CrystalKind.LOGIC.duration);
	}

	public long getConsumption(CrystalKind kind) {
		long base = recipePower > 0 ? kind.power * recipePower / CrystalKind.LOGIC.power : kind.power;
		double mult = 1D;
		mult -= Math.min(upgradeManager.getLevel(UpgradeType.POWER), 3) * 0.25D;
		mult += Math.min(upgradeManager.getLevel(UpgradeType.SPEED), 3) * 1D;
		mult += Math.min(upgradeManager.getLevel(UpgradeType.OVERDRIVE), 3) * 10D / 3D;
		return (long) (base * mult);
	}

	public List<String> getLookInfo() {
		List<String> text = new ArrayList<>();
		text.add((hasBeam() ? beam.textColor + I18nUtil.resolveKey(beam.name) : EnumChatFormatting.RED + I18nUtil.resolveKey("lithography.status.2")));
		text.add(I18nUtil.resolveKey("lithography.status." + status));
		return text;
	}

	/*
	 * Sync and persistence
	 */

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		buf.writeLong(power);
		buf.writeLong(maxPower);
		coolantIn.serialize(buf);
		coolantOut.serialize(buf);
		buf.writeDouble(progress);
		buf.writeBoolean(didProcess);
		BufferUtil.writeString(buf, (hasBeam() ? beam : EnumWavelengths.NULL).name());
		buf.writeInt(maturity);
		buf.writeInt(maturityKind);
		buf.writeInt(perfectChance);
		buf.writeInt(damagedChance);
		buf.writeInt(status);
		buf.writeInt(waferLayer);
		buf.writeInt(waferLayers);
		buf.writeInt(activeKind);
		module.serialize(buf);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		power = buf.readLong();
		maxPower = buf.readLong();
		coolantIn.deserialize(buf);
		coolantOut.deserialize(buf);
		progress = buf.readDouble();
		didProcess = buf.readBoolean();
		beam = EnumWavelengths.valueOf(BufferUtil.readString(buf));
		lastBeamTick = beam == EnumWavelengths.NULL ? -100 : Long.MAX_VALUE / 2; // client only shows it
		maturity = buf.readInt();
		maturityKind = buf.readInt();
		perfectChance = buf.readInt();
		damagedChance = buf.readInt();
		status = buf.readInt();
		waferLayer = buf.readInt();
		waferLayers = buf.readInt();
		activeKind = buf.readInt();
		module.deserialize(buf);
	}

	/** Client side beam check for the GUI (the server sends NULL when there is no beam) */
	@SideOnly(Side.CLIENT)
	public boolean hasBeamClient() {
		return beam != EnumWavelengths.NULL;
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		power = nbt.getLong("power");
		coolantIn.readFromNBT(nbt, "ci");
		coolantOut.readFromNBT(nbt, "co");
		progress = nbt.getDouble("progress");
		pending = ChipQuality.byOrdinal(nbt.getInteger("pending"));
		maturity = nbt.getInteger("maturity");
		maturityKind = nbt.hasKey("maturityKind") ? nbt.getInteger("maturityKind") : -1;
		activeMeta = nbt.hasKey("activeMeta") ? nbt.getInteger("activeMeta") : -1;
		maxPower = Math.max(MIN_BUFFER, nbt.getLong("maxPower"));
		if(progress > 0D) beamGrace = 40;
		module.readFromNBT(nbt);
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setLong("power", power);
		coolantIn.writeToNBT(nbt, "ci");
		coolantOut.writeToNBT(nbt, "co");
		nbt.setDouble("progress", progress);
		nbt.setInteger("pending", pending.ordinal());
		nbt.setInteger("maturity", maturity);
		nbt.setInteger("maturityKind", maturityKind);
		nbt.setInteger("activeMeta", activeMeta);
		nbt.setLong("maxPower", maxPower);
		module.writeToNBT(nbt);
	}

	/*
	 * Inventory
	 */

	@Override
	public boolean isItemValidForSlot(int slot, ItemStack stack) {
		if(stack == null) return false;
		if(slot == SLOT_BATTERY) return stack.getItem() instanceof IBatteryItem;
		if(slot == SLOT_MASK) return stack.getItem() == ModItems.photomask;
		if(slot == SLOT_IN) return isExposable(stack);
		// coolant: full containers of a coolant go in on the left, empty containers for the heated coolant on the right
		if(slot == SLOT_COOLANT_IN_FILL) {
			if(stack.getItem() instanceof IFillableItem) return true;
			FluidType type = FluidContainerRegistry.getFluidType(stack);
			return type != Fluids.NONE && Coolant.fromFluid(type) != null;
		}
		if(slot == SLOT_COOLANT_OUT_FILL) {
			if(stack.getItem() instanceof IFillableItem) return true;
			return FluidContainerRegistry.getFluidType(stack) == Fluids.NONE && FluidContainerRegistry.getFullContainer(stack, coolantOut.getTankType()) != null;
		}
		if(slot == SLOT_UPGRADE_1 || slot == SLOT_UPGRADE_2) return this.isUpgradeValid(stack);
		return false;
	}

	public static boolean isOutput(int slot) {
		return slot == SLOT_OUT || slot == SLOT_OUT_PERFECT || slot == SLOT_OUT_DAMAGED || slot == SLOT_OUT_SCRAP;
	}

	@Override
	public boolean canExtractItem(int slot, ItemStack stack, int side) {
		return isOutput(slot) || slot == SLOT_COOLANT_IN_EMPTY || slot == SLOT_COOLANT_OUT_EMPTY;
	}

	private static final int[] ACCESSIBLE = new int[] {SLOT_MASK, SLOT_IN, SLOT_OUT, SLOT_OUT_PERFECT, SLOT_OUT_DAMAGED, SLOT_OUT_SCRAP,
			SLOT_COOLANT_IN_FILL, SLOT_COOLANT_IN_EMPTY, SLOT_COOLANT_OUT_FILL, SLOT_COOLANT_OUT_EMPTY};

	@Override
	public int[] getAccessibleSlotsFromSide(int side) {
		return ACCESSIBLE;
	}

	@Override public long getPower() { return power; }
	@Override public void setPower(long power) { this.power = power; }
	@Override public long getMaxPower() { return maxPower; }

	@Override public FluidTank[] getReceivingTanks() { return new FluidTank[] {coolantIn}; }
	@Override public FluidTank[] getSendingTanks() { return new FluidTank[] {coolantOut}; }
	@Override public FluidTank[] getAllTanks() { return new FluidTank[] {coolantIn, coolantOut}; }

	@Override public boolean hasPermission(EntityPlayer player) { return this.isUseableByPlayer(player); }

	@Override
	public void receiveControl(EntityPlayer player, NBTTagCompound data) {
		if(data.hasKey("index") && data.hasKey("selection") && data.getInteger("index") == 0) {
			this.module.setRecipe(data.getString("selection"), false);
			resetProgress();
			this.markChanged();
		}
	}

	@Override public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) { return new ContainerMachineLithograph(player.inventory, this); }
	@Override @SideOnly(Side.CLIENT) public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) { return new GUIMachineLithograph(player.inventory, this); }

	/*
	 * Upgrades
	 */

	@Override
	public boolean canProvideInfo(UpgradeType type, int level, boolean extendedInfo) {
		return type == UpgradeType.SPEED || type == UpgradeType.EFFECT || type == UpgradeType.POWER || type == UpgradeType.OVERDRIVE;
	}

	@Override
	public void provideInfo(UpgradeType type, int level, List<String> info, boolean extendedInfo) {
		info.add(IUpgradeInfoProvider.getStandardLabel(ModBlocks.machine_lithograph));
		if(type == UpgradeType.SPEED) {
			info.add(EnumChatFormatting.GREEN + I18nUtil.resolveKey(KEY_SPEED, "+" + (level * 100 / 3) + "%"));
			info.add(EnumChatFormatting.RED + I18nUtil.resolveKey(KEY_CONSUMPTION, "+" + (level * 100) + "%"));
			info.add(EnumChatFormatting.RED + I18nUtil.resolveKey("lithography.upgrade.perfect", "-" + (level * 15) + "%"));
		}
		if(type == UpgradeType.EFFECT) {
			info.add(EnumChatFormatting.GREEN + I18nUtil.resolveKey("lithography.upgrade.damaged", "-" + (level * 15) + "%"));
			info.add(EnumChatFormatting.RED + I18nUtil.resolveKey(KEY_DELAY, "+" + (level * 25) + "%"));
		}
		if(type == UpgradeType.POWER) {
			info.add(EnumChatFormatting.GREEN + I18nUtil.resolveKey(KEY_CONSUMPTION, "-" + (level * 25) + "%"));
		}
		if(type == UpgradeType.OVERDRIVE) {
			IUpgradeInfoProvider.addOverdriveInfo(info, extendedInfo, 1 + Math.min(level, 3), 1 + Math.min(level, 3) * 10D / 3D);
			info.add(EnumChatFormatting.RED + I18nUtil.resolveKey("lithography.upgrade.damagedFlat", "+" + (Math.min(level, 3) * 5)));
		}
	}

	@Override
	public HashMap<UpgradeType, Integer> getValidUpgrades() {
		HashMap<UpgradeType, Integer> upgrades = new HashMap<>();
		upgrades.put(UpgradeType.SPEED, 3);
		upgrades.put(UpgradeType.EFFECT, 3);
		upgrades.put(UpgradeType.POWER, 3);
		upgrades.put(UpgradeType.OVERDRIVE, 3);
		return upgrades;
	}

	AxisAlignedBB bb = null;

	@Override
	public AxisAlignedBB getRenderBoundingBox() {
		if(bb == null) bb = AxisAlignedBB.getBoundingBox(xCoord - 8, yCoord, zCoord - 8, xCoord + 9, yCoord + 3, zCoord + 9);
		return bb;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public double getMaxRenderDistanceSquared() {
		return 65536.0D;
	}
}

package com.hbm.tileentity.machine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.hbm.blocks.BlockDummyable;
import com.hbm.blocks.ModBlocks;
import com.hbm.blocks.machine.MachineLithograph;
import com.hbm.config.GeneralConfig;
import com.hbm.extprop.HbmPlayerProps;
import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.FluidContainerRegistry;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.UpgradeManagerNT;
import com.hbm.inventory.container.ContainerMachineLithograph;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.gui.GUIMachineLithograph;
import com.hbm.inventory.recipes.LithographExposureRecipes;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.Coolant;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.items.machine.ItemMachineUpgrade.UpgradeType;
import com.hbm.items.machine.ItemPhotomask;
import com.hbm.lib.Library;
import com.hbm.module.machine.ModuleMachineLithograph;
import com.hbm.module.portmanager.ModulePortManFluidAdaptive;
import com.hbm.module.portmanager.ModulePortManPower;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.IUpgradeInfoProvider;
import com.hbm.tileentity.TileEntityMachineBase;
import com.hbm.tileentity.TilePort.PortDef;
import com.hbm.util.BufferUtil;
import com.hbm.util.ChipQuality;
import com.hbm.util.InventoryUtil;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.energymk2.IEnergyReceiverMK2;
import api.hbm.fluidmk2.IFillableItem;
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
 * <p>
 * Like the SILEX, the machine runs its own cycle (beam, coolant, quality roll, four outputs) instead of the module's
 * update(); the module holds the selected coolant recipe and the cycle progress, so there is one progress value for
 * the GUI, the sync and the save.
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
	/** How long a ruined exposure stays on the status screen, in ticks */
	public static final int FAILURE_DISPLAY = 200;

	public long power;
	public long maxPower = 1_000_000;
	public static final long MIN_BUFFER = 1_000_000;

	public FluidTank coolantIn;
	public FluidTank coolantOut;

	/** Last wavelength received and when, the beam counts as present for a couple of ticks (FEL and lithograph tick order is not fixed) */
	public EnumWavelengths beam = EnumWavelengths.NULL;
	public long lastBeamTick = -100;

	/** Metadata of the wafer the current progress belongs to, -1 if none. Swapping the wafer resets the progress. */
	public int activeMeta = -1;
	/** Upgrade levels the current exposure was started with (see {@link #upgradeConfig()}), changing them restarts it */
	public int cycleConfig = -1;
	/** After a reload the FEL may tick later than the lithograph: no beam-loss penalty for a moment */
	private int beamGrace;
	/** Quality rolled when the final exposure started, NONE for intermediate layers */
	public ChipQuality pending = ChipQuality.NONE;

	/** Process maturity (yield learning): consecutive final exposures of the same kind */
	public int maturity;
	public int maturityKind = -1;

	// GUI info, synced
	/** Kind of the wafer in the machine (or of the mask if there is none), -1 if neither */
	public int activeKind = -1;
	/** Upgrade levels, see {@link #upgradeConfig()} */
	public int upgrades;
	public int status;
	/** Output slot that has no room for a possible result, -1 if none */
	public int blockedSlot = -1;
	/** Layer the wafer in the machine is at (exposures done) and how many it needs, -1 if no wafer */
	public int waferLayer = -1;
	public int waferLayers;
	/** Last ruined exposure (STATUS_BEAM_LOST / STATUS_OVERHEATED) and how much longer it is shown */
	private int failure;
	private int failureTimer;

	/** Fan rotation, client only */
	public int anim;
	public int prevAnim;

	public static final int STATUS_IDLE = 0;
	public static final int STATUS_RUNNING = 1;
	public static final int STATUS_NO_BEAM = 2;
	public static final int STATUS_WRONG_BEAM = 3;
	public static final int STATUS_NO_MASK = 4;
	public static final int STATUS_NO_COOLANT = 5;
	public static final int STATUS_NO_POWER = 6;
	public static final int STATUS_OUTPUT_FULL = 7;
	public static final int STATUS_BEAM_LOST = 8;
	public static final int STATUS_OVERHEATED = 10;
	public static final int STATUS_NO_RECIPE = 11;
	public static final int STATUS_COOLANT_OUT_FULL = 12;

	public UpgradeManagerNT upgradeManager = new UpgradeManagerNT(this);
	/** Selected exposure recipe (the coolant) and the cycle progress */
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

	/** Use the same player ladder handling as the crystallizer, on both sides.
	 * The full-block collision keeps players just outside the rear face. */
	@SuppressWarnings("unchecked")
	private void updateLadder() {
		ForgeDirection dir = ForgeDirection.getOrientation(getBlockMetadata() - BlockDummyable.offset);
		if(dir.offsetX == 0 && dir.offsetZ == 0) return;

		// In the OBJ the ladder spans X = -19.5 to -8.5 pixels, at Z = -5.5 blocks.
		double rear = MachineLithograph.HALF_LENGTH + 0.5;
		double x = xCoord + 0.5 - rear * dir.offsetX - 14D / 16 * dir.offsetZ;
		double z = zCoord + 0.5 - rear * dir.offsetZ + 14D / 16 * dir.offsetX;
		double halfX = dir.offsetX == 0 ? 5.5 / 16 : 0.125;
		double halfZ = dir.offsetZ == 0 ? 5.5 / 16 : 0.125;
		AxisAlignedBB ladder = AxisAlignedBB.getBoundingBox(x - halfX, yCoord, z - halfZ, x + halfX, yCoord + MachineLithograph.HEIGHT, z + halfZ);
		List<EntityPlayer> players = worldObj.getEntitiesWithinAABB(EntityPlayer.class, ladder);
		for(EntityPlayer player : players) HbmPlayerProps.getData(player).isOnLadder = true;
	}

	@Override
	public void updateEntity() {

		updateLadder();
		if(worldObj.isRemote) {
			this.prevAnim = this.anim;
			if(this.status == STATUS_RUNNING) this.anim++;
			return;
		}

		if(moduleFluidPorts == null) moduleFluidPorts = new ModulePortManFluidAdaptive(this).setInputTanks(coolantIn).setOutputTanks(coolantOut);
		if(modulePowerPorts == null) modulePowerPorts = new ModulePortManPower(this).onlyInput();
		moduleFluidPorts.update(getPorts());
		modulePowerPorts.update(getPorts());

		this.power = Library.chargeTEFromItems(slots, SLOT_BATTERY, power, maxPower);
		if(beamGrace > 0) beamGrace--;
		if(failureTimer > 0) failureTimer--;
		upgradeManager.checkSlots(slots, SLOT_UPGRADE_1, SLOT_UPGRADE_2);
		this.upgrades = upgradeConfig();

		// the selected recipe is the coolant, like the supercomputer: it types both tanks
		GenericRecipe recipe = module.getRecipe();
		module.setupTanks(recipe);
		coolantIn.loadTank(SLOT_COOLANT_IN_FILL, SLOT_COOLANT_IN_EMPTY, slots);
		coolantOut.unloadTank(SLOT_COOLANT_OUT_FILL, SLOT_COOLANT_OUT_EMPTY, slots);

		module.didProcess = false;
		ItemStack wafer = slots[SLOT_IN];
		boolean hasRecipe = LithographExposureRecipes.coolantOf(recipe) != null;
		// any kind runs on any coolant recipe, the wafer decides the kind
		CrystalKind kind = hasRecipe && isExposable(wafer) ? ItemLithoWafer.getKind(wafer) : null;
		Exposure exposure = kind != null ? new Exposure(recipe, kind, upgrades, effectiveMaturity(kind)) : null;

		// progress belongs to one wafer and one set of upgrades: a swapped wafer or an upgrade changed in the middle
		// of an exposure starts it over (the quality was rolled with the old upgrades)
		if(module.progress > 0D && (kind == null || wafer.getItemDamage() != this.activeMeta || this.cycleConfig != upgrades)) resetProgress();

		// the buffer must hold at least a second of the most expensive exposure this machine can run right now
		if(exposure != null) this.maxPower = Math.max(MIN_BUFFER, exposure.consumption * 20);
		this.maxPower = Math.max(this.maxPower, this.power);

		this.waferLayer = kind != null ? ItemLithoWafer.getLayers(wafer) : -1;
		this.waferLayers = kind != null ? kind.getLayers() : 0;
		CrystalKind shown = kind != null ? kind : maskKind();
		this.activeKind = shown != null ? shown.ordinal() : -1;
		this.blockedSlot = -1;

		if(kind == null) {
			resetProgress();
			this.status = !hasRecipe && isExposable(wafer) ? STATUS_NO_RECIPE : STATUS_IDLE;
		} else {
			this.status = checkRequirements(exposure, wafer);

			if(this.status == STATUS_RUNNING) {
				int layers = ItemLithoWafer.getLayers(wafer) + 1;
				boolean finalLayer = layers >= kind.getLayers();

				if(module.progress <= 0D) {
					this.activeMeta = wafer.getItemDamage();
					this.cycleConfig = upgrades;
					if(finalLayer) this.pending = exposure.roll(worldObj.rand.nextDouble() * 100D);
				}

				this.power -= exposure.consumption;
				module.progress += exposure.speed / exposure.duration;
				module.didProcess = true;

				if(module.progress >= 1D) {
					finishExposure(exposure, layers, finalLayer);
				}
			} else if(module.progress > 0D && beamGrace <= 0 && (this.status == STATUS_NO_BEAM || this.status == STATUS_WRONG_BEAM || this.status == STATUS_NO_COOLANT)) {
				// the beam went away or the coolant ran out in the middle of an exposure: the batch is scrapped
				this.failure = this.status == STATUS_NO_COOLANT ? STATUS_OVERHEATED : STATUS_BEAM_LOST;
				this.failureTimer = FAILURE_DISPLAY;
				scrap(kind, wafer);
			}
		}

		// a ruined exposure stays on the screen for a while instead of one tick
		if(this.failureTimer > 0 && this.status != STATUS_RUNNING) this.status = this.failure;

		this.networkPackNT(50);
	}

	/** A coated wafer that still has layers to expose */
	public static boolean isExposable(ItemStack stack) {
		if(stack == null || stack.getItem() != ModItems.litho_wafer) return false;
		CrystalKind kind = ItemLithoWafer.getKind(stack);
		return ItemLithoWafer.getPhase(stack) == ItemLithoWafer.PHASE_COATED && ItemLithoWafer.getLayers(stack) < kind.getLayers();
	}

	protected CrystalKind maskKind() {
		ItemStack mask = slots[SLOT_MASK];
		return mask != null && mask.getItem() == ModItems.photomask ? ItemPhotomask.getKind(mask) : null;
	}

	/** Upgrade levels in one number: speed, effect, power, overdrive, two bits each */
	public int upgradeConfig() {
		return level(UpgradeType.SPEED) | level(UpgradeType.EFFECT) << 2 | level(UpgradeType.POWER) << 4 | level(UpgradeType.OVERDRIVE) << 6;
	}

	private int level(UpgradeType type) {
		return Math.min(upgradeManager.getLevel(type), 3);
	}

	/** The maturity bonus only counts for the kind it was earned with */
	public int effectiveMaturity(CrystalKind kind) {
		return kind != null && this.maturityKind == kind.ordinal() ? this.maturity : 0;
	}

	protected int checkRequirements(Exposure exposure, ItemStack wafer) {
		CrystalKind kind = exposure.kind;
		if(!hasBeam()) return STATUS_NO_BEAM;
		if(beam != kind.wavelength) return STATUS_WRONG_BEAM; // every kind needs exactly its own FEL crystal
		if(maskKind() != kind) return STATUS_NO_MASK;
		if(coolantIn.getTankType() != exposure.coolantIn.type || coolantIn.getFill() < exposure.coolantIn.fill) return STATUS_NO_COOLANT;
		if(exposure.coolantOut != null && (coolantOut.getTankType() != exposure.coolantOut.type || coolantOut.getFill() + exposure.coolantOut.fill > coolantOut.getMaxFill())) return STATUS_COOLANT_OUT_FULL;
		if(this.power < exposure.consumption) return STATUS_NO_POWER;

		int layers = ItemLithoWafer.getLayers(wafer) + 1;
		boolean finalLayer = layers >= kind.getLayers();
		// every result the exposure could have needs room before it starts: a ruined exposure, and on the last layer
		// every quality that can still be rolled. Nothing is ever thrown out of the machine.
		if(!canOutput(scrapOf(kind, wafer), SLOT_OUT_SCRAP)) return blocked(SLOT_OUT_SCRAP);
		if(finalLayer && module.progress <= 0D) {
			for(ChipQuality q : LithographyRecipes.finalQualities(kind)) {
				if(!canOutput(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, q), slotFor(q))) return blocked(slotFor(q));
			}
		} else {
			ChipQuality q = finalLayer ? this.pending : ChipQuality.NONE;
			if(!canOutput(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, q), slotFor(q))) return blocked(slotFor(q));
		}
		return STATUS_RUNNING;
	}

	private int blocked(int slot) {
		this.blockedSlot = slot;
		return STATUS_OUTPUT_FULL;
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
		return InventoryUtil.doesStackDataMatch(out, stack) && out.stackSize + stack.stackSize <= out.getMaxStackSize();
	}

	protected static ItemStack scrapOf(CrystalKind kind, ItemStack wafer) {
		return ItemLithoWafer.make(kind, ItemLithoWafer.getLayers(wafer), ItemLithoWafer.PHASE_EXPOSED, ChipQuality.DAMAGED);
	}

	protected void finishExposure(Exposure exposure, int layers, boolean finalLayer) {
		CrystalKind kind = exposure.kind;
		ChipQuality quality = finalLayer ? this.pending : ChipQuality.NONE;
		output(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, quality), slotFor(quality));
		this.decrStackSize(SLOT_IN, 1);

		coolantIn.setFill(coolantIn.getFill() - exposure.coolantIn.fill);
		if(exposure.coolantOut != null) coolantOut.setFill(coolantOut.getFill() + exposure.coolantOut.fill);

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
		module.progress = 0D;
		this.pending = ChipQuality.NONE;
		this.activeMeta = -1;
		this.cycleConfig = -1;
	}

	/**
	 * Everything one exposure needs, worked out from the coolant recipe, the wafer kind, the upgrades and the maturity.
	 * The machine runs on it and the GUI shows the very same numbers (with their breakdown).
	 */
	public static class Exposure {

		public final CrystalKind kind;
		public final Coolant coolant;
		/** Chances in percent */
		public final double perfect;
		public final double damaged;
		/** Exposure time of one layer in ticks before upgrades, the speed factor and the consumption in HE/t */
		public final double duration;
		public final double speed;
		public final long consumption;
		public final FluidStack coolantIn;
		/** Heated coolant, null if the recipe vents it (helium) */
		public final FluidStack coolantOut;

		// breakdown for the GUI
		public final double coolantPerfect, coolantDamaged, overdriveDamaged, effectFactor, speedFactor, maturityFactor, modeFactor;

		/**
		 * recipe: the selected coolant recipe, its duration and power are the values for a logic crystal
		 * (hbmLithograph.json can change them), other kinds scale by their own time and power.
		 */
		public Exposure(GenericRecipe recipe, CrystalKind kind, int upgrades, int maturity) {
			this.kind = kind;
			this.coolant = LithographExposureRecipes.coolantOf(recipe);
			int speedLvl = upgrades & 3, effectLvl = upgrades >> 2 & 3, powerLvl = upgrades >> 4 & 3, overdriveLvl = upgrades >> 6 & 3;

			this.coolantIn = recipe.inputFluid[0];
			this.coolantOut = recipe.outputFluid != null && recipe.outputFluid.length > 0 ? recipe.outputFluid[0] : null;

			this.coolantPerfect = coolant != null ? coolant.perfectBonus : 0;
			this.coolantDamaged = coolant != null ? coolant.damagedBonus : 0;
			this.overdriveDamaged = 5 * overdriveLvl; // overdriven optics run hot
			this.effectFactor = 1D - 0.15D * effectLvl;
			this.speedFactor = 1D - 0.15D * speedLvl;
			this.maturityFactor = 1D - 0.5D * maturity / MATURITY_CAP;
			this.modeFactor = GeneralConfig.enable528 ? 0.6D : 1D;

			double p = kind.isCursed() ? 0 : Math.max(0, (kind.basePerfect + coolantPerfect) * speedFactor * modeFactor);
			double d = Math.max(0, (kind.baseDamaged + coolantDamaged + overdriveDamaged) * effectFactor * maturityFactor);
			this.perfect = p;
			this.damaged = Math.min(100D - p, d);

			int base = Math.max(1, recipe.duration);
			this.duration = Math.max(1D, kind.duration * (double) base / CrystalKind.LOGIC.duration);
			this.speed = (1D + speedLvl / 3D + overdriveLvl) / (1D + 0.25D * effectLvl);
			double mult = 1D - powerLvl * 0.25D + speedLvl + overdriveLvl * 10D / 3D;
			this.consumption = (long) (kind.power * Math.max(1, recipe.power) / CrystalKind.LOGIC.power * mult);
		}

		/** roll: uniform in [0, 100) */
		public ChipQuality roll(double roll) {
			if(kind.isCursed()) return roll < damaged ? ChipQuality.DAMAGED : ChipQuality.CURSED;
			if(roll < perfect) return ChipQuality.PERFECT;
			if(roll < perfect + damaged) return ChipQuality.DAMAGED;
			return ChipQuality.IMPRECISE;
		}

		/** Ticks per layer with upgrades */
		public double getTicks() {
			return duration / speed;
		}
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
		BufferUtil.writeString(buf, (hasBeam() ? beam : EnumWavelengths.NULL).name());
		buf.writeInt(maturity);
		buf.writeInt(maturityKind);
		buf.writeInt(upgrades);
		buf.writeInt(status);
		buf.writeInt(blockedSlot);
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
		beam = EnumWavelengths.valueOf(BufferUtil.readString(buf));
		lastBeamTick = beam == EnumWavelengths.NULL ? -100 : Long.MAX_VALUE / 2; // client only shows it
		maturity = buf.readInt();
		maturityKind = buf.readInt();
		upgrades = buf.readInt();
		status = buf.readInt();
		blockedSlot = buf.readInt();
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

	/** Client: the exposure the GUI shows (the wafer's kind, or the mask's if there is no wafer), null if none */
	@SideOnly(Side.CLIENT)
	public Exposure getShownExposure() {
		GenericRecipe recipe = module.getRecipe();
		if(activeKind < 0 || LithographExposureRecipes.coolantOf(recipe) == null) return null;
		CrystalKind kind = CrystalKind.byOrdinal(activeKind);
		return new Exposure(recipe, kind, upgrades, effectiveMaturity(kind));
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		power = nbt.getLong("power");
		coolantIn.readFromNBT(nbt, "ci");
		coolantOut.readFromNBT(nbt, "co");
		pending = ChipQuality.byOrdinal(nbt.getInteger("pending"));
		maturity = nbt.getInteger("maturity");
		maturityKind = nbt.hasKey("maturityKind") ? nbt.getInteger("maturityKind") : -1;
		activeMeta = nbt.hasKey("activeMeta") ? nbt.getInteger("activeMeta") : -1;
		cycleConfig = nbt.hasKey("cycleConfig") ? nbt.getInteger("cycleConfig") : -1;
		maxPower = Math.max(MIN_BUFFER, nbt.getLong("maxPower"));
		module.readFromNBT(nbt);
		if(module.progress > 0D) beamGrace = 40;
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setLong("power", power);
		coolantIn.writeToNBT(nbt, "ci");
		coolantOut.writeToNBT(nbt, "co");
		nbt.setInteger("pending", pending.ordinal());
		nbt.setInteger("maturity", maturity);
		nbt.setInteger("maturityKind", maturityKind);
		nbt.setInteger("activeMeta", activeMeta);
		nbt.setInteger("cycleConfig", cycleConfig);
		nbt.setLong("maxPower", maxPower);
		module.writeToNBT(nbt);
	}

	/*
	 * Inventory
	 */

	@Override
	public boolean isItemValidForSlot(int slot, ItemStack stack) {
		if(stack == null) return false;
		if(slot == SLOT_BATTERY) return isBattery(stack);
		// mask and wafer must be of the same kind: automation never puts in a pair the machine cannot run
		if(slot == SLOT_MASK) return stack.getItem() == ModItems.photomask && (!isExposable(slots[SLOT_IN]) || ItemLithoWafer.getKind(slots[SLOT_IN]) == ItemPhotomask.getKind(stack));
		if(slot == SLOT_IN) return isExposable(stack) && (maskKind() == null || maskKind() == ItemLithoWafer.getKind(stack));
		if(slot == SLOT_COOLANT_IN_FILL) return isFluidContainer(stack, coolantIn);
		if(slot == SLOT_COOLANT_OUT_FILL) return canTakeHeatedCoolant(stack);
		if(slot == SLOT_UPGRADE_1 || slot == SLOT_UPGRADE_2) return this.isUpgradeValid(stack);
		return false;
	}

	/** An empty container (or a fillable item with room) for the heated coolant; helium is vented, so none */
	public boolean canTakeHeatedCoolant(ItemStack stack) {
		FluidType type = coolantOut.getTankType();
		if(stack == null || type == Fluids.NONE) return false;
		if(stack.getItem() instanceof IFillableItem) {
			ItemStack copy = stack.copy();
			IFillableItem fillable = (IFillableItem) copy.getItem();
			return fillable.acceptsFluid(type, copy) && fillable.tryFill(type, 1, copy) < 1;
		}
		return FluidContainerRegistry.getFluidContent(stack, type) <= 0 && FluidContainerRegistry.getFullContainer(stack, type) != null;
	}

	public static boolean isOutput(int slot) {
		return slot == SLOT_OUT || slot == SLOT_OUT_PERFECT || slot == SLOT_OUT_DAMAGED || slot == SLOT_OUT_SCRAP;
	}

	@Override
	public boolean canExtractItem(int slot, ItemStack stack, int side) {
		if(isOutput(slot) || slot == SLOT_COOLANT_IN_EMPTY || slot == SLOT_COOLANT_OUT_EMPTY) return true;
		// fillable items are emptied or filled in place: take them out once they are done
		if(slot == SLOT_COOLANT_IN_FILL) return !isFluidContainer(stack, coolantIn);
		if(slot == SLOT_COOLANT_OUT_FILL) return !canTakeHeatedCoolant(stack);
		// a wafer that does not match the mask can be taken back out before it is exposed
		if(slot == SLOT_IN) return module.progress <= 0D && maskKind() != null && isExposable(stack) && ItemLithoWafer.getKind(stack) != maskKind();
		return false;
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
		info.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.upgrade.restart"));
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
		if(bb == null) bb = AxisAlignedBB.getBoundingBox(xCoord - 6, yCoord, zCoord - 6, xCoord + 7, yCoord + 4, zCoord + 7);
		return bb;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public double getMaxRenderDistanceSquared() {
		return 65536.0D;
	}
}

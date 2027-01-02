package com.hbm.tileentity.machine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.io.IOException;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.hbm.blocks.BlockDummyable;
import com.hbm.blocks.ModBlocks;
import com.hbm.explosion.ExplosionLarge;
import com.hbm.handler.CompatHandler;
import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.OreDictManager;
import com.hbm.inventory.RecipesCommon.AStack;
import com.hbm.inventory.RecipesCommon.ComparableStack;
import com.hbm.inventory.RecipesCommon.OreDictStack;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.fluid.trait.FT_Coolable;
import com.hbm.inventory.fluid.trait.FT_Coolable.CoolingType;
import com.hbm.inventory.gui.GUIChungus;
import com.hbm.items.ModItems;
import com.hbm.main.MainRegistry;
import com.hbm.main.NTMSounds;
import com.hbm.sound.AudioWrapper;
import com.hbm.tileentity.IFluidCopiable;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.IPersistentNBT;
import com.hbm.tileentity.IRepairable;
import com.hbm.tileentity.IConfigurableMachine;
import com.hbm.tileentity.TileEntityLoadedBase;
import com.hbm.tileentity.TilePort;
import com.hbm.tileentity.machine.plant.SteamGrade;
import com.hbm.util.EnumUtil;
import com.hbm.util.RORFluidUtil;
import com.hbm.util.CompatEnergyControl;
import com.hbm.util.fauxpointtwelve.BlockPos;
import com.hbm.util.fauxpointtwelve.DirPos;
import com.hbm.tileentity.TilePort.PortDef;
import com.hbm.world.gen.nbt.INBTTileEntityTransformable;

import api.hbm.energymk2.IEnergyProviderMK2;
import api.hbm.fluidmk2.IFluidStandardSenderMK2;
import api.hbm.fluidmk2.IFluidStandardTransceiverMK2;
import api.hbm.redstoneoverradio.IRORInteractive;
import api.hbm.redstoneoverradio.IRORValueProvider;
import api.hbm.redstoneoverradio.RORFunctionException;
import api.hbm.tile.IInfoProviderEC;
import cpw.mods.fml.common.Optional;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import li.cil.oc.api.machine.Arguments;
import li.cil.oc.api.machine.Callback;
import li.cil.oc.api.machine.Context;
import li.cil.oc.api.network.SimpleComponent;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.world.Explosion;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

@Optional.InterfaceList({@Optional.Interface(iface = "li.cil.oc.api.network.SimpleComponent", modid = "OpenComputers")})
public class TileEntityChungus extends TileEntityLoadedBase implements IEnergyProviderMK2, IFluidStandardTransceiverMK2, SimpleComponent, IInfoProviderEC, CompatHandler.OCComponent, IConfigurableMachine, IFluidCopiable, IRepairable, INBTTileEntityTransformable, IPersistentNBT, IRORValueProvider, IRORInteractive, IControlReceiver, IGUIProvider {

	public long powerBuffer;
	/** What was generated during the last tick. The buffer may already be empty again when something else looks at it */
	public long powerProduced;
	public float rotor;
	public float lastRotor;
	public float fanAcceleration = 0F;

	public FluidTank[] tanks;
	protected double[] info = new double[3];

	private AudioWrapper audio;
	private AudioWrapper hum;
	private AudioWrapper rattle;
	private float audioDesync;

	//Configurable values
	public static double maxEfficiency = 1.15D;
	public static int ratedFlow = 5_000;
	public static int autoStartTicksBasic = 18_000;
	public static int autoStartTicksAdvanced = 9_000;
	// only for classic turbines
	public static int inputTankSize = 1_000_000_000;
	public static int outputTankSize = 1_000_000_000;
	public static double efficiency = 0.85D;

	public static final double RATED_RPM = 3000D;
	public static final double CRITICAL_LOW = 1200D;
	public static final double CRITICAL_HIGH = 2200D;
	public static final double CRITICAL_WIDTH = 150D;
	public static final double TRIP_RPM = 3300D;
	public static final double BREAK_RPM = 3900D;
	public static final double TRIP_VIBRATION = 120D;
	/** Vibration that can be felt, a well running turbine stays below it */
	public static final double FELT_VIBRATION = 10D;
	public static final double SHAKE_RANGE = 64D;
	public static final double SYNC_RANGE = 150D;
	// share of the rated flow that holds the unloaded rotor at the rated speed
	/** Inlet pressure at which the valve lets through its nominal flow */
	public static final double NOMINAL_PRESSURE = 0.7D;
	/** Below the first value the turbine only reaches its base efficiency, above the second one the full efficiency */
	public static final double LOW_PRESSURE = 0.3D;
	public static final double GOOD_PRESSURE = 0.65D;
	public static final double BASE_EFFICIENCY = 1D;
	public static final double NO_LOAD_SHARE = 0.01D;
	public static final long COASTDOWN_POWER = 5_000;
	// what the auto start needs to get from the warm-up speed to the synchronization
	public static final int RUNUP_TICKS = 2_000;

	// turbines from before the rework, these keep working exactly like they used to
	public boolean classic;
	protected int turnTimer;

	public double rpm;
	public double vibration;
	public double valve;
	public double valveTarget;
	public double bypass;
	public double bypassTarget;
	// valve position that the casing has warmed up to
	public double warm;
	public double phase;
	public double damage;
	public double foundation = 1D;
	// in mB of water per tick
	public double flow;
	public double currentEfficiency = maxEfficiency;
	public int maxFlow = ratedFlow;

	public boolean synced;
	public boolean tripped;
	public TripReason tripReason;
	public boolean autoTrip = true;
	public boolean auto;
	public boolean autoBypass;
	public boolean autoRun;
	// installed control module, 0 is none, 1 is basic, 2 is advanced
	public int autoLevel;
	// seconds until the valve is fully open, -1 if it can't be estimated
	public int autoRemaining = -1;

	protected double supplyRatio;
	protected double opsBuffer;
	protected double bypassBuffer;
	protected int warmUpTimer;
	protected int resetTimer;
	protected int exhaustTimer;
	protected int lowFlowTimer;
	protected int foundationTimer;

	protected PortDef[] fluidPorts;
	protected PortDef[] powerPorts;
	protected PortDef[] bypassPorts;
	protected TilePort bypassPort;
	protected final BypassSender bypassSender = new BypassSender();

	public boolean damaged;
	public Explosion lastExplosion;

	public TileEntityChungus() {
		tanks = new FluidTank[3];
		tanks[0] = new FluidTank(Fluids.STEAM, 1_000);
		tanks[1] = new FluidTank(Fluids.SPENTSTEAM, 1_000);
		tanks[2] = new FluidTank(Fluids.SPENTSTEAM, 1_000);
		this.updateTankSizes();

		Random rand = new Random();
		audioDesync = rand.nextFloat() * 0.05F;
	}

	@Override
	public String getConfigName() {
		return "steamturbineLeviathan";
	}

	@Override
	public void readIfPresent(JsonObject obj) {
		maxEfficiency = IConfigurableMachine.grab(obj, "D:maxEfficiency", maxEfficiency);
		ratedFlow = Math.max(IConfigurableMachine.grab(obj, "I:ratedFlow", ratedFlow), 1);
		autoStartTicksBasic = IConfigurableMachine.grab(obj, "I:autoStartTicksBasic", autoStartTicksBasic);
		autoStartTicksAdvanced = IConfigurableMachine.grab(obj, "I:autoStartTicksAdvanced", autoStartTicksAdvanced);
		inputTankSize = IConfigurableMachine.grab(obj, "I:inputTankSize", inputTankSize);
		outputTankSize = IConfigurableMachine.grab(obj, "I:outputTankSize", outputTankSize);
		efficiency = IConfigurableMachine.grab(obj, "D:efficiency", efficiency);
	}

	@Override
	public void writeConfig(JsonWriter writer) throws IOException {
		writer.name("INFO").value("leviathan steam turbine, maxEfficiency is reached without vibration, ratedFlow is the steam flow at a fully open valve in mB of water per tick. The autoStartTicks are the time from standstill to a fully open valve with a control module. inputTankSize, outputTankSize and efficiency only apply to turbines placed before the rework, which consume all available steam per tick");
		writer.name("D:maxEfficiency").value(maxEfficiency);
		writer.name("I:ratedFlow").value(ratedFlow);
		writer.name("I:autoStartTicksBasic").value(autoStartTicksBasic);
		writer.name("I:autoStartTicksAdvanced").value(autoStartTicksAdvanced);
		writer.name("I:inputTankSize").value(inputTankSize);
		writer.name("I:outputTankSize").value(outputTankSize);
		writer.name("D:efficiency").value(efficiency);
	}

	@Override
	public void updateEntity() {

		if(!worldObj.isRemote) {

			if(classic) {
				this.updateClassic();
				return;
			}

			this.updateTankSizes();
			this.maxFlow = ratedFlow;

			if(--foundationTimer <= 0) {
				foundationTimer = 100;
				this.checkFoundation();
				this.markChanged();
			}

			this.setupPowerPorts(getPowerPorts());
			this.setupFluidPorts(getFluidPorts());
			this.updatePortPOFIFO();
			this.updateBypassPort();

			this.powerBuffer = this.powerProduced = 0;
			this.info = new double[3];

			if(damaged) {
				this.stopMachine();
				networkPackNT(150);
				return;
			}

			this.autoRemaining = -1;
			if(auto) this.updateAuto();
			if(autoBypass) bypassTarget = MathHelper.clamp_double((getPressure() - 0.85D) / 0.15D * 100D, 0D, 100D);

			valve += MathHelper.clamp_double(valveTarget - valve, -0.5D, 0.5D);
			bypass += MathHelper.clamp_double(bypassTarget - bypass, -1D, 1D);
			warm += MathHelper.clamp_double(valve - warm, -0.05D, 0.05D);

			this.updateSteam();
			this.updateBypass();
			this.mergeBypass();
			this.updateRotor();
			this.updateVibration();
			this.updateTrips();

			if(tripped && rpm > 1000) powerBuffer += (long) (COASTDOWN_POWER * rpm / RATED_RPM);
			this.powerProduced = this.powerBuffer;

			networkPackNT(150);

		} else {

			if(classic) {
				// Fan accelerates with a random offset to ensure the audio doesn't perfectly align, makes for a more pleasant hum
				float acceleration = turnTimer > 0 ? 0.075F + audioDesync : -0.1F;
				this.fanAcceleration = Math.max(0F, Math.min(25F, this.fanAcceleration + acceleration));
			} else {
				float targetSpeed = (float) (rpm / RATED_RPM * 25D);
				this.fanAcceleration += (targetSpeed - this.fanAcceleration) * 0.2F;
				if(targetSpeed <= 0 && this.fanAcceleration < 0.01F) this.fanAcceleration = 0F;
			}

			this.shakeGround();

			this.lastRotor = this.rotor;
			this.rotor += this.fanAcceleration;

			if(this.rotor >= 360) {
				this.rotor -= 360;
				this.lastRotor -= 360;
			}

			if(classic ? turnTimer > 0 : flow > 0) {
				Random rand = worldObj.rand;
				ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
				ForgeDirection side = dir.getRotation(ForgeDirection.UP);

				int count = classic ? 10 : MathHelper.clamp_int((int) Math.ceil(flow / maxFlow * 10D), 1, 10);
				for(int i = 0; i < count; i++) {
					worldObj.spawnParticle("cloud",
							xCoord + 0.5 + dir.offsetX * (rand.nextDouble() + 1.25) + rand.nextGaussian() * side.offsetX * 0.65,
							yCoord + 2.5 + rand.nextGaussian() * 0.65,
							zCoord + 0.5 + dir.offsetZ * (rand.nextDouble() + 1.25) + rand.nextGaussian() * side.offsetZ * 0.65,
							-dir.offsetX * 0.2, 0, -dir.offsetZ * 0.2);
				}
			}

			float turbineSpeed = this.fanAcceleration / 25F;
			float loudness = Math.min(turbineSpeed, 1F);
			float shake = (float) getShake();
			audio = updateLoop(audio, NTMSounds.TURBINE_LEVI_LOOP, classic ? 0.5F * loudness : loudness, classic ? 20F : 48F, classic ? 0F : 1F, 0.25F + (classic ? 0.75F : 0.75F + audioDesync) * turbineSpeed);
			hum = updateLoop(hum, NTMSounds.TURBINE_HUM_LOOP, classic ? 0F : 0.85F * loudness * loudness, 128F, 1.7F, 0.5F + 0.5F * turbineSpeed);
			rattle = updateLoop(rattle, NTMSounds.TURBINE_VIBRATION_LOOP, Math.min(shake * 1.6F, 1F), 96F, 1.4F, 0.75F + 0.35F * turbineSpeed);
		}
	}

	protected void updateClassic() {

		this.setupPowerPorts(getPowerPorts());
		this.setupFluidPorts(getFluidPorts());
		this.updatePortPOFIFO();

		this.powerBuffer = 0;
		this.info = new double[3];

		if(damaged) {
			networkPackNT(150);
			return;
		}

		boolean operational = false;
		FluidType in = tanks[0].getTankType();
		boolean valid = false;
		if(in.hasTrait(FT_Coolable.class)) {
			FT_Coolable trait = in.getTrait(FT_Coolable.class);
			double eff = trait.getEfficiency(CoolingType.TURBINE) * efficiency; //85% efficiency by default
			if(eff > 0) {
				tanks[1].setTankType(trait.coolsTo);
				int inputOps = tanks[0].getFill() / trait.amountReq;
				int outputOps = (tanks[1].getMaxFill() - tanks[1].getFill()) / trait.amountProduced;
				int ops = Math.min(inputOps, outputOps);
				tanks[0].setFill(tanks[0].getFill() - ops * trait.amountReq);
				tanks[1].setFill(tanks[1].getFill() + ops * trait.amountProduced);
				this.powerBuffer += (ops * trait.heatEnergy * eff);
				info[0] = ops * trait.amountReq;
				info[1] = ops * trait.amountProduced;
				info[2] = ops * trait.heatEnergy * eff;
				valid = true;
				operational = ops > 0;
			}
		}

		if(!valid) tanks[1].setTankType(Fluids.NONE);

		turnTimer--;

		if(operational) turnTimer = 25;
		networkPackNT(150);
	}

	private static double getWaterPerOp(FluidType type, FT_Coolable trait) {
		SteamGrade grade = SteamGrade.fromFluid(type);
		return trait.amountReq / (grade != null ? grade.perWater : 1D);
	}

	private static FT_Coolable getTurbineTrait(FluidType type) {
		if(!type.hasTrait(FT_Coolable.class)) return null;
		FT_Coolable trait = type.getTrait(FT_Coolable.class);
		return trait.getEfficiency(CoolingType.TURBINE) > 0 && trait.amountReq > 0 && trait.amountProduced > 0 ? trait : null;
	}

	protected static double getFillShare(FluidTank tank) {
		return tank.getMaxFill() <= 0 ? 0D : (double) tank.getFill() / tank.getMaxFill();
	}

	// every tank holds 20 ticks of the rated flow, measured in its own fluid
	protected void updateTankSizes() {
		if(classic) return;

		FluidType in = tanks[0].getTankType();
		FT_Coolable trait = getTurbineTrait(in);

		tanks[1].setTankType(trait != null ? trait.coolsTo : Fluids.NONE);

		double water = ratedFlow * 20D;
		double ops = trait != null ? water / getWaterPerOp(in, trait) : 0D;
		resizeTank(tanks[0], trait != null ? ops * trait.amountReq : water);
		resizeTank(tanks[1], trait != null ? ops * trait.amountProduced : water);
		resizeTank(tanks[2], water);
	}

	private static void resizeTank(FluidTank tank, double size) {
		int max = (int) MathHelper.clamp_double(size, 1_000D, 1_000_000_000D);
		if(tank.getMaxFill() != max) tank.changeTankSize(max);
	}

	protected void updateSteam() {
		FluidType in = tanks[0].getTankType();
		FT_Coolable trait = getTurbineTrait(in);
		int ops = 0;
		double waterPerOp = 1D;
		double supplySample = 0D;

		if(trait != null) {
			waterPerOp = getWaterPerOp(in, trait);
			int possible = Math.min(tanks[0].getFill() / trait.amountReq, (tanks[1].getMaxFill() - tanks[1].getFill()) / trait.amountProduced);

			opsBuffer += getWantedFlow() / waterPerOp;
			int wanted = (int) Math.min(opsBuffer, Integer.MAX_VALUE);
			opsBuffer -= wanted;
			ops = Math.min(wanted, possible);
			supplySample = wanted > 0 ? (double) ops / wanted : possible > 0 ? 1D : 0D;

			if(ops > 0) {
				tanks[0].setFill(tanks[0].getFill() - ops * trait.amountReq);
				tanks[1].setFill(tanks[1].getFill() + ops * trait.amountProduced);
			}

			// a wide open valve wastes the pressure, and a full condenser pushes back against the blades
			double pressure = MathHelper.clamp_double((getPressure() - LOW_PRESSURE) / (GOOD_PRESSURE - LOW_PRESSURE), 0D, 1D);
			double best = BASE_EFFICIENCY + (maxEfficiency - BASE_EFFICIENCY) * pressure;
			double targetEfficiency = best - 0.3D * vibration / 100D - 0.15D * (1D - getVacuum());
			currentEfficiency += (MathHelper.clamp_double(targetEfficiency, 0.5D, Math.max(maxEfficiency, 0.5D)) - currentEfficiency) * 0.05D;

			double energy = 0D;
			if(synced) {
				energy = (double) ops * trait.heatEnergy * trait.getEfficiency(CoolingType.TURBINE) * currentEfficiency;
				powerBuffer += (long) energy;
			}

			info[0] = (double) ops * trait.amountReq;
			info[1] = (double) ops * trait.amountProduced;
			info[2] = energy;
		}

		supplyRatio += (supplySample - supplyRatio) * 0.1D;
		flow += (ops * waterPerOp - flow) * 0.1D;
		if(flow < 0.05D) flow = 0D;
	}

	protected double getWantedFlow() {
		double flow = ratedFlow * (valve / 100D) * (valve / 100D);
		// the governor keeps the flow steady while speeding up, under load the pressure decides and finds its own balance
		return synced ? flow * Math.min(getPressure() / NOMINAL_PRESSURE, 1.3D) : flow;
	}

	/** Steam pressure in front of the turbine, 0 to 1 */
	public double getPressure() {
		return getFillShare(tanks[0]);
	}

	/** 1 with an empty condenser, drops once the exhaust steam isn't taken away quickly enough */
	public double getVacuum() {
		return MathHelper.clamp_double(1D - (getFillShare(tanks[1]) - 0.25D) / 0.75D, 0D, 1D);
	}

	protected void updateBypass() {
		SteamGrade grade = SteamGrade.fromFluid(tanks[0].getTankType());
		if(grade == null || grade.steam() != tanks[0].getTankType()) return;

		int steam = (int) Math.max(1D, grade.perWater);
		int water = (int) Math.max(1D, Math.round(steam / grade.perWater));

		bypassBuffer += ratedFlow * bypass / 100D / water;
		int wanted = (int) bypassBuffer;
		bypassBuffer -= wanted;
		int ops = Math.min(wanted, Math.min(tanks[0].getFill() / steam, (tanks[2].getMaxFill() - tanks[2].getFill()) / water));
		if(ops <= 0) return;

		tanks[0].setFill(tanks[0].getFill() - ops * steam);
		tanks[2].setFill(tanks[2].getFill() + ops * water);
	}

	// without a cascade the exhaust is the same fluid, so the bypass can use the exhaust ports as well
	protected void mergeBypass() {
		if(tanks[1].getTankType() != tanks[2].getTankType()) return;
		int moved = Math.min(tanks[2].getFill(), tanks[1].getMaxFill() / 2 - tanks[1].getFill());
		if(moved <= 0) return;
		tanks[2].setFill(tanks[2].getFill() - moved);
		tanks[1].setFill(tanks[1].getFill() + moved);
	}

	public boolean isBypassBlocked() {
		return bypass > 0 && getFillShare(tanks[2]) >= 0.99D;
	}

	protected void updateRotor() {

		if(synced) {
			rpm = RATED_RPM;
			lowFlowTimer = flow < ratedFlow * NO_LOAD_SHARE * 0.1D ? lowFlowTimer + 1 : 0;

			if(lowFlowTimer > 200) {
				lowFlowTimer = 0;
				synced = false;
				playSound("hbm:block.reactorStart", 2.0F, 0.85F);
			}
			return;
		}

		double target = RATED_RPM * getWantedFlow() * supplyRatio / (ratedFlow * NO_LOAD_SHARE);
		rpm += MathHelper.clamp_double((target - rpm) * 0.004D, -1D, 1.5D);
		if(rpm < 1D && target < 1D) rpm = 0D;
		if(rpm > 2500D) phase = MathHelper.wrapAngleTo180_double(phase + (rpm - RATED_RPM) * 0.1D + 0.3D);
	}

	private AudioWrapper updateLoop(AudioWrapper loop, String sound, float volume, float range, float spread, float pitch) {
		if(volume <= 0F) {
			if(loop != null) loop.stopSound();
			return null;
		}

		boolean start = loop == null || !loop.isPlaying();
		if(start) {
			if(loop != null) loop.stopSound();
			loop = MainRegistry.proxy.getLoopedSound(sound, xCoord, yCoord, zCoord, 1.0F, range, 1.0F, 20).setSpread(spread);
		}
		loop.updateVolume(getVolume(volume));
		loop.updatePitch(pitch);
		loop.keepAlive();
		if(start) loop.startSound();
		return loop;
	}

	private void stopLoops() {
		audio = updateLoop(audio, null, 0F, 0F, 0F, 0F);
		hum = updateLoop(hum, null, 0F, 0F, 0F, 0F);
		rattle = updateLoop(rattle, null, 0F, 0F, 0F, 0F);
	}

	/** How hard the turbine shakes, 1 is the vibration at which it trips */
	public double getShake() {
		return classic || damaged ? 0D : MathHelper.clamp_double((vibration - FELT_VIBRATION) / (TRIP_VIBRATION - FELT_VIBRATION), 0D, 1.5D);
	}

	protected void shakeGround() {
		double shake = getShake();
		if(shake <= 0D) return;
		EntityPlayer player = MainRegistry.proxy.me();
		if(player == null || !player.onGround || player.ridingEntity != null || player.capabilities.isFlying) return;
		double distance = player.getDistance(xCoord + 0.5, yCoord, zCoord + 0.5);
		if(distance < SHAKE_RANGE) MainRegistry.proxy.shakeGround(shake * Math.pow(1D - distance / SHAKE_RANGE, 1.5D));
	}

	protected void updateVibration() {
		double target = 0D;

		if(rpm >= 10D) {
			target = 5D;
			if(!synced) target += TRIP_VIBRATION * Math.max(getResonance(CRITICAL_LOW), getResonance(CRITICAL_HIGH));
			target += Math.max(0D, valve - warm - 5D) * 3D;
			target += Math.max(0D, rpm - 3150D) * 0.5D;
			target *= foundation;
		}

		vibration += (target - vibration) * 0.01D;
		if(vibration < 0.01D) vibration = 0D;
	}

	private double getResonance(double critical) {
		double distance = Math.abs(rpm - critical);
		return distance >= CRITICAL_WIDTH ? 0D : 0.5D * (1D + Math.cos(Math.PI * distance / CRITICAL_WIDTH));
	}

	protected void updateTrips() {
		exhaustTimer = valve > 0 && getFillShare(tanks[1]) >= 0.99D ? exhaustTimer + 1 : 0;

		if(autoTrip) {
			damage = Math.max(0D, damage - 0.02D);
			// a trip only closes the valve, so there is nothing left to trip once it is closed
			if(tripped || valve <= 0) return;
			if(vibration > TRIP_VIBRATION) this.trip(TripReason.VIBRATION);
			else if(rpm > TRIP_RPM) this.trip(TripReason.OVERSPEED);
			else if(exhaustTimer > 40) this.trip(TripReason.EXHAUST);
			return;
		}

		if(vibration > TRIP_VIBRATION) damage += (vibration - TRIP_VIBRATION) * 0.05D;
		else damage = Math.max(0D, damage - 0.02D);

		if(damage >= 100D || rpm > BREAK_RPM) this.breakDown();
	}

	// the time that isn't needed for speeding up is split between warming up and opening the valve
	protected int getAutoPhaseTicks() {
		return Math.max(((autoLevel >= 2 ? autoStartTicksAdvanced : autoStartTicksBasic) - RUNUP_TICKS) / 2, 1);
	}

	protected void updateAuto() {

		int phaseTicks = getAutoPhaseTicks();
		boolean heating = !tripped && valve > 0 && supplyRatio > 0.9D;
		warmUpTimer = synced ? phaseTicks : MathHelper.clamp_int(warmUpTimer + (heating ? 1 : -1), 0, phaseTicks);

		if(tripped) {
			if(autoLevel >= 2 && ++resetTimer >= 600 && vibration < TRIP_VIBRATION * 0.75D) this.commandReset();
			return;
		}

		double exhaust = getFillShare(tanks[1]);

		if(synced) {
			autoRun = false;
			double rate = 90D / phaseTicks;
			// closes the valve when the condenser can't keep up instead of running into the exhaust trip
			double limit = Math.min(Math.min(100D, warm + 4D), (1D - exhaust) / 0.3D * 100D);
			// the basic module just opens the valve, the advanced one at least tries to keep some pressure
			if(autoLevel >= 2 && getPressure() < 0.5D) rate = getPressure() < 0.45D && valveTarget > 15D ? -rate : 0D;
			valveTarget = MathHelper.clamp_double(valveTarget + rate, 0D, Math.max(limit, 0D));
			if(rate <= 0D) return;
			autoRemaining = (int) Math.ceil((100D - valveTarget) / rate / 20D);
			return;
		}

		double input = getFillShare(tanks[0]);

		if(!autoRun) {
			valveTarget = input < 0.02D || exhaust > 0.9D || rpm > 700D ? 0D : 4.5D;

			// speeding up takes about as much steam as the tank can hold
			boolean ready = warmUpTimer >= phaseTicks || rpm > CRITICAL_LOW + CRITICAL_WIDTH;
			if(ready && supplyRatio > 0.9D && input >= 0.65D && exhaust <= 0.9D && vibration < TRIP_VIBRATION * 0.75D) autoRun = true;
			if(heating && warmUpTimer < phaseTicks) autoRemaining = (phaseTicks * 2 - warmUpTimer + RUNUP_TICKS) / 20;
			return;
		}

		if(supplyRatio < 0.9D || exhaust > 0.9D) {
			autoRun = false;
			return;
		}

		// stays slightly off the rated speed, otherwise the phase takes forever to come around
		valveTarget = rpm <= 2930D ? 10.5D : rpm < 3010D ? 10.1D : 10D;
		autoRemaining = (int) (Math.max(RATED_RPM - rpm, 0D) / 1.5D + 400D + phaseTicks) / 20;
		if(Math.abs(rpm - RATED_RPM) <= 20D && Math.abs(phase) <= 10D) this.commandSync();
	}

	protected void trip(TripReason reason) {
		synced = false;
		valve = valveTarget = 0D;
		tripped = true;
		tripReason = reason;
		autoRun = false;
		resetTimer = 0;
		exhaustTimer = 0;
		playSound("hbm:alarm.klaxon", 3.0F, 1.0F);
	}

	protected void breakDown() {
		damaged = true;
		damage = 0D;
		this.stopMachine();
		this.markChanged();
		worldObj.newExplosion(null, xCoord + 0.5, yCoord + 2, zCoord + 0.5, 5F, false, false);
		ExplosionLarge.spawnParticlesRadial(worldObj, xCoord + 0.5, yCoord + 2, zCoord + 0.5, 30);
		playSound(NTMSounds.METAL_IMPACT, 5.0F, 0.75F);
	}

	protected void stopMachine() {
		synced = false;
		autoRun = false;
		rpm = vibration = flow = phase = 0D;
		valve = valveTarget = warm = 0D;
		bypass = bypassTarget = 0D;
		supplyRatio = opsBuffer = bypassBuffer = 0D;
		warmUpTimer = resetTimer = exhaustTimer = lowFlowTimer = 0;
		autoRemaining = -1;
	}

	private void playSound(String sound, float volume, float pitch) {
		worldObj.playSoundEffect(xCoord + 0.5, yCoord + 1.5, zCoord + 0.5, sound, getVolume(volume), pitch);
	}

	private static boolean isInvalidNumber(double value) {
		return Double.isNaN(value) || Double.isInfinite(value);
	}

	private static double roundPercent(double percent) {
		return MathHelper.clamp_double(Math.round(percent * 10D) / 10D, 0D, 100D);
	}

	public boolean commandValve(double percent) {
		if(classic || isInvalidNumber(percent) || damaged || tripped) return false;
		auto = false;
		autoRun = false;
		valveTarget = roundPercent(percent);
		return true;
	}

	public boolean commandBypass(double percent) {
		if(classic || isInvalidNumber(percent) || damaged) return false;
		autoBypass = false;
		bypassTarget = roundPercent(percent);
		return true;
	}

	public boolean canSync() {
		return !classic && !damaged && !tripped && !synced && Math.abs(rpm - RATED_RPM) <= SYNC_RANGE;
	}

	public boolean commandSync() {
		if(!canSync()) return false;
		double kick = Math.abs(phase) / 180D * 150D + Math.max(0D, Math.abs(rpm - RATED_RPM) - 30D) * 0.5D;
		vibration += kick;
		synced = true;
		rpm = RATED_RPM;
		phase = 0D;
		lowFlowTimer = 0;
		playSound(NTMSounds.METAL_IMPACT, kick > 30D ? 4.0F : 2.0F, kick > 30D ? 0.6F : 1.0F);
		return true;
	}

	public boolean commandTrip() {
		if(classic || damaged || tripped) return false;
		auto = false;
		this.trip(TripReason.MANUAL);
		return true;
	}

	public boolean commandReset() {
		if(damaged || !tripped) return false;
		tripped = false;
		tripReason = null;
		return true;
	}

	public void commandAuto(boolean on) {
		if(classic || auto == on || on && autoLevel <= 0) return;
		auto = on;
		autoRun = false;
		warmUpTimer = 0;
	}

	public boolean commandGrade(FluidType type) {
		if(!classic && rpm >= 100) return false;
		tanks[0].setTankType(type);
		return true;
	}

	public static ItemStack getModule(int level) {
		if(level == 1) return new ItemStack(ModItems.turbine_control_basic);
		if(level == 2) return new ItemStack(ModItems.turbine_control_advanced);
		return null;
	}

	public static int getModuleLevel(ItemStack stack) {
		if(stack == null) return 0;
		return stack.getItem() == ModItems.turbine_control_basic ? 1 : stack.getItem() == ModItems.turbine_control_advanced ? 2 : 0;
	}

	// returns the module that was installed before
	public ItemStack changeModule(int level) {
		ItemStack old = getModule(autoLevel);
		autoLevel = level;
		auto = auto && level > 0;
		autoRun = false;
		warmUpTimer = 0;
		this.markChanged();
		return old;
	}

	@Override
	public boolean hasPermission(EntityPlayer player) {
		return !isInvalid() && player.getDistanceSq(xCoord + 0.5, yCoord + 1.5, zCoord + 0.5) < 20 * 20;
	}

	@Override
	public void receiveControl(EntityPlayer player, NBTTagCompound data) {
		if(classic) return;
		if(data.hasKey("valve")) this.commandValve(valveTarget + data.getDouble("valve"));
		if(data.hasKey("bypass")) this.commandBypass(bypassTarget + data.getDouble("bypass"));
		if(data.hasKey("setvalve")) this.commandValve(data.getDouble("setvalve"));
		if(data.hasKey("setbypass")) this.commandBypass(data.getDouble("setbypass"));
		if(data.hasKey("sync")) this.commandSync();
		if(data.hasKey("trip")) this.commandTrip();
		if(data.hasKey("reset")) this.commandReset();
		if(data.hasKey("auto")) this.commandAuto(data.getBoolean("auto"));
		if(data.hasKey("autoBypass")) autoBypass = data.getBoolean("autoBypass");
		if(data.hasKey("autoTrip")) autoTrip = data.getBoolean("autoTrip");
		this.markChanged();
	}

	@Override
	public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return null;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return new GUIChungus(this);
	}

	public String getStatusKey() {
		if(damaged) return "gui.leviathan.status.damaged";
		if(tripped) return "gui.leviathan.status.trip." + (tripReason != null ? tripReason : TripReason.MANUAL).name().toLowerCase(Locale.US);
		if(auto && synced && autoRemaining > 0) return "gui.leviathan.status.loading";
		if(synced) return "gui.leviathan.status.synced";
		if(auto) {
			if(autoRun) return "gui.leviathan.status.runup";
			return autoRemaining >= 0 ? "gui.leviathan.status.warmup" : "gui.leviathan.status.waiting";
		}
		if(canSync()) return "gui.leviathan.status.ready";
		if(valve <= 0) return rpm < 10 ? "gui.leviathan.status.stopped" : "gui.leviathan.status.coasting";
		return "gui.leviathan.status.spinning";
	}

	protected void checkFoundation() {
		ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
		ForgeDirection rot = dir.getRotation(ForgeDirection.UP);
		int total = 0;
		int good = 0;

		for(int length = -10; length <= 3; length++) {
			int width = length >= 0 ? 2 : 1;
			for(int side = -width; side <= width; side++) {
				int x = xCoord + dir.offsetX * length + rot.offsetX * side;
				int z = zCoord + dir.offsetZ * length + rot.offsetZ * side;
				if(!worldObj.blockExists(x, yCoord - 1, z)) return;
				total++;
				if(isFoundation(worldObj.getBlock(x, yCoord - 1, z))) good++;
			}
		}

		foundation = 1.6D - 0.6D * good / total;
	}

	private static boolean isFoundation(Block block) {
		if(!block.isNormalCube()) return false;
		if(block.getMaterial() != Material.rock && block.getMaterial() != Material.iron) return false;
		return block.getExplosionResistance(null) >= ModBlocks.concrete.getExplosionResistance(null);
	}

	public int getFoundationPercent() {
		return (int) Math.round((1.6D - foundation) / 0.6D * 100D);
	}

	protected void updateBypassPort() {
		if(bypassPort == null) {
			bypassPort = TilePort.oneToMany(bypassSender, 1, PortDef.combine(getBypassPorts()))[0];
			bypassPort.setupType(Fluids.SPENTSTEAM.getNetworkProvider());
		}
		bypassPort.update(worldObj);
		bypassPort.checkProvide(worldObj);
	}

	// separate provider, otherwise the exhaust network could drain the bypass tank when both hold spent steam
	protected class BypassSender implements IFluidStandardSenderMK2 {

		@Override public FluidTank[] getSendingTanks() { return new FluidTank[] {tanks[2]}; }
		@Override public FluidTank[] getAllTanks() { return getSendingTanks(); }
		@Override public boolean isLoaded() { return TileEntityChungus.this.isLoaded() && !TileEntityChungus.this.isInvalid(); }
	}

	public static enum TripReason {
		VIBRATION,
		OVERSPEED,
		EXHAUST,
		MANUAL
	}

	public PortDef[] getFluidPorts() {
		if(fluidPorts == null) {
			ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
			ForgeDirection rot = dir.getRotation(ForgeDirection.UP);
			
			fluidPorts = new PortDef[] {
					PortDef.make(xCoord + dir.offsetX * 4, yCoord + 2, zCoord + dir.offsetZ * 4, dir),
					PortDef.make(xCoord + rot.offsetX * 2, yCoord, zCoord + rot.offsetZ * 2, rot),
					PortDef.make(xCoord - rot.offsetX * 2, yCoord, zCoord - rot.offsetZ * 2, rot.getOpposite()),
			};
		}
		return fluidPorts;
	}

	/** Lang key for what the port block at this position is used for, null if it isn't a port */
	public String getPortKey(int x, int y, int z) {
		if(isPort(getFluidPorts(), x, y, z)) return "gui.leviathan.port.steam";
		if(isPort(getPowerPorts(), x, y, z)) return "gui.leviathan.port.power";
		if(!classic && isPort(getBypassPorts(), x, y, z)) return "gui.leviathan.port.bypass";
		return null;
	}

	private static boolean isPort(PortDef[] ports, int x, int y, int z) {
		for(PortDef port : ports) for(BlockPos pos : port.portPositions) if(pos.getX() == x && pos.getY() == y && pos.getZ() == z) return true;
		return false;
	}

	public PortDef[] getBypassPorts() {
		if(bypassPorts == null) {
			ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
			ForgeDirection rot = dir.getRotation(ForgeDirection.UP);

			bypassPorts = new PortDef[] {
					PortDef.make(xCoord - dir.offsetX * 2 + rot.offsetX, yCoord, zCoord - dir.offsetZ * 2 + rot.offsetZ, rot),
					PortDef.make(xCoord - dir.offsetX * 2 - rot.offsetX, yCoord, zCoord - dir.offsetZ * 2 - rot.offsetZ, rot.getOpposite()),
			};
		}
		return bypassPorts;
	}

	public PortDef[] getPowerPorts() {
		if(powerPorts == null) {
			ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
			
			powerPorts = new PortDef[] {
					PortDef.make(xCoord - dir.offsetX * 10, yCoord, zCoord - dir.offsetZ * 10, dir.getOpposite()),
			};
		}
		return powerPorts;
	}

	public DirPos[] getConPos() {
		ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
		ForgeDirection rot = dir.getRotation(ForgeDirection.UP);
		return new DirPos[] {
				new DirPos(xCoord + dir.offsetX * 5, yCoord + 2, zCoord + dir.offsetZ * 5, dir),
				new DirPos(xCoord + rot.offsetX * 3, yCoord, zCoord + rot.offsetZ * 3, rot),
				new DirPos(xCoord - rot.offsetX * 3, yCoord, zCoord - rot.offsetZ * 3, rot.getOpposite())
		};
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		buf.writeBoolean(this.classic);
		buf.writeInt(this.turnTimer);
		buf.writeLong(this.powerProduced);

		for(FluidTank tank : tanks) tank.serialize(buf);

		buf.writeBoolean(this.damaged);
		buf.writeBoolean(this.synced);
		buf.writeBoolean(this.tripped);
		buf.writeBoolean(this.autoTrip);
		buf.writeBoolean(this.auto);
		buf.writeBoolean(this.autoBypass);
		buf.writeBoolean(this.autoRun);
		buf.writeByte(this.tripReason != null ? this.tripReason.ordinal() : -1);
		buf.writeInt(this.maxFlow);
		buf.writeByte(this.autoLevel);
		buf.writeInt(this.autoRemaining);

		buf.writeDouble(this.rpm);
		buf.writeDouble(this.vibration);
		buf.writeDouble(this.valve);
		buf.writeDouble(this.valveTarget);
		buf.writeDouble(this.bypass);
		buf.writeDouble(this.bypassTarget);
		buf.writeDouble(this.phase);
		buf.writeDouble(this.damage);
		buf.writeDouble(this.foundation);
		buf.writeDouble(this.flow);
		buf.writeDouble(this.currentEfficiency);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		this.classic = buf.readBoolean();
		this.turnTimer = buf.readInt();
		this.powerBuffer = buf.readLong();

		for(FluidTank tank : tanks) tank.deserialize(buf);

		this.damaged = buf.readBoolean();
		this.synced = buf.readBoolean();
		this.tripped = buf.readBoolean();
		this.autoTrip = buf.readBoolean();
		this.auto = buf.readBoolean();
		this.autoBypass = buf.readBoolean();
		this.autoRun = buf.readBoolean();
		byte reason = buf.readByte();
		this.tripReason = reason < 0 ? null : EnumUtil.grabEnumSafely(TripReason.class, reason);
		this.maxFlow = buf.readInt();
		this.autoLevel = buf.readByte();
		this.autoRemaining = buf.readInt();

		this.rpm = buf.readDouble();
		this.vibration = buf.readDouble();
		this.valve = buf.readDouble();
		this.valveTarget = buf.readDouble();
		this.bypass = buf.readDouble();
		this.bypassTarget = buf.readDouble();
		this.phase = buf.readDouble();
		this.damage = buf.readDouble();
		this.foundation = buf.readDouble();
		this.flow = buf.readDouble();
		this.currentEfficiency = buf.readDouble();
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		classic = !nbt.hasKey("classic") || nbt.getBoolean("classic");
		if(classic) {
			tanks[0].changeTankSize(inputTankSize);
			tanks[1].changeTankSize(outputTankSize);
		}
		tanks[0].readFromNBT(nbt, "water");
		tanks[1].readFromNBT(nbt, "steam");
		if(nbt.hasKey("bypassTank")) tanks[2].readFromNBT(nbt, "bypassTank");
		this.updateTankSizes();
		powerBuffer = nbt.getLong("power");
		damaged = nbt.getBoolean("damaged");

		if(classic) return;

		rpm = nbt.getDouble("rpm");
		vibration = nbt.getDouble("vibration");
		valve = nbt.getDouble("valve");
		valveTarget = nbt.getDouble("valveTarget");
		bypass = nbt.getDouble("bypass");
		bypassTarget = nbt.getDouble("bypassTarget");
		warm = nbt.getDouble("warm");
		phase = nbt.getDouble("phase");
		damage = nbt.getDouble("damage");
		foundation = nbt.getDouble("foundation");
		flow = nbt.getDouble("flow");
		supplyRatio = nbt.getDouble("supplyRatio");
		warmUpTimer = nbt.getInteger("warmUpTimer");
		resetTimer = nbt.getInteger("resetTimer");
		autoLevel = MathHelper.clamp_int(nbt.getInteger("autoLevel"), 0, 2);

		synced = nbt.getBoolean("synced");
		tripped = nbt.getBoolean("tripped");
		tripReason = tripped ? EnumUtil.grabEnumSafely(TripReason.class, nbt.getByte("tripReason")) : null;
		autoTrip = nbt.getBoolean("autoTrip");
		auto = nbt.getBoolean("auto");
		autoBypass = nbt.getBoolean("autoBypass");
		autoRun = nbt.getBoolean("autoRun");
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		tanks[0].writeToNBT(nbt, "water");
		tanks[1].writeToNBT(nbt, "steam");
		tanks[2].writeToNBT(nbt, "bypassTank");
		nbt.setLong("power", powerBuffer);
		nbt.setBoolean("damaged", damaged);
		nbt.setBoolean("classic", classic);
		if(classic) return;

		nbt.setDouble("rpm", rpm);
		nbt.setDouble("vibration", vibration);
		nbt.setDouble("valve", valve);
		nbt.setDouble("valveTarget", valveTarget);
		nbt.setDouble("bypass", bypass);
		nbt.setDouble("bypassTarget", bypassTarget);
		nbt.setDouble("warm", warm);
		nbt.setDouble("phase", phase);
		nbt.setDouble("damage", damage);
		nbt.setDouble("foundation", foundation);
		nbt.setDouble("flow", flow);
		nbt.setDouble("supplyRatio", supplyRatio);
		nbt.setInteger("warmUpTimer", warmUpTimer);
		nbt.setInteger("resetTimer", resetTimer);
		nbt.setInteger("autoLevel", autoLevel);

		nbt.setBoolean("synced", synced);
		nbt.setBoolean("tripped", tripped);
		nbt.setByte("tripReason", (byte) (tripReason != null ? tripReason.ordinal() : 0));
		nbt.setBoolean("autoTrip", autoTrip);
		nbt.setBoolean("auto", auto);
		nbt.setBoolean("autoBypass", autoBypass);
		nbt.setBoolean("autoRun", autoRun);
	}

	@Override
	public AxisAlignedBB getRenderBoundingBox() {
		return TileEntity.INFINITE_EXTENT_AABB;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public double getMaxRenderDistanceSquared() {
		return 65536.0D;
	}

	@Override
	public boolean canConnect(ForgeDirection dir) {
		return dir != ForgeDirection.UP && dir != ForgeDirection.DOWN && dir != ForgeDirection.UNKNOWN;
	}

	@Override
	public long getPower() {
		return powerBuffer;
	}

	@Override
	public long getMaxPower() {
		return powerBuffer;
	}

	@Override
	public void setPower(long power) {
		this.powerBuffer = power;
	}

	@Override
	@Optional.Method(modid = "OpenComputers")
	public String getComponentName() {
		return "ntm_turbine";
	}

	@Override
	public void onChunkUnload() {
		super.onChunkUnload();
		if(bypassPort != null) bypassPort.disableIfPresent(worldObj);
		this.stopLoops();
	}

	@Override
	public void invalidate() {
		super.invalidate();
		if(bypassPort != null && destroyPortsOnInvalidate) bypassPort.disableIfPresent(worldObj);
		this.stopLoops();
	}

	@Callback(direct = true, doc = "function():table -- Gets current tanks state. The format is the following: <input tank amount>, <input tank capacity>, <output tank amount>, <output tank capacity>")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getFluid(Context context, Arguments args) {
		return new Object[] {tanks[0].getFill(), tanks[0].getMaxFill(), tanks[1].getFill(), tanks[1].getMaxFill()};
	}

	@Callback(direct = true, doc = "function():number -- Gets the current input tank fluid type. 0 stands for steam, 1 for dense steam, 2 for super dense steam and 3 for ultra dense steam.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getType(Context context, Arguments args) {
		return CompatHandler.steamTypeToInt(tanks[0].getTankType());
	}

	@Callback(direct = true, limit = 4, doc = "function(type:number) -- Sets the input tank fluid type. Refer getType() for the accepted values information. Ignored while the rotor is turning at 100 RPM or more.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] setType(Context context, Arguments args) {
		commandGrade(CompatHandler.intToSteamType(args.checkInteger(0)));
		return new Object[] {};
	}

	@Callback(direct = true, doc = "function():number -- Gets the power buffer of the turbine.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getPower(Context context, Arguments args) {
		return new Object[] {powerProduced};
	}

	@Callback(direct = true, doc = "function():table -- Gets information about this turbine. The format is the following: <input tank amount>, <input tank capacity>, <output tank amount>, <output tank capacity>, <input tank fluid type>, <power>")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getInfo(Context context, Arguments args) {
		return new Object[] {tanks[0].getFill(), tanks[0].getMaxFill(), tanks[1].getFill(), tanks[1].getMaxFill(), CompatHandler.steamTypeToInt(tanks[0].getTankType())[0], powerProduced};
	}

	@Callback(direct = true, doc = "function():table -- Gets the state of the turbine. The format is the following: <rpm>, <vibration>, <valve>, <valve target>, <bypass>, <steam flow>, <synced>, <tripped>, <phase>")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getTurbineState(Context context, Arguments args) {
		return new Object[] {rpm, vibration, valve, valveTarget, bypass, flow, synced, tripped, phase};
	}

	@Callback(doc = "function(percent:number):boolean -- Sets the main valve target (0 to 100) and turns the auto start off.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] setValve(Context context, Arguments args) {
		return new Object[] {commandValve(args.checkDouble(0))};
	}

	@Callback(doc = "function(percent:number):boolean -- Sets the bypass target (0 to 100) and turns the auto bypass off.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] setBypass(Context context, Arguments args) {
		return new Object[] {commandBypass(args.checkDouble(0))};
	}

	@Callback(doc = "function():boolean -- Closes the generator breaker.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] sync(Context context, Arguments args) {
		return new Object[] {commandSync()};
	}

	@Callback(doc = "function():boolean -- Trips the turbine.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] trip(Context context, Arguments args) {
		return new Object[] {commandTrip()};
	}

	@Callback(doc = "function():boolean -- Resets the turbine after a trip.")
	@Optional.Method(modid = "OpenComputers")
	public Object[] reset(Context context, Arguments args) {
		return new Object[] {commandReset()};
	}

	@Override
	@Optional.Method(modid = "OpenComputers")
	public String[] methods() {
		return new String[] {
				"getFluid",
				"getType",
				"setType",
				"getPower",
				"getInfo",
				"getTurbineState",
				"setValve",
				"setBypass",
				"sync",
				"trip",
				"reset"
		};
	}

	@Override
	@Optional.Method(modid = "OpenComputers")
	public Object[] invoke(String method, Context context, Arguments args) throws Exception {
		switch(method) {
			case ("getFluid"):
				return getFluid(context, args);
			case ("getType"):
				return getType(context, args);
			case ("setType"):
				return setType(context, args);
			case ("getPower"):
				return getPower(context, args);
			case ("getInfo"):
				return getInfo(context, args);
			case ("getTurbineState"):
				return getTurbineState(context, args);
			case ("setValve"):
				return setValve(context, args);
			case ("setBypass"):
				return setBypass(context, args);
			case ("sync"):
				return sync(context, args);
			case ("trip"):
				return trip(context, args);
			case ("reset"):
				return reset(context, args);
		}
	throw new NoSuchMethodException();
	}

	@Override
	public FluidTank[] getSendingTanks() {
		return new FluidTank[] {tanks[1]};
	}

	@Override
	public FluidTank[] getReceivingTanks() {
		return new FluidTank[] {tanks[0]};
	}

	@Override
	public FluidTank[] getAllTanks() {
		if(classic) return new FluidTank[] {tanks[0], tanks[1]};
		return tanks;
	}

	@Override
	public void provideExtraInfo(NBTTagCompound data) {
		data.setBoolean(CompatEnergyControl.B_ACTIVE, info[1] > 0);
		data.setDouble(CompatEnergyControl.D_CONSUMPTION_MB, info[0]);
		data.setDouble(CompatEnergyControl.D_OUTPUT_MB, info[1]);
		data.setDouble(CompatEnergyControl.D_OUTPUT_HE, info[2]);
	}

	@Override
	public FluidTank getTankToPaste() {
		return null;
	}

	@Override
	public boolean isDamaged() { return damaged; }

	List<AStack> repair = new ArrayList<>();

	@Override
	public List<AStack> getRepairMaterials() {
		if(!repair.isEmpty()) return repair;

		repair.add(new OreDictStack(OreDictManager.STEEL.plateWelded(), 6));
		repair.add(new OreDictStack(OreDictManager.STEEL.pipe(), 8));
		repair.add(new OreDictStack(OreDictManager.ANY_RESISTANTALLOY.ingot(), 8));
		repair.add(new OreDictStack(OreDictManager.GOLD.wireDense(), 24));
		repair.add(new ComparableStack(ModItems.flywheel_beryllium));
		return repair;
	}

	@Override
	public void repair(EntityPlayer player) {
		damaged = false;
		damage = 0;
		this.stopMachine();
		tripped = false;
		tripReason = null;
		markDirty();
	}

	@Override
	public void tryExtinguish(World world, int x, int y, int z, EnumExtinguishType type) {}

	@Override
	public void transformTE(World world, int coordBaseMode) {
		classic = false;
		damaged = true;
	}

	@Override
	public void writeNBT(NBTTagCompound nbt) {
		if(damaged) nbt.setBoolean("damaged", true);
		if(autoLevel > 0) nbt.setInteger("autoLevel", autoLevel);
	}

	@Override
	public void readNBT(NBTTagCompound nbt) {
		damaged = nbt.getBoolean("damaged");
		autoLevel = MathHelper.clamp_int(nbt.getInteger("autoLevel"), 0, 2);
	}


	@Override
	public String[] getFunctionInfo() {
		String[] info = classic ? new String[] {
				PREFIX_VALUE + "output"
		} : new String[] {
				PREFIX_VALUE + "output",
				PREFIX_VALUE + "rpm",
				PREFIX_VALUE + "vibration",
				PREFIX_VALUE + "valve",
				PREFIX_VALUE + "bypass",
				PREFIX_VALUE + "flow",
				PREFIX_VALUE + "synced",
				PREFIX_VALUE + "tripped",
				PREFIX_VALUE + "tripreason",
				PREFIX_VALUE + "phase",
				PREFIX_VALUE + "valvetarget",
				PREFIX_VALUE + "pressure",
				PREFIX_VALUE + "vacuum",
				PREFIX_VALUE + "efficiency",
				PREFIX_VALUE + "bypasstarget",
				PREFIX_VALUE + "foundation",
				PREFIX_VALUE + "auto",
				PREFIX_VALUE + "autolevel",
				PREFIX_FUNCTION + "setvalve" + NAME_SEPARATOR + "percent",
				PREFIX_FUNCTION + "setbypass" + NAME_SEPARATOR + "percent",
				PREFIX_FUNCTION + "addvalve" + NAME_SEPARATOR + "percent (negative to close)",
				PREFIX_FUNCTION + "addbypass" + NAME_SEPARATOR + "percent (negative to close)",
				PREFIX_FUNCTION + "setgrade" + NAME_SEPARATOR + "0-3",
				PREFIX_FUNCTION + "sync",
				PREFIX_FUNCTION + "trip",
				PREFIX_FUNCTION + "reset",
				PREFIX_FUNCTION + "setauto" + NAME_SEPARATOR + "bool",
				PREFIX_FUNCTION + "setautobypass" + NAME_SEPARATOR + "bool",
				PREFIX_FUNCTION + "setautotrip" + NAME_SEPARATOR + "bool"
		};
		info = RORFluidUtil.addTankInfo(info, "input", 1);
		info = RORFluidUtil.addTankInfo(info, "output", 1);
		return info;
	}
	
	@Override
	public String provideRORValue(String name) {
		String fluidValue = RORFluidUtil.getTankValue(name, "input", tanks[0]);
		if(fluidValue != null) return fluidValue;
		fluidValue = RORFluidUtil.getTankValue(name, "output", tanks[1]);
		if(fluidValue != null) return fluidValue;

		if((PREFIX_VALUE + "output").equals(name)) return "" + this.powerProduced;
		if(classic) return null;
		if((PREFIX_VALUE + "rpm").equals(name)) return "" + Math.round(rpm);
		if((PREFIX_VALUE + "vibration").equals(name)) return "" + Math.round(vibration);
		if((PREFIX_VALUE + "valve").equals(name)) return "" + Math.round(valve);
		if((PREFIX_VALUE + "bypass").equals(name)) return "" + Math.round(bypass);
		if((PREFIX_VALUE + "flow").equals(name)) return "" + Math.round(flow);
		if((PREFIX_VALUE + "synced").equals(name)) return synced ? "1" : "0";
		if((PREFIX_VALUE + "tripped").equals(name)) return tripped ? "1" : "0";
		if((PREFIX_VALUE + "tripreason").equals(name)) return "" + (tripReason != null ? tripReason.ordinal() + 1 : 0);
		if((PREFIX_VALUE + "foundation").equals(name)) return "" + getFoundationPercent();
		if((PREFIX_VALUE + "auto").equals(name)) return auto ? "1" : "0";
		if((PREFIX_VALUE + "autolevel").equals(name)) return "" + autoLevel;
		if((PREFIX_VALUE + "pressure").equals(name)) return "" + Math.round(getPressure() * 100D);
		if((PREFIX_VALUE + "vacuum").equals(name)) return "" + Math.round(getVacuum() * 100D);
		if((PREFIX_VALUE + "efficiency").equals(name)) return "" + Math.round(currentEfficiency * 100D);
		if((PREFIX_VALUE + "valvetarget").equals(name)) return "" + Math.round(valveTarget);
		if((PREFIX_VALUE + "bypasstarget").equals(name)) return "" + Math.round(bypassTarget);
		if((PREFIX_VALUE + "phase").equals(name)) return "" + Math.round(phase);
		return null;
	}

	@Override
	public String runRORFunction(String name, String[] params) {
		if(classic) return null;
		if((PREFIX_FUNCTION + "setvalve").equals(name) && params.length > 0) this.commandValve(parsePercent(params[0], 0D));
		if((PREFIX_FUNCTION + "setbypass").equals(name) && params.length > 0) this.commandBypass(parsePercent(params[0], 0D));
		if((PREFIX_FUNCTION + "addvalve").equals(name) && params.length > 0) this.commandValve(valveTarget + parsePercent(params[0], -100D));
		if((PREFIX_FUNCTION + "addbypass").equals(name) && params.length > 0) this.commandBypass(bypassTarget + parsePercent(params[0], -100D));
		if((PREFIX_FUNCTION + "sync").equals(name)) this.commandSync();
		if((PREFIX_FUNCTION + "trip").equals(name)) this.commandTrip();
		if((PREFIX_FUNCTION + "reset").equals(name)) this.commandReset();
		if((PREFIX_FUNCTION + "setauto").equals(name) && params.length > 0) this.commandAuto(IRORInteractive.parseBool(params[0]));
		if((PREFIX_FUNCTION + "setautobypass").equals(name) && params.length > 0) autoBypass = IRORInteractive.parseBool(params[0]);
		if((PREFIX_FUNCTION + "setautotrip").equals(name) && params.length > 0) autoTrip = IRORInteractive.parseBool(params[0]);
		if((PREFIX_FUNCTION + "setgrade").equals(name) && params.length > 0) this.commandGrade(SteamGrade.values()[IRORInteractive.parseInt(params[0], 0, 3)].steam());
		this.markChanged();
		return null;
	}

	private static double parsePercent(String value, double min) {
		double percent;
		try { percent = Double.parseDouble(value); } catch(Exception x) { throw new RORFunctionException(EX_FORMAT); }
		if(isInvalidNumber(percent) || percent < min || percent > 100) throw new RORFunctionException(EX_FORMAT);
		return percent;
	}
}

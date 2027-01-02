package com.hbm.tileentity.machine.rbmk;

import api.hbm.fluidmk2.FluidNode;
import api.hbm.fluidmk2.IFluidStandardTransceiverMK2;
import api.hbm.redstoneoverradio.IRORInteractive;
import api.hbm.redstoneoverradio.IRORValueProvider;
import api.hbm.tile.IInfoProviderEC;

import com.hbm.blocks.ModBlocks;
import com.hbm.entity.projectile.EntityRBMKDebris.DebrisType;
import com.hbm.handler.CompatHandler;
import com.hbm.handler.threading.PacketThreading;
import com.hbm.interfaces.IControlReceiver;
import com.hbm.inventory.container.ContainerRBMKGeneric;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.gui.GUIRBMKBoiler;
import com.hbm.main.MainRegistry;
import com.hbm.module.portmanager.ModulePortManFluidAdaptive;
import com.hbm.packet.toclient.AuxParticlePacketNT;
import com.hbm.tileentity.TilePort;
import com.hbm.tileentity.machine.plant.SteamGrade;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKConsole.ColumnType;
import com.hbm.uninos.UniNodespace;
import com.hbm.util.RORFluidUtil;
import com.hbm.util.BobMathUtil;
import com.hbm.util.CompatEnergyControl;
import com.hbm.util.fauxpointtwelve.DirPos;
import cpw.mods.fml.common.Optional;
import cpw.mods.fml.common.network.NetworkRegistry.TargetPoint;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import li.cil.oc.api.machine.Arguments;
import li.cil.oc.api.machine.Callback;
import li.cil.oc.api.machine.Context;
import li.cil.oc.api.network.SimpleComponent;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

@Optional.InterfaceList({@Optional.Interface(iface = "li.cil.oc.api.network.SimpleComponent", modid = "OpenComputers")})
public class TileEntityRBMKBoiler extends TileEntityRBMKSlottedBase implements IControlReceiver, IFluidStandardTransceiverMK2, SimpleComponent, IInfoProviderEC, IRORValueProvider, IRORInteractive, CompatHandler.OCComponent {
	
	public FluidTank feed;
	public FluidTank steam;
	protected int consumption;
	protected int output;
	protected int ventDelay;
	
	public static final int MIX_TANK_SIZE = 20_000;
	public static final int RELIEF_RATE = 200;
	public static final double RELIEF_THRESHOLD = 0.95D;
	
	public boolean mixMode = false;
	protected boolean modeDecided = false;
	public int venting;
	
	protected ModulePortManFluidAdaptive ports;
	
	public TileEntityRBMKBoiler() {
		super(0);

		feed = new FluidTank(Fluids.WATER, 10000);
		steam = new FluidTank(Fluids.STEAM, 1000000);
		
		ports = new ModulePortManFluidAdaptive(this).setInputTanks(feed).setOutputTanks(steam);
	}

	@Override
	public String getName() {
		return "container.rbmkBoiler";
	}
	
	@Override
	public void updateEntity() {
		
		if(!worldObj.isRemote) {
			
			if(!this.modeDecided) this.decideMode();
			
			ports.update(worldObj.getBlock(xCoord, yCoord - 2, zCoord) == ModBlocks.rbmk_loader ? this.getPortsClassicLoader() :
				worldObj.getBlock(xCoord, yCoord - 1, zCoord) == ModBlocks.rbmk_loader ? this.getPortsCloseLoader() : this.getPortsNoLoader());

			this.consumption = 0;
			this.output = 0;
			this.venting = 0;
			if(this.ventDelay > 0) this.ventDelay--;
			
			double heatCap = this.getHeatFromSteam(steam.getTankType());
			double heatProvided = this.heat - heatCap;
			
			if(this.mixMode) {
				this.boilMixture(heatProvided);
			} else if(heatProvided > 0) {
				double HEAT_PER_MB_WATER = RBMKDials.getBoilerHeatConsumption(worldObj);
				double steamFactor = getFactorFromSteam(steam.getTankType());
				int waterUsed;
				int steamProduced;
				
				if(steam.getTankType() == Fluids.ULTRAHOTSTEAM) {
					steamProduced = (int)Math.floor((heatProvided / HEAT_PER_MB_WATER) * 100D / steamFactor);
					waterUsed = (int)Math.floor(steamProduced / 100D * steamFactor);
					
					if(feed.getFill() < waterUsed) {
						steamProduced = (int)Math.floor(feed.getFill() * 100D / steamFactor);
						waterUsed = (int)Math.floor(steamProduced / 100D * steamFactor);
					}
				} else {
					waterUsed = (int)Math.floor(heatProvided / HEAT_PER_MB_WATER);
					waterUsed = Math.min(waterUsed, feed.getFill());
					steamProduced = (int)Math.floor((waterUsed * 100D) / steamFactor);
				}
				
				this.consumption = waterUsed;
				this.output = steamProduced;
				
				feed.setFill(feed.getFill() - waterUsed);
				steam.setFill(steam.getFill() + steamProduced);
				
				if(steam.getFill() > steam.getMaxFill()) {
					steam.setFill(steam.getMaxFill());
					
					this.ventEffects(2F);
				}
				
				this.heat -= waterUsed * HEAT_PER_MB_WATER;
			}
		}
		
		super.updateEntity();
	}
	
	// only columns placed after the steam drum update get here, older ones are decided by readFromNBT
	protected void decideMode() {
		this.modeDecided = true;
		
		if(RBMKDials.getSteamMix(worldObj) && feed.getFill() <= 0 && steam.getFill() <= 0) {
			SteamGrade grade = SteamGrade.fromFluid(steam.getTankType());
			this.mixMode = true;
			feed.setTankType(Fluids.WATER);
			feed.withPressure(1);
			steam.setTankType((grade != null ? grade : SteamGrade.STEAM).mix());
			steam.changeTankSize(MIX_TANK_SIZE);
		}
		
		this.markDirty();
	}
	
	protected void boilMixture(double heatProvided) {
		
		if(heatProvided > 0) {
			double heatPerMB = RBMKDials.getBoilerHeatConsumption(worldObj) * SteamGrade.STEAM_SHARE;
			int boiled = (int) Math.floor(BobMathUtil.min(heatProvided / heatPerMB, feed.getFill(), steam.getMaxFill() - steam.getFill()));
			
			if(boiled > 0) {
				this.consumption = boiled;
				this.output = boiled;
				
				feed.setFill(feed.getFill() - boiled);
				steam.setFill(steam.getFill() + boiled);
				this.heat -= boiled * heatPerMB;
			}
		}
		
		if(steam.getFill() >= steam.getMaxFill() * RELIEF_THRESHOLD) {
			this.venting = Math.min(RELIEF_RATE, steam.getFill());
			steam.setFill(steam.getFill() - this.venting);
			this.ventEffects(4F);
		}
	}
	
	/** Water absorbs neutrons and steam doesn't, 0 is a channel full of water and 1 a dry one. Always 0 for channels from before the steam drum */
	public double getVoid() {
		return mixMode ? MathHelper.clamp_double(1D - feed.getFill() / (feed.getMaxFill() * 0.5D), 0D, 1D) : 0D;
	}
	
	protected void ventEffects(float volume) {
		if(ventDelay > 0) return;
		
		NBTTagCompound data = new NBTTagCompound();
		data.setString("type", "rbmksteam");
		PacketThreading.createAllAroundThreadedPacket(new AuxParticlePacketNT(data, xCoord + 0.25 + worldObj.rand.nextInt(2) * 0.5, yCoord + RBMKDials.getColumnHeight(worldObj), zCoord + 0.25 + worldObj.rand.nextInt(2) * 0.5), new TargetPoint(worldObj.provider.dimensionId, xCoord + 0.5, yCoord + 1, zCoord + 0.5, 100));
		MainRegistry.proxy.effectNT(data);
		this.ventDelay = 20 + worldObj.rand.nextInt(10);
		this.worldObj.playSoundEffect(xCoord, yCoord + RBMKDials.getColumnHeight(worldObj), zCoord, "hbm:block.steamEngineOperate", volume, 1F + worldObj.rand.nextFloat() * 0.25F);
	}
	
	public static double getHeatFromSteam(FluidType type) {
		SteamGrade grade = SteamGrade.fromFluid(type);
		if(grade == null) return 0D;
		switch(grade) {
		case DENSE: return 300D;
		case SUPER: return 450D;
		case ULTRA: return 600D;
		default: return 100D;
		}
	}
	
	public static double getFactorFromSteam(FluidType type) {
		if(type == Fluids.STEAM) return 1D;
		if(type == Fluids.HOTSTEAM) return 10D;
		if(type == Fluids.SUPERHOTSTEAM) return 100D;
		if(type == Fluids.ULTRAHOTSTEAM) return 1000D;
		if(SteamGrade.fromFluid(type) != null) return 100D; // 1mB of water always makes 1mB of mixture
		return 0D;
	}
	
	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		
		feed.readFromNBT(nbt, "feed");
		steam.readFromNBT(nbt, "steam");
		
		byte mode = nbt.getByte("mixMode"); // missing in old saves, those stay classic
		this.mixMode = mode == 1;
		this.modeDecided = mode != -1;
	}
	
	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		
		feed.writeToNBT(nbt, "feed");
		steam.writeToNBT(nbt, "steam");
		nbt.setByte("mixMode", (byte) (this.modeDecided ? this.mixMode ? 1 : 0 : -1));
		if(diag) nbt.setInteger("venting", this.venting);
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		steam.serialize(buf);
		feed.serialize(buf);
		buf.writeBoolean(this.mixMode);
		buf.writeShort(this.venting);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		this.steam.deserialize(buf);
		this.feed.deserialize(buf);
		this.mixMode = buf.readBoolean();
		this.modeDecided = true;
		this.venting = buf.readShort();
	}

	@Override
	public boolean hasPermission(EntityPlayer player) {
		return Vec3.createVectorHelper(xCoord - player.posX, yCoord - player.posY, zCoord - player.posZ).lengthVector() < 20;
	}

	@Override
	public void receiveControl(EntityPlayer player, NBTTagCompound data) {
		
		if(data.hasKey("compression")) {
			this.cyceCompressor();
		}
	}
	
	public void cyceCompressor() {
		
		if(this.heat > 50 && this.feed.getFill() > 0) return;
		
		FluidType type = steam.getTankType();
		
		if(this.mixMode) {
			SteamGrade grade = SteamGrade.fromFluid(type);
			steam.setTankType((grade != null ? grade.next() : SteamGrade.STEAM).mix());
			this.markDirty();
			return;
		}
		
		if(type == Fluids.STEAM) {			steam.setTankType(Fluids.HOTSTEAM);			steam.setFill(steam.getFill() / 10); }
		if(type == Fluids.HOTSTEAM) {		steam.setTankType(Fluids.SUPERHOTSTEAM);	steam.setFill(steam.getFill() / 10); }
		if(type == Fluids.SUPERHOTSTEAM) {	steam.setTankType(Fluids.ULTRAHOTSTEAM);	steam.setFill(steam.getFill() / 10); }
		if(type == Fluids.ULTRAHOTSTEAM) {	steam.setTankType(Fluids.STEAM);			steam.setFill(Math.min(steam.getFill() * 1000, steam.getMaxFill())); }
		
		this.markDirty();
	}
	
	@Override
	public void onMelt(int reduce) {
		
		int count = 1 + worldObj.rand.nextInt(2);
		
		for(int i = 0; i < count; i++) {
			spawnDebris(DebrisType.BLANK);
		}
		
		if(RBMKDials.getOverpressure(worldObj) && ports.outPorts != null) {
			for(TilePort port : ports.outPorts) if(port != null) for(DirPos con : port.connections) {
				FluidNode node = (FluidNode) UniNodespace.getNode(worldObj, con.getX(), con.getY(), con.getZ(), steam.getTankType().getNetworkProvider());
				if(node != null && node.hasValidNet()) {
					this.pipes.add(node.net);
				}
			}
		}
		
		super.onMelt(reduce);
	}

	@Override
	public ColumnType getConsoleType() {
		return ColumnType.BOILER;
	}

	@Override
	public NBTTagCompound getNBTForConsole() {
		NBTTagCompound data = new NBTTagCompound();
		data.setInteger("water", this.feed.getFill());
		data.setInteger("maxWater", this.feed.getMaxFill());
		data.setInteger("steam", this.steam.getFill());
		data.setInteger("maxSteam", this.steam.getMaxFill());
		data.setShort("type", (short)this.steam.getTankType().getID());
		data.setInteger("venting", this.venting);
		return data;
	}

	@Override
	public FluidTank[] getAllTanks() {
		return new FluidTank[] {feed, steam};
	}

	@Override
	public FluidTank[] getSendingTanks() {
		return new FluidTank[] {steam};
	}

	@Override
	public FluidTank[] getReceivingTanks() {
		return new FluidTank[] {feed};
	}
	
	// do some opencomputer stuff
	@Override
	@Optional.Method(modid = "OpenComputers")
	public String getComponentName() {
		return "rbmk_boiler";
	}

	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getHeat(Context context, Arguments args) {
		return new Object[] {heat};
	}
	
	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getSteam(Context context, Arguments args) {
		return new Object[] {steam.getFill()};
	}
	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getSteamMax(Context context, Arguments args) {
		return new Object[] {steam.getMaxFill()};
	}
	
	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getWater(Context context, Arguments args) {
		return new Object[] {feed.getFill()};
	}
	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getWaterMax(Context context, Arguments args) {
		return new Object[] {feed.getMaxFill()};
	}

	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getCoordinates(Context context, Arguments args) {
		return new Object[] {xCoord, yCoord, zCoord};
	}

	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getInfo(Context context, Arguments args) {
		int type_1 = (int) CompatHandler.steamTypeToInt(steam.getTankType())[0];
		return new Object[] {heat, steam.getFill(), steam.getMaxFill(), feed.getFill(), feed.getMaxFill(), type_1, xCoord, yCoord, zCoord};
	}

	@Callback(direct = true)
	@Optional.Method(modid = "OpenComputers")
	public Object[] getSteamType(Context context, Arguments args) {
		return CompatHandler.steamTypeToInt(steam.getTankType());
	}

	@Callback(direct = true, limit = 4)
	@Optional.Method(modid = "OpenComputers")
	public Object[] setSteamType(Context context, Arguments args) {
		int type = args.checkInteger(0);
		FluidType steamType = CompatHandler.intToSteamType(type);
		steam.setTankType(this.mixMode ? SteamGrade.fromFluid(steamType).mix() : steamType);
		return new Object[] {true};
	}

	@Override
	public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return new ContainerRBMKGeneric(player.inventory);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return new GUIRBMKBoiler(player.inventory, this);
	}

	@Override
	public void provideExtraInfo(NBTTagCompound data) {
		data.setDouble(CompatEnergyControl.D_CONSUMPTION_MB, consumption);
		data.setDouble(CompatEnergyControl.D_OUTPUT_MB, output);
	}

	@Override
	public String[] getFunctionInfo() {
		String[] info = new String[] {
				PREFIX_VALUE + "feed",
				PREFIX_VALUE + "steam",
				PREFIX_VALUE + "consumption",
				PREFIX_VALUE + "venting",
				PREFIX_VALUE + "heat",
				PREFIX_VALUE + "grade",
				PREFIX_FUNCTION + "setgrade" + NAME_SEPARATOR + "0-3 (while cold or dry)"
		};
		return RORFluidUtil.addFixedTankInfo(info, "feed", "steam");
	}

	@Override
	public String provideRORValue(String name) {
		String tankValue = RORFluidUtil.getFixedTankValue(name, "feed", feed);
		if(tankValue != null) return tankValue;
		tankValue = RORFluidUtil.getFixedTankValue(name, "steam", steam);
		if(tankValue != null) return tankValue;

		if((PREFIX_VALUE + "feed").equals(name))		return "" + this.feed.getFill();
		if((PREFIX_VALUE + "steam").equals(name))		return "" + this.steam.getFill();
		if((PREFIX_VALUE + "consumption").equals(name))	return "" + this.consumption;
		if((PREFIX_VALUE + "venting").equals(name))		return "" + this.venting;
		if((PREFIX_VALUE + "heat").equals(name))		return "" + (int) this.heat;
		if((PREFIX_VALUE + "grade").equals(name))		return "" + CompatHandler.steamTypeToInt(steam.getTankType())[0];
		return null;
	}

	@Override
	public String runRORFunction(String name, String[] params) {
		if((PREFIX_FUNCTION + "setgrade").equals(name) && params.length > 0) {
			SteamGrade grade = SteamGrade.values()[IRORInteractive.parseInt(params[0], 0, 3)];
			if(this.heat > 50 && this.feed.getFill() > 0) return null;
			steam.setTankType(this.mixMode ? grade.mix() : grade.steam());
			this.markDirty();
		}
		return null;
	}
}

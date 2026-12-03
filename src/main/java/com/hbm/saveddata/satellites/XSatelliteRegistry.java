package com.hbm.saveddata.satellites;

import com.google.common.collect.HashBiMap;
import com.hbm.dim.SolarSystem;
import com.hbm.inventory.RecipesCommon.ComparableStack;
import com.hbm.items.ModItems;
import com.hbm.saveddata.SatelliteSavedData;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map.Entry;

public class XSatelliteRegistry {

	public static final HashBiMap<Integer, Class<? extends SatelliteBase>> idToClass = HashBiMap.create(20);
	// icons for the tracking radar GUI
	public static final HashMap<Integer, ItemStack> idToIcon = new HashMap<>();
	public static final HashMap<ComparableStack, Class<? extends SatelliteBase>> itemToClass = new HashMap<>();
	private static final HashMap<Class<? extends SatelliteBase>, float[]> satelliteColors = new HashMap<>();

	private static final HashSet<Item> payloadItems = new HashSet<>();
	private static final float[] DEFAULT_COLOR = new float[] { 1.0F, 1.0F, 1.0F };

	public static void register() {

		// IDs are saved with the satellites, never reorder them
		registerLaunchable(0, SatelliteMapper.class,			new ItemStack(ModItems.sat_mapper),				0.538F, 1.0F, 0.523F);
		registerLaunchable(1, SatelliteScanner.class,			new ItemStack(ModItems.sat_scanner),			0.544F, 0.680F, 1.0F);
		registerLaunchable(2, SatelliteRadar.class,				new ItemStack(ModItems.sat_radar),				0.134F, 1.0F, 0.134F);
		registerLaunchable(3, SatelliteDeathRay.class,			new ItemStack(ModItems.sat_laser),				0.221F, 0.663F, 1.0F);
		registerLaunchable(4, SatelliteResonator.class,			new ItemStack(ModItems.sat_resonator),			1.0F, 0.646F, 0.181F);
		registerLaunchable(5, SatelliteRelay.class,				new ItemStack(ModItems.sat_foeq),				1.0F, 0.15F, 0.15F);
		registerLaunchable(6, SatelliteMiner.class,				new ItemStack(ModItems.sat_miner),				0.46F, 0.56F, 0.68F);
		registerLaunchable(7, SatelliteLunarMiner.class,		new ItemStack(ModItems.sat_lunar_miner),		0.42F, 0.54F, 0.82F);
		registerLaunchable(8, SatelliteDysonRelay.class,		new ItemStack(ModItems.sat_dyson_relay),		1.0F, 0.9F, 0.8F);
		registerLaunchable(9, SatelliteHorizons.class,			new ItemStack(ModItems.sat_gerald),				0.0F, 0.0F, 0.0F);
		registerLaunchable(10, SatelliteRailgun.class,			new ItemStack(ModItems.sat_war),				0.0F, 0.0F, 0.0F);
		registerLaunchable(11, SatellitePrecisionLaser.class,	new ItemStack(ModItems.sat_precision_laser),	0.221F, 1.0F, 0.663F);
		registerLaunchable(12, SatelliteDetector.class,			new ItemStack(ModItems.sat_detector),			0.1F, 0.2F, 0.3F);
		registerLaunchable(13, SatelliteRayScan.class,			new ItemStack(ModItems.sat_ray_scan),			0.1F, 0.2F, 0.3F);
		registerLaunchable(14, SatelliteScience.class,			new ItemStack(ModItems.sat_science),			0.2F, 0.64F, 0.8F);
		registerLaunchable(15, SatelliteASAT.class,				new ItemStack(ModItems.sat_asat),					0.8F, 0.2F, 0.2F);

		// delivered to an already orbiting satellite instead of creating a new one
		payloadItems.add(ModItems.sat_asat_ammo);
	}

	public static void registerLaunchable(int id, Class<? extends SatelliteBase> clazz, ItemStack satItem, float r, float g, float b) {
		idToClass.put(id, clazz);
		idToIcon.put(id, satItem);
		satelliteColors.put(clazz, new float[] { r, g, b });
		registerLaunchable(clazz, new ComparableStack(satItem));
	}

	public static void registerLaunchable(Class<? extends SatelliteBase> sat, ComparableStack item) {
		if(!itemToClass.containsKey(item) && !itemToClass.containsValue(sat)) {
			itemToClass.put(item, sat);
		}
	}

	public static Class<? extends SatelliteBase> getSatelliteClass(ItemStack stack) {
		if(stack == null || stack.getItem() == null) return null;
		return itemToClass.get(new ComparableStack(stack).makeSingular());
	}

	public static boolean isSatelliteItem(Item item) {
		if(payloadItems.contains(item)) return true;
		for(ComparableStack key : itemToClass.keySet()) {
			if(key.item == item) return true;
		}
		return false;
	}

	public static int getTargetDimensionId(Class<? extends SatelliteBase> satelliteClass, int fallbackDimensionId) {
		if(satelliteClass == null) return fallbackDimensionId;
		if(SatelliteRelay.class.isAssignableFrom(satelliteClass)) return SolarSystem.Body.DUNA.getDimensionId();
		if(SatelliteLunarMiner.class.isAssignableFrom(satelliteClass)) return SolarSystem.Body.MUN.getDimensionId();
		if(SatelliteMiner.class.isAssignableFrom(satelliteClass)) return SolarSystem.Body.DRES.getDimensionId();
		return fallbackDimensionId;
	}

	public static int getTargetDimensionId(ItemStack stack, int fallbackDimensionId) {
		return getTargetDimensionId(getSatelliteClass(stack), fallbackDimensionId);
	}

	public static void orbit(World world, ItemStack stack, int freq, double x, double y, double z) {
		if(world.isRemote) return;

		SatelliteSavedData data = SatelliteSavedData.getData(world, (int)x, (int)z);
		SatelliteBase existing = data.sats.get(freq);

		if(existing != null) {
			existing.onPartDelivered(world, stack);
		} else {
			SatelliteBase sat = createFromItem(stack);

			if(sat != null) {
				int targetDimensionId = getTargetDimensionId(sat.getClass(), world.provider.dimensionId);
				if(world.provider.dimensionId != targetDimensionId) {
					World targetWorld = DimensionManager.getWorld(targetDimensionId);
					if(targetWorld == null) {
						DimensionManager.initDimension(targetDimensionId);
						targetWorld = DimensionManager.getWorld(targetDimensionId);
					}
					if(targetWorld != null) world = targetWorld;
				}

				sat.inclination = SatelliteBase.getInclination(stack);
				sat.altitude = SatelliteBase.getAltitude(stack);
				sat.phaseOffset = SatelliteBase.getPhaseOffset(stack);
				sat.isBlinking = SatelliteBase.isBlinking(stack);
				sat.blinkPeriod = SatelliteBase.getBlinkPeriod(stack);
				sat.owner = SatelliteBase.getOwner(stack);
				sat.colorR = SatelliteBase.getColorR(stack);
				sat.colorG = SatelliteBase.getColorG(stack);
				sat.colorB = SatelliteBase.getColorB(stack);

				data = SatelliteSavedData.getData(world, (int)x, (int)z);
				data.sats.put(freq, sat);
				sat.onOrbit(world, x, y, z);
				data.markDirty();
			}
		}
	}

	public static int getFreqFromTargetId(World world, String targetId) {
		if(targetId == null || targetId.isEmpty()) return -1;

		SatelliteSavedData data = SatelliteSavedData.getData(world);

		for(Entry<Integer, SatelliteBase> sat : data.sats.entrySet()) {
			if(targetId.equals(sat.getValue().getPositionData())) {
				return sat.getKey();
			}
		}

		return -1;
	}

	public static SatelliteBase createFromId(int i) {
		try {
			Class<? extends SatelliteBase> c = idToClass.get(i);
			SatelliteBase sat = c.newInstance();
			float[] color = getRegisteredColor(c);
			sat.colorR = color[0];
			sat.colorG = color[1];
			sat.colorB = color[2];

			return sat;
		} catch(Exception e) { }
		return null;
	}

	public static SatelliteBase createFromItem(ItemStack stack) {
		try {
			return getSatelliteClass(stack).newInstance();
		} catch(Exception e) { }
		return null;
	}

	// non-satellite payloads like ASAT missiles have no class and get the default color
	public static float[] getRegisteredColor(ItemStack stack) {
		Class<? extends SatelliteBase> satelliteClass = getSatelliteClass(stack);
		if(satelliteClass == null) return DEFAULT_COLOR;
		return getRegisteredColor(satelliteClass);
	}

	public static float[] getRegisteredColor(Class<? extends SatelliteBase> satelliteClass) {
		float[] color = satelliteColors.get(satelliteClass);
		if(color == null) {
			throw new IllegalStateException("No color registered for satellite class: " + satelliteClass);
		}
		return color;
	}
}

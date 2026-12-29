package com.hbm.handler.atmosphere;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Stack;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.hbm.blocks.BlockDummyable;
import com.hbm.config.GeneralConfig;
import com.hbm.dim.trait.CBT_Atmosphere;
import com.hbm.entity.effect.EntityDepress;
import com.hbm.handler.ThreeInts;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.main.MainRegistry;
import com.hbm.util.AdjacencyGraph;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFarmland;
import net.minecraft.block.BlockFence;
import net.minecraft.block.IGrowable;
import net.minecraft.block.material.Material;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

public class AtmosphereBlob implements Runnable {

	/**
	 * Somewhat based on the Advanced-Rocketry implementation, but extended to
	 * define the gases and gas pressure inside the enclosed volume
	 */

	// Graph containing the enclosed area
	protected final AdjacencyGraph<ThreeInts> graph;

	// Handler, provides atmosphere information and receives callbacks
	protected IAtmosphereProvider handler;


	private static final class AtmosphereWorkerThread extends Thread {
		AtmosphereWorkerThread(Runnable target, String name) {
			super(target, name);
			setDaemon(true);
		}
	}

	private static final AtomicInteger WORKER_ID = new AtomicInteger(1);

	private static final ThreadPoolExecutor pool = new ThreadPoolExecutor(
			2, 16, 60, TimeUnit.SECONDS,
			new LinkedBlockingQueue<>(32),
			new ThreadFactory() {
				@Override
				public Thread newThread(Runnable r) {
					return new AtmosphereWorkerThread(r, "HBM-Atmosphere-Worker-" + WORKER_ID.getAndIncrement());
				}
			});

	private static final ConcurrentHashMap<Block, Boolean> fullBounds = new ConcurrentHashMap<Block, Boolean>();


	private volatile boolean executing;
	private volatile boolean invalidated;
	private volatile ThreeInts blockPos;
	private volatile boolean taskRunDepress;
	private volatile ForgeDirection taskDepressDir = ForgeDirection.UP;

	// If true, run depressurization effects on blobbing failure
	public volatile boolean runDepress;
	public volatile ForgeDirection depressDir = ForgeDirection.UP;

	private final LinkedHashMap<ThreeInts, Integer> plants = new LinkedHashMap<>();

	private static boolean isWorkerThread() {
		return Thread.currentThread() instanceof AtmosphereWorkerThread;
	}

	public void invalidate() {
		invalidated = true;
	}

	public AtmosphereBlob(IAtmosphereProvider handler) {
		this.handler = handler;
		graph = new AdjacencyGraph<ThreeInts>();
	}

	public boolean isPositionAllowed(World world, ThreeInts pos) {
		return !isBlockSealed(world, pos);
	}

	public static boolean isBlockSealed(World world, ThreeInts pos) {
		return isBlockSealed(world, pos.x, pos.y, pos.z);
	}

	public static boolean isBlockSealed(World world, int x, int y, int z) {
		if(y < 0 || y > 256) return false;

		// Prevent loading new chunks, or we violate thread safety!
		if(world instanceof WorldServer && !((WorldServer) world).getChunkProvider().chunkExists(x >> 4, z >> 4))
			return true;

		Block block = world.getBlock(x, y, z);

		if(block.isAir(world, x, y, z)) return false; // Air obviously doesn't seal
		if(block instanceof BlockFarmland) return false;
		if(block instanceof BlockFence) return false;
		if(block instanceof IBlockSealable) { // Custom semi-sealables, like doors
			return ((IBlockSealable)block).isSealed(world, x, y, z);
		}
		if(block instanceof BlockDummyable) return false; // Machines can't seal, almost all have gaps

		Material material = block.getMaterial();
		if(material.isLiquid() || !material.isSolid()) return false; // Liquids need to know what pressurized atmosphere they're in to determine evaporation
		if(material == Material.leaves) return false; // Leaves never block air

		Boolean isFull = fullBounds.get(block);
		if(isFull != null) return isFull;

		AxisAlignedBB bb = null;
		try {
			// In the most common case, blocks don't use the passed World, only when they need to check neighbours to modify their bounding box
			// we just want to check that it attempts to change its bounding box at all, resulting in null if it does so by checking neighbours
			// anything that modifies its own bounding box safely (like half slabs) will still work as normal
			bb = block.getCollisionBoundingBoxFromPool(null, x, y, z);
		} catch(Exception ex) {}

		if(bb == null) {
			fullBounds.put(block, false);
			return false; // No collision, can't seal (like lamps)
		}

		// size * 100 to correct rounding errors
		int minX = (int) ((bb.minX - x) * 100);
		int minY = (int) ((bb.minY - y) * 100);
		int minZ = (int) ((bb.minZ - z) * 100);
		int maxX = (int) ((bb.maxX - x) * 100);
		int maxY = (int) ((bb.maxY - y) * 100);
		int maxZ = (int) ((bb.maxZ - z) * 100);

		isFull = minX == 0 && minY == 0 && minZ == 0 && maxX == 100 && maxY == 100 && maxZ == 100;

		fullBounds.put(block, isFull);

		return isFull;
	}

	public int getBlobMaxRadius() {
		return handler.getMaxBlobRadius();
	}

	public boolean hasFluid(FluidType fluid) {
		return hasFluid(fluid, 0.001);
	}

	public boolean hasFluid(FluidType fluid, double abovePressure) {
		if(handler.getFluidType() != fluid) return false;
		return handler.getFluidPressure() >= abovePressure;
	}

	public boolean hasPressure(double abovePressure) {
		return handler.getFluidPressure() >= abovePressure;
	}

	public void consume(int amount) {
		handler.consume(amount);
	}

	public void produce(int amount) {
		handler.produce(amount);
	}

	/**
	 * Adds a block position to the blob
	 */
	public void addBlock(int x, int y , int z) {
		addBlock(new ThreeInts(x, y, z));
	}

	/**
	 * Recursively checks for contiguous blocks and adds them to the graph
	 */
	public void addBlock(ThreeInts blockPos) {
		if(invalidated) return;

		boolean shouldAdd;
		synchronized (graph) {
			shouldAdd = !graph.contains(blockPos) &&
					(this.graph.size() == 0 || graph.contains(blockPos.getPositionAtOffset(ForgeDirection.UP)) || graph.contains(blockPos.getPositionAtOffset(ForgeDirection.DOWN)) ||
							graph.contains(blockPos.getPositionAtOffset(ForgeDirection.EAST)) || graph.contains(blockPos.getPositionAtOffset(ForgeDirection.WEST)) ||
							graph.contains(blockPos.getPositionAtOffset(ForgeDirection.NORTH)) || graph.contains(blockPos.getPositionAtOffset(ForgeDirection.SOUTH)));
		}

		if(shouldAdd) {
			if(!executing) {
				this.blockPos = blockPos;
				this.taskRunDepress = this.runDepress;
				this.taskDepressDir = this.depressDir;
				executing = true;

				if(GeneralConfig.enableThreadedAtmospheres) {
					boolean submitted = false;
					try {
						pool.execute(this);
						submitted = true;
					} catch (RejectedExecutionException e) {
						MainRegistry.logger.warn("Atmosphere calculation at " + this.getRootPosition() + " aborted due to oversize queue!");
					} finally {
						if(!submitted) {
							executing = false;
						}
					}
				} else {
					this.run();
				}
			}
		}
	}

	private void addSingleBlock(ThreeInts blockPos) {
		if(!graph.contains(blockPos)) {
			graph.add(blockPos, getPositionsToAdd(blockPos));
			World world = handler.getWorld();
			if(world != null && world.blockExists(blockPos.x, blockPos.y, blockPos.z) && world.getBlock(blockPos.x, blockPos.y, blockPos.z) instanceof IGrowable) {
				addPlant(world, blockPos.x, blockPos.y, blockPos.z);
			}
		}
	}

	/**
	 * @return the BlockPosition of the root of the blob
	 */
	public ThreeInts getRootPosition() {
		return handler.getRootPosition();
	}

	/**
	 * Gets adjacent blocks if they exist in the blob
	 * @param blockPos block to find things adjacent to
	 * @return list containing valid adjacent blocks
	 */
	protected HashSet<ThreeInts> getPositionsToAdd(ThreeInts blockPos) {
		HashSet<ThreeInts> set = new HashSet<>();

		synchronized (graph) {
			for(ForgeDirection direction : ForgeDirection.VALID_DIRECTIONS) {

				ThreeInts offset = blockPos.getPositionAtOffset(direction);
				if(graph.contains(offset))
					set.add(offset);
			}
		}

		return set;
	}

	/**
	 * Given a block position returns whether or not it exists in the graph
	 * @return true if the block exists in the blob
	 */
	public boolean contains(ThreeInts position) {
		boolean contains;

		synchronized (graph) {
			contains = graph.contains(position);
		}

		return contains;
	}

	/**
	 * Given a block position returns whether or not it exists in the graph
	 * @param x
	 * @param y
	 * @param z
	 * @return true if the block exists in the blob
	 */
	public boolean contains(int x, int y, int z) {
		return contains(new ThreeInts(x, y, z));
	}

	/**
	 * Removes the block at the given coords for this blob
	 * @param blockPos
	 */
	public void removeBlock(ThreeInts blockPos) {
		List<ThreeInts> removed = null;
		synchronized (graph) {
			graph.remove(blockPos);

			for(ForgeDirection direction : ForgeDirection.VALID_DIRECTIONS) {

				ThreeInts newBlock = blockPos.getPositionAtOffset(direction);
				if(graph.contains(newBlock) && !graph.doesPathExist(newBlock, handler.getRootPosition())) {
					if(removed == null) removed = new ArrayList<>();
					removed.addAll(graph.removeAllNodesConnectedTo(newBlock));
				}
			}
		}

		synchronized (plants) {
			plants.remove(blockPos);
			if(removed != null) {
				for(ThreeInts pos : removed) {
					plants.remove(pos);
				}
			}
		}

		if(removed != null) {
			runEffectOnWorldBlocks(handler.getWorld(), removed);
		}
	}

	/**
	 * Removes all nodes from the blob
	 */
	public void clearBlob() {
		World world = handler.getWorld();
		List<ThreeInts> locations;

		synchronized (graph) {
			locations = new ArrayList<>(graph.getKeys());
			graph.clear();
		}

		synchronized (plants) {
			plants.clear();
		}

		if(!invalidated && !locations.isEmpty()) {
			dispatchEffectOnWorldBlocks(world, locations);
		}
	}

	/**
	 * @return a set containing all locations
	 */
	public Set<ThreeInts> getLocations() {
		synchronized (graph) {
			return new HashSet<>(graph.getKeys());
		}
	}

	/**
	 * @return the number of elements in the blob
	 */
	public int getBlobSize() {
		synchronized (graph) {
			return graph.size();
		}
	}

	@Override
	public void run() {
		try {
			if(invalidated) return;

			World world = handler.getWorld();
			if(world == null) return;

			final ThreeInts startPos = this.blockPos;
			final boolean doDepress = this.taskRunDepress;
			final ForgeDirection dirDepress = this.taskDepressDir;
			if(startPos == null) return;

			Stack<ThreeInts> stack = new Stack<>();
			stack.push(startPos);

			final int maxSize = this.getBlobMaxRadius();
			final HashSet<ThreeInts> addableBlocks = new HashSet<>();
			final boolean graphWasEmpty = this.getBlobSize() == 0;

			// Breadth first search; non recursive
			while(!stack.isEmpty()) {
				if(invalidated) return;

				ThreeInts stackElement = stack.pop();
				addableBlocks.add(stackElement);

				for(ForgeDirection dir : ForgeDirection.VALID_DIRECTIONS) {
					ThreeInts searchNextPosition = stackElement.getPositionAtOffset(dir);

					// Don't path areas we have already scanned
					if(!addableBlocks.contains(searchNextPosition) && (graphWasEmpty || !this.contains(searchNextPosition))) {

						try {
							if(isPositionAllowed(world, searchNextPosition)) {
								if(searchNextPosition.getDistanceSquared(this.getRootPosition()) <= maxSize * maxSize) {
									stack.push(searchNextPosition);
									addableBlocks.add(searchNextPosition);
								} else {
									if(invalidated) return;

									// BANG HISSS
									if(doDepress) decompress(startPos, dirDepress);

									// Failed to seal, void
									clearBlob();
									return;
								}
							}
						} catch (Exception e){
							if(invalidated) return;

							// Catches errors with additional information
							MainRegistry.logger.info("Error: AtmosphereBlob has failed to form correctly due to an error. \nCurrentBlock: " + stackElement + "\tNextPos: " + searchNextPosition + "\tDir: " + dir + "\tStackSize: " + stack.size());
							e.printStackTrace();

							// Failed to seal, void
							clearBlob();
							return;
						}
					}
				}
			}

			if(invalidated) return;

			// Only one instance can edit this at a time because executing prevents re-entry
			synchronized (graph) {
				if(invalidated) return;

				for(ThreeInts addableBlock : addableBlocks) {
					addSingleBlock(addableBlock);
				}
			}

			if(isWorkerThread()) {
				ChunkAtmosphereManager.proxy.enqueueWorldAction(world, () -> {
					if(!invalidated) {
						handler.onBlobCreated(this);
					}
				});
			} else {
				handler.onBlobCreated(this);
			}
		} finally {
			executing = false;
		}
	}


	/**
	 * @param world
	 * @param blocks Collection containing affected locations
	 */
	protected void runEffectOnWorldBlocks(World world, Collection<ThreeInts> blocks) {
		if(world == null || blocks == null || blocks.isEmpty()) return;

		if(isWorkerThread()) {
			dispatchEffectOnWorldBlocks(world, new ArrayList<>(blocks));
		} else {
			runEffectOnWorldBlocksImmediate(world, blocks);
		}
	}

	private void dispatchEffectOnWorldBlocks(World world, List<ThreeInts> ownedBlocks) {
		if(world == null || ownedBlocks == null || ownedBlocks.isEmpty()) return;

		if(isWorkerThread()) {
			ChunkAtmosphereManager.proxy.enqueueWorldAction(world, () -> {
				if(!invalidated) {
					runEffectOnWorldBlocksImmediate(world, ownedBlocks);
				}
			});
		} else {
			runEffectOnWorldBlocksImmediate(world, ownedBlocks);
		}
	}

	private void runEffectOnWorldBlocksImmediate(World world, Collection<ThreeInts> blocks) {
		ThreeInts root = handler.getRootPosition();
		CBT_Atmosphere newAtmosphere = ChunkAtmosphereManager.proxy.getAtmosphere(world, root.x, root.y, root.z, this);

		for(ThreeInts pos : blocks) {
			if(!world.blockExists(pos.x, pos.y, pos.z)) continue;
			final Block block = world.getBlock(pos.x, pos.y, pos.z);
			ChunkAtmosphereManager.proxy.runEffectsOnBlock(newAtmosphere, world, block, pos.x, pos.y, pos.z);
		}
	}

	public void decompress(ThreeInts pos, ForgeDirection dir) {
		World world = handler.getWorld();
		if(world == null) return;

		if(isWorkerThread()) {
			ChunkAtmosphereManager.proxy.enqueueWorldAction(world, () -> {
				if(!invalidated) {
					decompressImmediate(world, pos, dir);
				}
			});
		} else {
			decompressImmediate(world, pos, dir);
		}
	}

	private void decompressImmediate(World world, ThreeInts pos, ForgeDirection dir) {
		if(!world.blockExists(pos.x, pos.y, pos.z)) return;

		EntityDepress depress = new EntityDepress(world, dir.getOpposite(), 20);
		depress.posX = pos.x + 0.5;
		depress.posY = pos.y + 0.5;
		depress.posZ = pos.z + 0.5;
		world.spawnEntityInWorld(depress);

		world.playSoundEffect(depress.posX, depress.posY, depress.posZ, "random.explode", 1.0F, 1.6F);
		world.playSoundEffect(depress.posX, depress.posY, depress.posZ, "random.fizz", 1.0F, 0.25F);
	}

	public void checkGrowth() {
		World world = handler.getWorld();
		if(world == null) return;

		int totalProduced = 0;
		synchronized (plants) {
			Iterator<HashMap.Entry<ThreeInts, Integer>> iterator = plants.entrySet().iterator();
			while(iterator.hasNext()) {
				HashMap.Entry<ThreeInts, Integer> entry = iterator.next();
				ThreeInts pos = entry.getKey();
				if(!world.blockExists(pos.x, pos.y, pos.z)) continue;

				int oldMeta = entry.getValue();
				Block block = world.getBlock(pos.x, pos.y, pos.z);

				if(!(block instanceof IGrowable)) {
					iterator.remove();
					continue;
				}

				int newMeta = world.getBlockMetadata(pos.x, pos.y, pos.z);

				if(newMeta != oldMeta) {
					entry.setValue(newMeta);
					totalProduced += Math.max(newMeta - oldMeta, 0) * ChunkAtmosphereHandler.CROP_GROWTH_CONVERSION;
				}
			}
		}

		if(totalProduced > 0) {
			produce(totalProduced);
		}
	}

	public void addPlant(World world, int x, int y, int z) {
		if(world == null || !world.blockExists(x, y, z)) return;
		int meta = world.getBlockMetadata(x, y, z);
		synchronized (plants) {
			plants.put(new ThreeInts(x, y, z), meta);
		}
	}

}

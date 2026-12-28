package api.hbm.block;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * A block that takes in the FEL beam (the beam ends there), like the lithograph. The FEL looks up the receiving tile
 * (usually the multiblock core) and hands it the current wavelength every tick the beam hits the block.
 * The tile should implement {@link api.hbm.tile.IFELReceiver}.
 */
public interface IFELReceiverBlock {

	/**
	 * @param beamDir the direction the beam travels in
	 * @return the receiving tile, or null if the beam does not hit the receiver the right way (it then stops at this block)
	 */
	public TileEntity getReceiverTile(World world, int x, int y, int z, ForgeDirection beamDir);
}

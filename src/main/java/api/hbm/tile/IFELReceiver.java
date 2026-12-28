package api.hbm.tile;

import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;

/** Tile entities fed by an FEL beam. Called every tick the beam hits one of the receiver's blocks. */
public interface IFELReceiver {

	public void receiveBeam(EnumWavelengths wavelength);
}

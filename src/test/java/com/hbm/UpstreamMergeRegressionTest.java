package com.hbm;

import java.util.Arrays;
import java.util.Objects;

import com.hbm.items.machine.ItemFluidIDMulti;
import com.hbm.items.machine.ItemMachineUpgrade;
import com.hbm.tileentity.machine.TileEntityMachineTrackingRadar;
import com.hbm.tileentity.network.RTTYSystem;
import com.hbm.tileentity.network.TileEntityRadioTorchRelay;
import com.hbm.util.Tuple.Pair;
import com.hbm.util.fauxpointtwelve.BlockPos;

import api.hbm.redstoneoverradio.IRORInteractive;
import api.hbm.redstoneoverradio.RORFunctionException;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/**
 * Headless regression tests. Run this class's main method with the Gradle test
 * source set's runtime classpath (for example, as a Java application in the IDE).
 */
public final class UpstreamMergeRegressionTest {

	public static void main(String[] args) {
		blockPositionsRequireExactlyThreeCoordinates();
		coordinateArraysAreIndependentSnapshots();
		radioLongParserHandlesFullRangeAndInvalidInput();
		relaySubstitutesRepeatedInputsAndDefaultsMissingSignalsToZero();
		relayRetainsCachedSignalsOnlyUntilExpressionChanges();
		relayAppliesPartialControlUpdates();
		relaySynchronizesConfigurationAndLastOutput();
		radarRequiresTwoLiveLinks();
		radarSpeedUsesShortestHorizontalBaselineAndCapsAtOneKilometer();
		radarControlSwitchesModesAndTogglesOff();
		radarLoadsValidDetectionsAndDiscardsMalformedOrStaleEntries();
		radarExposesValuesForItsCurrentRole();
		radarAnswersOnlyValidDetectionQueries();
		machineSlotPredicatesAcceptOnlyTheirItemTypes();
		fluidIdentifierPreservesIntegerBookmarks();
		fluidIdentifierNormalizesWrongBookmarkTagType();
		fluidIdentifierDistinguishesAbsentBookmarksFromAnExplicitClear();
	}

	private static void blockPositionsRequireExactlyThreeCoordinates() {
		checkEquals(null, BlockPos.fromArray(null), "null coordinates");
		for(int length : new int[] {0, 1, 2, 4}) {
			checkEquals(null, BlockPos.fromArray(new int[length]), "coordinate array length " + length);
		}
		int[] coordinates = {Integer.MIN_VALUE, -7, Integer.MAX_VALUE};
		BlockPos position = BlockPos.fromArray(coordinates);
		checkEquals(new BlockPos(Integer.MIN_VALUE, -7, Integer.MAX_VALUE), position, "x/y/z order and signed range");
		checkArray(coordinates, position.toArray(), "coordinate round trip");
	}

	private static void coordinateArraysAreIndependentSnapshots() {
		int[] input = {1, 2, 3};
		BlockPos position = BlockPos.fromArray(input);
		input[0] = 99;
		int[] first = position.toArray();
		first[1] = 88;
		int[] second = position.toArray();
		checkArray(new int[] {1, 2, 3}, second, "position is independent of input and exported arrays");
		position.mutate(-1, -2, -3);
		checkArray(new int[] {1, 2, 3}, second, "previous snapshot survives position changes");
	}

	private static void radioLongParserHandlesFullRangeAndInvalidInput() {
		checkEquals(Long.MIN_VALUE, IRORInteractive.parseLong("-9223372036854775808"), "smallest long");
		checkEquals(Long.MAX_VALUE, IRORInteractive.parseLong("9223372036854775807"), "largest long");
		checkEquals(3_000_000_000L, IRORInteractive.parseLong("3000000000"), "values above integer range");
		checkEquals(-3L, IRORInteractive.parseLong("-2.6"), "rounded decimal signal");
		try {
			IRORInteractive.parseLong("not a number");
			throw new AssertionError("invalid signal should be rejected");
		} catch(RORFunctionException expected) {
			checkEquals(IRORInteractive.EX_FORMAT, expected.getMessage(), "invalid signal error");
		}
	}

	private static void relaySubstitutesRepeatedInputsAndDefaultsMissingSignalsToZero() {
		TileEntityRadioTorchRelay relay = new TileEntityRadioTorchRelay();
		relay.setExpression("1 + $east:01$ * $missing$ + $east:01$");
		checkEquals(Arrays.asList("east:01", "missing", "east:01"), relay.getVariablesFromExpression(), "channels in expression order");
		relay.variables.setString("east:01", "-2.5");
		checkEquals("1 + -2.5 * 0 + -2.5", relay.generateExpression(), "repeated and missing channel readings");

		relay.setExpression("2 + 3");
		checkEquals(true, relay.getVariablesFromExpression().isEmpty(), "constant expression has no input channels");
		checkEquals("2 + 3", relay.generateExpression(), "constant expression passes through");
	}

	private static void relayRetainsCachedSignalsOnlyUntilExpressionChanges() {
		TileEntityRadioTorchRelay relay = new TileEntityRadioTorchRelay();
		relay.setExpression("$old$ + $shared$");
		relay.setChannel("output");
		relay.variables.setString("shared", "42");
		relay.forceUpdate = false;
		relay.setExpression("$old$ + $shared$");
		relay.setChannel("output");
		checkEquals(false, relay.forceUpdate, "identical settings do not request a refresh");
		checkEquals("0 + 42", relay.generateExpression(), "identical expression preserves cached reading");

		relay.setExpression("$shared$ + $new$");
		checkEquals(true, relay.forceUpdate, "expression change requests a refresh");
		checkEquals(false, relay.variables.hasKey("old"), "removed channel no longer tracked");
		checkEquals(true, relay.variables.hasKey("new"), "new channel starts tracked");
		checkEquals("0 + 0", relay.generateExpression(), "new expression starts without cached readings");
	}

	private static void relayAppliesPartialControlUpdates() {
		TileEntityRadioTorchRelay relay = new TileEntityRadioTorchRelay() {
			@Override public void markDirty() { }
		};
		relay.setChannel("old-output");
		relay.setExpression("$input$");
		relay.variables.setString("input", "12");
		relay.polling = true;
		relay.forceUpdate = false;

		NBTTagCompound message = new NBTTagCompound();
		message.setString("c", "new-output");
		relay.receiveControl(null, message);

		checkEquals("new-output", relay.channel, "channel updated from control message");
		checkEquals(true, relay.forceUpdate, "channel change requests a refresh");
		checkEquals(true, relay.polling, "omitted polling setting preserved");
		checkEquals("12", relay.generateExpression(), "omitted expression and cached input preserved");
	}

	private static void relaySynchronizesConfigurationAndLastOutput() {
		TileEntityRadioTorchRelay sender = new TileEntityRadioTorchRelay();
		sender.polling = true;
		sender.setChannel("sortie-Δ");
		sender.setExpression("$input$ / 2");
		sender.lastState = -1.25;

		ByteBuf packet = Unpooled.buffer();
		try {
			sender.serialize(packet);
			TileEntityRadioTorchRelay receiver = new TileEntityRadioTorchRelay();
			receiver.deserialize(packet);
			checkEquals(true, receiver.polling, "synced polling setting");
			checkEquals("sortie-Δ", receiver.channel, "synced Unicode channel");
			checkEquals("$input$ / 2", receiver.expression, "synced expression");
			checkEquals(-1.25, receiver.lastState, "synced calculated value");
			checkEquals(0, packet.readableBytes(), "full relay payload consumed");
		} finally {
			packet.release();
		}
	}

	private static TileEntityMachineTrackingRadar radarWithLinks(BlockPos secondary, BlockPos tertiary) {
		TileEntityMachineTrackingRadar radar = new TileEntityMachineTrackingRadar();
		radar.lastSecondary = secondary;
		radar.lastTertiary = tertiary;
		radar.lastSecondaryTimer = 1;
		radar.lastTertiaryTimer = 1;
		return radar;
	}

	private static void radarRequiresTwoLiveLinks() {
		TileEntityMachineTrackingRadar radar = radarWithLinks(new BlockPos(500, 0, 0), new BlockPos(0, 0, 500));
		radar.lastSecondaryTimer = 0;
		checkEquals(0.0, radar.getProcessingSpeed(), "expired secondary link");
		radar.lastSecondaryTimer = 1;
		radar.lastTertiaryTimer = 0;
		checkEquals(0.0, radar.getProcessingSpeed(), "expired tertiary link");
		radar.lastTertiaryTimer = 1;
		radar.lastSecondary = null;
		checkEquals(0.0, radar.getProcessingSpeed(), "live timer without a position");
	}

	private static void radarSpeedUsesShortestHorizontalBaselineAndCapsAtOneKilometer() {
		TileEntityMachineTrackingRadar radar = radarWithLinks(new BlockPos(800, -150, 0), new BlockPos(900, 200, 0));
		checkClose(1.0 / 3000, radar.getProcessingSpeed(), "100 m between the supporting radars limits scan speed");

		radar.lastTertiary = new BlockPos(800, 200, 0);
		checkEquals(0.0, radar.getProcessingSpeed(), "stacked supporting radars have no horizontal separation");

		radar.lastSecondary = new BlockPos(1000, 0, 0);
		radar.lastTertiary = new BlockPos(0, 0, -1000);
		checkClose(1.0 / 300, radar.getProcessingSpeed(), "scan speed reaches its cap at 1 km");
		radar.lastSecondary = new BlockPos(2000, 0, 0);
		radar.lastTertiary = new BlockPos(0, 0, -2000);
		checkClose(1.0 / 300, radar.getProcessingSpeed(), "larger distances cannot exceed the cap");
	}

	private static void radarControlSwitchesModesAndTogglesOff() {
		TileEntityMachineTrackingRadar radar = new TileEntityMachineTrackingRadar() {
			@Override public void markChanged() { }
		};
		checkEquals(-1, radar.mode, "radar starts off");
		NBTTagCompound message = new NBTTagCompound();
		int[] commands = {2, 1, 1, -10, 127};
		int[] modes = {2, 1, -1, 0, 2};
		for(int i = 0; i < commands.length; i++) {
			message.setByte("b", (byte) commands[i]);
			radar.receiveControl(null, message);
			checkEquals(modes[i], radar.mode, "mode after command " + commands[i] + " at step " + i);
		}
		radar.receiveControl(null, new NBTTagCompound());
		checkEquals(2, radar.mode, "absent mode command leaves current mode unchanged");
	}

	private static void radarLoadsValidDetectionsAndDiscardsMalformedOrStaleEntries() {
		TileEntityMachineTrackingRadar radar = radarWithLinks(new BlockPos(1, 2, 3), new BlockPos(4, 5, 6));
		radar.knownSats.add(new int[] {99, 90, 91, 92});
		NBTTagCompound saved = new NBTTagCompound();
		saved.setIntArray("lastSecondary", new int[] {-500, 64, 200});
		saved.setIntArray("lastTertiary", new int[] {12, 64});
		saved.setInteger("satCount", 4);
		saved.setIntArray("s0", new int[] {42, 1, 2, 3});
		saved.setIntArray("s1", new int[] {41, 1, 2});
		saved.setIntArray("s3", new int[] {44, 4, 5, 6});

		radar.readFromNBT(saved);
		checkEquals(new BlockPos(-500, 64, 200), radar.lastSecondary, "complete link restored");
		checkEquals(null, radar.lastTertiary, "malformed link clears stale position");
		checkEquals(2, radar.knownSats.size(), "only valid entries restored over the previous list");
		checkArray(new int[] {42, 1, 2, 3}, radar.knownSats.get(0), "first saved detection");
		checkArray(new int[] {44, 4, 5, 6}, radar.knownSats.get(1), "valid detection after malformed and missing entries");
	}

	private static void radarExposesValuesForItsCurrentRole() {
		TileEntityMachineTrackingRadar radar = new TileEntityMachineTrackingRadar();
		checkEquals(null, radar.provideRORValue("VAL:detectioncount"), "disabled radar exposes no detection count");
		radar.mode = 0;
		checkEquals("0", radar.provideRORValue("VAL:detectioncount"), "empty detection count");
		radar.knownSats.add(new int[] {1, 2, 3, 4});
		checkEquals("1", radar.provideRORValue("VAL:detectioncount"), "primary radar publishes detection count");
		checkEquals(null, radar.provideRORValue("VAL:datastream"), "primary radar does not send a supporting data stream");

		radar.xCoord = -15;
		radar.yCoord = 64;
		radar.zCoord = 200;
		radar.dataStream = -123;
		radar.mode = 1;
		checkEquals("sec!-15:64:200:-123", radar.provideRORValue("VAL:datastream"), "secondary stream format");
		radar.mode = 2;
		checkEquals("tert!-15:64:200:-123", radar.provideRORValue("VAL:datastream"), "tertiary stream format");
		checkEquals(null, radar.provideRORValue("VAL:detectioncount"), "supporting radar exposes no detection count");
	}

	private static void radarAnswersOnlyValidDetectionQueries() {
		TileEntityMachineTrackingRadar radar = new TileEntityMachineTrackingRadar();
		radar.knownSats.add(new int[] {10, 20, 30, 40});
		radar.knownSats.add(new int[] {50, 60, 70, 80});
		String channel = "tracking-radar-regression-reply";
		Pair<World, String> reply = new Pair<>(radar.getWorldObj(), channel);
		try {
			radar.runRORFunction("FUN:getdata", new String[] {"0", channel});
			radar.runRORFunction("FUN:getdata", new String[] {"3", channel});
			radar.runRORFunction("FUN:getdata", new String[] {"1"});
			checkEquals(false, RTTYSystem.newMessages.containsKey(reply), "out-of-range queries do not broadcast");

			radar.runRORFunction("FUN:getdata", new String[] {"1", channel});
			checkEquals("20-30-40", RTTYSystem.newMessages.remove(reply), "index one selects the first detection");
			radar.runRORFunction("FUN:getdata", new String[] {"2", channel});
			checkEquals("60-70-80", RTTYSystem.newMessages.remove(reply), "final index selects the last detection");
		} finally {
			RTTYSystem.newMessages.remove(reply);
		}
	}

	private static void machineSlotPredicatesAcceptOnlyTheirItemTypes() {
		TileEntityMachineTrackingRadar machine = new TileEntityMachineTrackingRadar();
		ItemStack upgrade = new ItemStack(new ItemMachineUpgrade());
		ItemStack fluidIdentifier = new ItemStack(new ItemFluidIDMulti());
		ItemStack unrelated = new ItemStack(new Item() { });
		checkEquals(true, machine.isUpgrade(upgrade), "machine upgrade recognized");
		checkEquals(true, machine.isFluidID(fluidIdentifier), "fluid identifier recognized");
		for(ItemStack invalidUpgrade : new ItemStack[] {null, unrelated, fluidIdentifier}) {
			checkEquals(false, machine.isUpgrade(invalidUpgrade), "non-upgrade rejected");
		}
		for(ItemStack invalidIdentifier : new ItemStack[] {null, unrelated, upgrade}) {
			checkEquals(false, machine.isFluidID(invalidIdentifier), "non-identifier rejected");
		}
	}

	private static final String BOOKMARKS = "bookmarks";

	private static void fluidIdentifierPreservesIntegerBookmarks() {
		ItemFluidIDMulti identifier = new ItemFluidIDMulti();
		ItemStack stack = new ItemStack(identifier);
		NBTTagCompound control = new NBTTagCompound();
		int[] values = {197, 3, 82};
		control.setIntArray(BOOKMARKS, values);
		identifier.receiveControl(null, stack, control);
		checkEquals(true, stack.getTagCompound().hasKey(BOOKMARKS, 11), "bookmark-only control creates an integer array tag");
		checkArray(values, stack.getTagCompound().getIntArray(BOOKMARKS), "bookmark contents and order");
	}

	private static void fluidIdentifierNormalizesWrongBookmarkTagType() {
		ItemFluidIDMulti identifier = new ItemFluidIDMulti();
		ItemStack stack = new ItemStack(identifier);
		NBTTagCompound control = new NBTTagCompound();
		control.setString(BOOKMARKS, "not a bookmark array");
		identifier.receiveControl(null, stack, control);
		checkEquals(true, stack.getTagCompound().hasKey(BOOKMARKS, 11), "wrong-type bookmark input is normalized");
		checkArray(new int[0], stack.getTagCompound().getIntArray(BOOKMARKS), "wrong-type input leaves no bookmark IDs");
	}

	private static void fluidIdentifierDistinguishesAbsentBookmarksFromAnExplicitClear() {
		ItemFluidIDMulti identifier = new ItemFluidIDMulti();
		ItemStack stack = new ItemStack(identifier);
		NBTTagCompound existing = new NBTTagCompound();
		existing.setIntArray(BOOKMARKS, new int[] {7});
		existing.setInteger("fluid1", 5);
		stack.setTagCompound(existing);

		identifier.receiveControl(null, stack, new NBTTagCompound());
		checkArray(new int[] {7}, stack.getTagCompound().getIntArray(BOOKMARKS), "omitted bookmark setting leaves list intact");

		NBTTagCompound clear = new NBTTagCompound();
		clear.setIntArray(BOOKMARKS, new int[0]);
		identifier.receiveControl(null, stack, clear);
		checkArray(new int[0], stack.getTagCompound().getIntArray(BOOKMARKS), "explicit empty list clears bookmarks");
		checkEquals(5, stack.getItemDamage(), "primary fluid remains selected");
	}

	private static void checkEquals(Object expected, Object actual, String context) {
		if(!Objects.equals(expected, actual)) {
			throw new AssertionError(context + ": expected " + expected + ", got " + actual);
		}
	}

	private static void checkArray(int[] expected, int[] actual, String context) {
		if(!Arrays.equals(expected, actual)) {
			throw new AssertionError(context + ": expected " + Arrays.toString(expected) + ", got " + Arrays.toString(actual));
		}
	}

	private static void checkClose(double expected, double actual, String context) {
		if(!(Math.abs(expected - actual) <= 1e-12)) {
			throw new AssertionError(context + ": expected " + expected + ", got " + actual);
		}
	}
}

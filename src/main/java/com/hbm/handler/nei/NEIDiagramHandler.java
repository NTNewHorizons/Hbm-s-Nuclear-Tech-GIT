package com.hbm.handler.nei;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.lwjgl.opengl.GL11;

import com.hbm.handler.imc.ICompatNHNEI;
import com.hbm.lib.RefStrings;
import com.hbm.util.ItemStackUtil;
import com.hbm.util.i18n.I18nUtil;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.TemplateRecipeHandler;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

/**
 * Base for handlers that show a whole production chain as a flow diagram.
 * All coordinates of slots and machines are their centers.
 */
public abstract class NEIDiagramHandler extends TemplateRecipeHandler implements ICompatNHNEI {

	private static final int LINE = 0xFF000000;
	private static final int TEXT = 0x404040;
	private static final int SEPARATOR = 0xFF8B8B8B;

	/** Adds every diagram there is */
	protected abstract void addAll();
	/** Adds the diagrams that involve this stack */
	protected abstract void addFor(ItemStack stack, boolean usage);

	public abstract class Diagram extends CachedRecipe {

		/** Every slot has one entry per step, null leaves it empty for that step */
		private final List<PositionedStack[]> slots = new ArrayList<>();
		private final List<int[]> slotPositions = new ArrayList<>();
		private final List<PositionedStack> machines = new ArrayList<>();
		/** x, y, width, height */
		private final List<int[]> lines = new ArrayList<>();
		private final List<Integer> separators = new ArrayList<>();
		private final List<Text> texts = new ArrayList<>();

		/** An array is shown one entry per step, in sync with all other arrays of the same length */
		protected void item(Object stack, int x, int y) {
			Object[] steps = stack instanceof ItemStack[] ? (ItemStack[]) stack : new Object[] {stack};
			PositionedStack[] slot = new PositionedStack[steps.length];
			for(int i = 0; i < steps.length; i++) if(steps[i] != null) slot[i] = new PositionedStack(steps[i], x - 8, y - 8);
			slots.add(slot);
			slotPositions.add(new int[] {x - 9, y - 9});
		}

		/** A row of slots without gaps, centered on x */
		protected void row(int x, int y, List<?> stacks) {
			for(int i = 0; i < stacks.size(); i++) if(stacks.get(i) != null) item(stacks.get(i), x + i * 18 - (stacks.size() - 1) * 9, y);
		}

		protected void machine(Block block, int x, int y) {
			machine(block, null, x, y);
		}

		/** The step is the translation key of what the machine does here */
		protected void machine(Block block, String step, int x, int y) {
			ItemStack stack = new ItemStack(block);
			if(step != null) ItemStackUtil.addTooltipToStack(stack, I18nUtil.resolveKey(step));
			machine(stack, x, y);
		}

		/** Machines that do the same job can be passed as an array */
		protected void machine(Object stack, int x, int y) {
			machines.add(new PositionedStack(stack, x - 8, y - 8));
		}

		protected void line(int x1, int y1, int x2, int y2) {
			lines.add(new int[] {Math.min(x1, x2) - 1, Math.min(y1, y2) - 1, Math.abs(x1 - x2) + 2, Math.abs(y1 - y2) + 2});
		}

		/** A straight line with its head ending right before x2, y2 */
		protected void arrow(int x1, int y1, int x2, int y2) {
			int dx = Integer.signum(x2 - x1), dy = Integer.signum(y2 - y1);
			int length = Math.abs(x2 - x1) + Math.abs(y2 - y1);
			int shaft = length - 3;
			lines.add(segment(x1, y1, dx, dy, 0, shaft, 1));
			for(int i = 0; i < 3; i++) lines.add(segment(x1, y1, dx, dy, shaft + i, 1, 3 - i));
		}

		/** A piece of an arrow: where it starts along the direction, its length and half its thickness */
		private int[] segment(int x, int y, int dx, int dy, int start, int length, int half) {
			if(dx != 0) return new int[] {dx > 0 ? x + start : x - start - length, y - half, length, half * 2};
			return new int[] {x - half, dy > 0 ? y + start : y - start - length, half * 2, length};
		}

		/** A thin line across the whole recipe */
		protected void separator(int y) {
			separators.add(y);
		}

		/** x and y are the top left corner */
		protected void text(String text, int x, int y) {
			text(() -> text, x, y);
		}

		protected void text(Supplier<String> text, int x, int y) {
			texts.add(new Text(text, x, y));
		}

		protected int step(int count) {
			return cycleticks / 40 % count;
		}

		@Override
		public PositionedStack getResult() {
			return null;
		}

		@Override
		public List<PositionedStack> getOtherStacks() {
			List<PositionedStack> all = new ArrayList<>();
			for(PositionedStack[] slot : slots) {
				PositionedStack stack = slot[step(slot.length)];
				if(stack != null) all.add(stack);
			}
			all.addAll(machines);
			for(PositionedStack stack : all) stack.setPermutationToRender(step(stack.items.length));
			return all;
		}
	}

	private static class Text {
		private final Supplier<String> text;
		private final int x, y;

		private Text(Supplier<String> text, int x, int y) {
			this.text = text;
			this.x = x;
			this.y = y;
		}
	}

	@Override
	public void loadCraftingRecipes(String outputId, Object... results) {
		if(outputId.equals(getRecipeID())) addAll();
		else super.loadCraftingRecipes(outputId, results);
	}

	@Override
	public void loadCraftingRecipes(ItemStack result) {
		addFor(result, false);
	}

	@Override
	public void loadUsageRecipes(String inputId, Object... ingredients) {
		if(inputId.equals(getRecipeID())) addAll();
		else super.loadUsageRecipes(inputId, ingredients);
	}

	@Override
	public void loadUsageRecipes(ItemStack ingredient) {
		addFor(ingredient, true);
	}

	@Override
	public void drawBackground(int recipe) {
		Diagram diagram = (Diagram) this.arecipes.get(recipe);
		for(int y : diagram.separators) GuiDraw.drawRect(4, y, 158, 1, SEPARATOR);
		for(int[] line : diagram.lines) GuiDraw.drawRect(line[0], line[1], line[2], line[3], LINE);
		GL11.glColor4f(1F, 1F, 1F, 1F);
		GuiDraw.changeTexture(getGuiTexture());
		for(int[] slot : diagram.slotPositions) GuiDraw.drawTexturedModalRect(slot[0], slot[1], 5, 87, 18, 18);
	}

	@Override
	public void drawExtras(int recipe) {
		for(Text text : ((Diagram) this.arecipes.get(recipe)).texts) GuiDraw.drawString(text.text.get(), text.x, text.y, TEXT, false);
	}

	@Override public int recipiesPerPage() { return 1; }
	@Override public String getGuiTexture() { return RefStrings.MODID + ":textures/gui/nei/gui_nei.png"; }
}

package com.tom.storagemod.menu;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.recipebook.PlaceRecipeHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

import com.tom.storagemod.block.entity.CraftingTerminalBlockEntity;
import com.tom.storagemod.inventory.StoredItemStack;
import com.tom.storagemod.util.CraftingIngredientPlanner;

public class TerminalCraftingFiller {
	private static final int MAX_REPLAN_ATTEMPTS = 64;
	private static final long MAX_REPLAN_NANOS = 10_000_000L;
	private final CraftingTerminalBlockEntity te;
	private final Player player;

	public TerminalCraftingFiller(CraftingTerminalBlockEntity te, Player player) {
		this.te = te;
		this.player = player;
	}

	public boolean placeRecipe(Recipe<?> recipe) {
		te.clear(player);
		var placement = recipe.placementInfo();
		if (placement.isImpossibleToPlace() || placement.ingredients().size() > 9)return false;

		Set<StoredItemStack> unavailable = new HashSet<>();
		PlacementAttempt attempt = tryPlaceRecipe(recipe, te.getCachedCraftingStacks(), unavailable);
		if (attempt.placed())return true;

		List<StoredItemStack> freshStacks = te.getFreshCraftingStacks();
		long replanDeadline = System.nanoTime() + MAX_REPLAN_NANOS;
		for (int i = 0;i<MAX_REPLAN_ATTEMPTS;i++) {
			attempt = tryPlaceRecipe(recipe, freshStacks, unavailable);
			if (attempt.placed())return true;
			if (attempt.unavailable() == null || !unavailable.add(new StoredItemStack(attempt.unavailable())))return false;
			if (System.nanoTime() >= replanDeadline)return false;
		}
		return false;
	}

	private PlacementAttempt tryPlaceRecipe(Recipe<?> recipe, Iterable<StoredItemStack> stored,
			Set<StoredItemStack> unavailable) {
		var placement = recipe.placementInfo();
		var plan = CraftingIngredientPlanner.findItemPlan(placement.ingredients(), stored,
				player.getInventory().getNonEquipmentItems(), unavailable);
		if (plan.isEmpty())return PlacementAttempt.NO_PLAN;

		List<ItemStack> selected = plan.get();
		ItemStack[] plannedSlots = new ItemStack[9];
		PlaceRecipeHelper.placeRecipe(3, 3, recipe, placement.slotsToIngredientIndex(), (idx, slotId, _1, _2) -> {
			if (idx >= 0)plannedSlots[slotId] = selected.get(idx);
		});

		ItemStack[] extractedSlots = new ItemStack[9];
		List<ExtractedStack> extracted = new ArrayList<>(selected.size());
		for (int slotId = 0;slotId<plannedSlots.length;slotId++) {
			ItemStack wanted = plannedSlots[slotId];
			if (wanted == null || wanted.isEmpty())continue;

			StoredItemStack fromStorage = te.pullStack(new StoredItemStack(wanted), 1);
			if (fromStorage != null) {
				extractedSlots[slotId] = fromStorage.getActualStack();
				extracted.add(new ExtractedStack(extractedSlots[slotId], true));
				if (!ItemStack.isSameItemSameComponents(wanted, extractedSlots[slotId])) {
					rollback(extracted);
					return new PlacementAttempt(false, wanted.copyWithCount(1));
				}
				continue;
			}

			int playerSlot = player.getInventory().findSlotMatchingCraftingIngredient(wanted.getItemHolder(), wanted);
			if (playerSlot != -1) {
				extractedSlots[slotId] = player.getInventory().removeItem(playerSlot, 1);
				extracted.add(new ExtractedStack(extractedSlots[slotId], false));
				continue;
			}

			rollback(extracted);
			return new PlacementAttempt(false, wanted.copyWithCount(1));
		}

		for (int slotId = 0;slotId<extractedSlots.length;slotId++) {
			ItemStack stack = extractedSlots[slotId];
			if (stack != null && !stack.isEmpty())te.setCraftSlot(slotId, stack);
		}
		return PlacementAttempt.SUCCESS;
	}

	private void rollback(List<ExtractedStack> extracted) {
		for (int i = extracted.size() - 1;i>=0;i--) {
			ExtractedStack entry = extracted.get(i);
			ItemStack remainder = entry.fromStorage() ? te.pushStack(entry.stack()) : entry.stack();
			if (!remainder.isEmpty())player.getInventory().placeItemBackInInventory(remainder);
		}
	}

	private static record ExtractedStack(ItemStack stack, boolean fromStorage) {
	}

	private static record PlacementAttempt(boolean placed, ItemStack unavailable) {
		private static final PlacementAttempt SUCCESS = new PlacementAttempt(true, null);
		private static final PlacementAttempt NO_PLAN = new PlacementAttempt(false, null);
	}
}

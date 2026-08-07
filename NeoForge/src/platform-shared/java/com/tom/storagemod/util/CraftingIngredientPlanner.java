package com.tom.storagemod.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import com.tom.storagemod.inventory.StoredItemStack;

public final class CraftingIngredientPlanner {
	private CraftingIngredientPlanner() {
	}

	public static record Available<T>(T item, int count) {
	}

	/**
	 * Uses vanilla's augmenting-path recipe picker so overlapping alternatives are
	 * allocated globally instead of greedily one ingredient at a time.
	 */
	public static <T> Optional<List<T>> findPlan(List<? extends Predicate<T>> ingredients, List<Available<T>> available) {
		StackedContents<T> contents = new StackedContents<>();
		for (Available<T> entry : available) {
			if (entry.count() > 0)contents.account(entry.item(), entry.count());
		}

		List<StackedContents.IngredientInfo<T>> ingredientInfo = new ArrayList<>(ingredients.size());
		for (Predicate<T> ingredient : ingredients) {
			ingredientInfo.add(ingredient::test);
		}

		List<T> selected = new ArrayList<>(ingredients.size());
		return contents.tryPick(ingredientInfo, 1, selected::add) ? Optional.of(selected) : Optional.empty();
	}

	public static Optional<List<ItemStack>> findItemPlan(List<Ingredient> ingredients, Iterable<StoredItemStack> stored,
			Iterable<ItemStack> playerItems) {
		return findItemPlan(ingredients, stored, playerItems, Set.of());
	}

	public static Optional<List<ItemStack>> findItemPlan(List<Ingredient> ingredients, Iterable<StoredItemStack> stored,
			Iterable<ItemStack> playerItems, Set<StoredItemStack> unavailable) {
		if (ingredients.isEmpty())return Optional.of(List.of());

		int needed = ingredients.size();
		Map<StoredItemStack, Long> counts = new LinkedHashMap<>();
		for (StoredItemStack stack : stored) {
			account(counts, stack.getStack(), stack.getQuantity(), needed, unavailable);
		}
		for (ItemStack stack : playerItems) {
			account(counts, stack, stack.getCount(), needed, unavailable);
		}

		List<Available<ItemStack>> available = new ArrayList<>(counts.size());
		counts.forEach((stack, count) -> available.add(new Available<>(stack.getStack().copyWithCount(1), count.intValue())));
		List<Predicate<ItemStack>> tests = new ArrayList<>(ingredients.size());
		for (Ingredient ingredient : ingredients) {
			tests.add(ingredient::test);
		}
		return findPlan(tests, available);
	}

	private static void account(Map<StoredItemStack, Long> counts, ItemStack stack, long count, int needed,
			Set<StoredItemStack> unavailable) {
		if (stack.isEmpty() || count <= 0 || !Inventory.isUsableForCrafting(stack))return;
		StoredItemStack key = new StoredItemStack(stack.copyWithCount(1));
		if (unavailable.contains(key))return;
		long added = Math.min(count, needed);
		counts.merge(key, added, (a, b) -> Math.min((long) needed, a + b));
	}
}

package com.tom.storagemod.util;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import com.tom.storagemod.util.CraftingIngredientPlanner.Available;

public class CraftingIngredientPlannerRegression {
	private static enum ItemToken {
		A, B, C
	}

	public static void main(String[] args) {
		overlappingAlternativesAreReassigned();
		repeatedIngredientRespectsQuantity();
		threeWayOverlapFindsCompletePlan();
		System.out.println("Crafting ingredient planner regression checks passed");
	}

	private static void overlappingAlternativesAreReassigned() {
		List<Predicate<ItemToken>> ingredients = List.of(accepts(ItemToken.A, ItemToken.B), accepts(ItemToken.A));
		var plan = CraftingIngredientPlanner.findPlan(ingredients,
				List.of(new Available<>(ItemToken.A, 1), new Available<>(ItemToken.B, 1)));
		check(plan.isPresent(), "overlapping alternatives should have a complete plan");
		check(plan.get().equals(List.of(ItemToken.B, ItemToken.A)), "planner must reserve A for the A-only ingredient");
	}

	private static void repeatedIngredientRespectsQuantity() {
		List<Predicate<ItemToken>> ingredients = List.of(accepts(ItemToken.A), accepts(ItemToken.A));
		Optional<List<ItemToken>> missing = CraftingIngredientPlanner.findPlan(ingredients,
				List.of(new Available<>(ItemToken.A, 1)));
		check(missing.isEmpty(), "one A must not satisfy two recipe slots");

		Optional<List<ItemToken>> enough = CraftingIngredientPlanner.findPlan(ingredients,
				List.of(new Available<>(ItemToken.A, 2)));
		check(enough.isPresent(), "two A items should satisfy two recipe slots");
		check(enough.get().equals(List.of(ItemToken.A, ItemToken.A)), "both repeated slots should receive A");
	}

	private static void threeWayOverlapFindsCompletePlan() {
		List<Predicate<ItemToken>> ingredients = List.of(accepts(ItemToken.A, ItemToken.B),
				accepts(ItemToken.B, ItemToken.C), accepts(ItemToken.A));
		List<Available<ItemToken>> available = List.of(new Available<>(ItemToken.A, 1),
				new Available<>(ItemToken.B, 1), new Available<>(ItemToken.C, 1));
		var plan = CraftingIngredientPlanner.findPlan(ingredients, available);
		check(plan.isPresent(), "three-way overlap should have a complete plan");
		for (int i = 0;i<ingredients.size();i++) {
			check(ingredients.get(i).test(plan.get().get(i)), "selected item does not satisfy ingredient " + i);
		}
		for (ItemToken item : ItemToken.values()) {
			long used = plan.get().stream().filter(item::equals).count();
			check(used <= 1, "planner exceeded supply for " + item);
		}
	}

	private static Predicate<ItemToken> accepts(ItemToken first, ItemToken... rest) {
		EnumSet<ItemToken> accepted = EnumSet.of(first, rest);
		return accepted::contains;
	}

	private static void check(boolean condition, String message) {
		if (!condition)throw new AssertionError(message);
	}
}

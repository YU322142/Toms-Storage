package com.tom.storagemod.inventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;

public class InventoryImage {
	private final long version;
	private final long lastChange;
	private List<FabricStack> stacks = new ArrayList<>();
	private Set<StorageView<ItemVariant>> views = new HashSet<>();
	private Map<StorageView<ItemVariant>, StoredItemStack> lastItems;
	private Map<StorageView<ItemVariant>, ItemVariant> lastVariants;
	public static record FabricStack(StorageView<ItemVariant> view, StorageView<ItemVariant> uv, ItemVariant item, long count) {}

	public InventoryImage(long version, long lastChange, Map<StorageView<ItemVariant>, StoredItemStack> lastItems, Map<StorageView<ItemVariant>, ItemVariant> lastVariants) {
		this.version = version;
		this.lastChange = lastChange;
		this.lastItems = new HashMap<>(lastItems);
		this.lastVariants = new HashMap<>(lastVariants);
	}

	public long getVersion() {
		return version;
	}

	public long getLastChange() {
		return lastChange;
	}

	public void addStack(StorageView<ItemVariant> view) {
		StorageView<ItemVariant> uv = view.getUnderlyingView();
		if (views.add(uv)) {
			stacks.add(new FabricStack(view, uv, view.getResource(), view.getAmount()));
		}
	}

	public static record InvState(long change, long version, Map<StorageView<ItemVariant>, StoredItemStack> mod, Map<StorageView<ItemVariant>, ItemVariant> variantMod, Set<StorageView<ItemVariant>> currentViews) {}

	public List<FabricStack> getStacks() {
		return stacks;
	}

	public Set<StorageView<ItemVariant>> getViews() {
		return views;
	}

	public Map<StorageView<ItemVariant>, StoredItemStack> getLastItems() {
		return lastItems;
	}

	public Map<StorageView<ItemVariant>, ItemVariant> getLastVariants() {
		return lastVariants;
	}
}



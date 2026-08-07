package com.tom.storagemod.inventory;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import com.tom.storagemod.inventory.IInventoryAccess.IChangeNotifier;
import com.tom.storagemod.inventory.IInventoryAccess.IInventoryChangeTracker;
import com.tom.storagemod.inventory.IInventoryAccess.IMultiThreadedTracker;
import com.tom.storagemod.inventory.InventoryImage.FabricStack;
import com.tom.storagemod.inventory.InventoryImage.InvState;
import com.tom.storagemod.inventory.filter.ItemPredicate;

public class InventoryChangeTracker implements IInventoryChangeTracker, IChangeNotifier, IMultiThreadedTracker<InventoryImage, InvState> {
	public static final InventoryChangeTracker NULL = new InventoryChangeTracker(null);
	private Storage<ItemVariant> storage;
	private long lastUpdate, lastVersion = Long.MIN_VALUE, lastChange;
	private Map<StorageView<ItemVariant>, StoredItemStack> lastItems = new HashMap<>();
	private Map<StorageView<ItemVariant>, ItemVariant> lastVariants = new HashMap<>();

	public InventoryChangeTracker(Storage<ItemVariant> itemHandler) {
		storage = itemHandler;
	}

	@Override
	public long getChangeTracker(Level level) {
		Storage<ItemVariant> h = storage;
		if (h == null)return 0L;
		if (lastUpdate != level.getGameTime()) {
			long ver = h.getVersion();
			if (ver != lastVersion) {
				boolean change = false;
				Set<StorageView<ItemVariant>> seen = new HashSet<>();
				Map<ItemVariant, ItemStack> stackCache = new HashMap<>();
				for (StorageView<ItemVariant> is : h) {
					change |= updateChange(is, seen, stackCache);
				}
				change |= removeMissing(seen);
				if (change)lastChange = System.nanoTime();
				lastUpdate = level.getGameTime();
				lastVersion = ver;
			}
		}
		return lastChange;
	}

	@Override
	public void invalidateForImmediateRefresh() {
		lastUpdate = Long.MIN_VALUE;
	}

	protected boolean checkFilter(StorageView<ItemVariant> stack) {
		return checkFilter(stack.getResource(), stack.getAmount());
	}

	protected boolean checkFilter(StoredItemStack stack) {
		return true;
	}

	protected boolean checkFilter(ItemVariant resource, long count) {
		return true;
	}

	protected int getCount(StorageView<ItemVariant> is) {
		return (int) is.getAmount();
	}

	protected int getCount(FabricStack is) {
		return (int) is.count();
	}

	private boolean updateChange(StorageView<ItemVariant> iv, Set<StorageView<ItemVariant>> seen, Map<ItemVariant, ItemStack> stackCache) {
		StorageView<ItemVariant> uv = iv.getUnderlyingView();
		if (!seen.add(uv))return false;
		StoredItemStack li = lastItems.get(uv);
		ItemVariant resource = iv.getResource();
		int cnt = getCount(iv);
		if (!iv.isResourceBlank() && cnt > 0) {
			ItemVariant oldVariant = lastVariants.get(uv);
			if (li != null && resource.equals(oldVariant)) {
				if(li.getQuantity() != cnt) {
					li.setCount(cnt);
					return true;
				}
				return false;
			}
			if (!checkFilter(resource, iv.getAmount()))return removeItem(uv, li);
			ItemStack stack = toStack(resource, stackCache);
			if (li == null || !ItemStack.isSameItemSameComponents(li.getStack(), stack)) {
				lastItems.put(uv, new StoredItemStack(stack, cnt, resource.hashCode()));
				lastVariants.put(uv, resource);
				return true;
			} else if(li.getQuantity() != cnt) {
				li.setCount(cnt);
				return true;
			} else {
				lastVariants.put(uv, resource);
			}
		} else if (li != null) {
			return removeItem(uv, li);
		}
		return false;
	}

	private ItemStack toStack(ItemVariant resource, Map<ItemVariant, ItemStack> stackCache) {
		return stackCache.computeIfAbsent(resource, ItemVariant::toStack);
	}

	private boolean removeItem(StorageView<ItemVariant> uv, StoredItemStack li) {
		if (li == null)return false;
		lastItems.remove(uv);
		lastVariants.remove(uv);
		return true;
	}

	private boolean removeMissing(Set<StorageView<ItemVariant>> seen) {
		boolean change = false;
		Iterator<StorageView<ItemVariant>> itr = lastItems.keySet().iterator();
		while (itr.hasNext()) {
			StorageView<ItemVariant> uv = itr.next();
			if (!seen.contains(uv)) {
				itr.remove();
				lastVariants.remove(uv);
				change = true;
			}
		}
		return change;
	}

	protected StorageView<ItemVariant> getSlotHandler(StorageView<ItemVariant> def) {
		return def;
	}

	protected Storage<ItemVariant> getSlotHandler(Storage<ItemVariant> def) {
		return def;
	}

	@Override
	public Stream<StoredItemStack> streamWrappedStacks(boolean parallel) {
		Storage<ItemVariant> h = storage;
		if (h == null)return Stream.empty();
		return lastItems.values().stream().filter(e -> e != null);
	}

	@Override
	public Stream<IInventoryChangeTracker.TrackedStack> streamTrackedStacks(boolean parallel) {
		Storage<ItemVariant> h = storage;
		if (h == null)return Stream.empty();
		return lastItems.entrySet().stream().
				filter(e -> e.getValue() != null).
				map(e -> new IInventoryChangeTracker.TrackedStack(e.getKey(), e.getValue()));
	}

	@Override
	public long countItems(StoredItemStack filter) {
		Storage<ItemVariant> h = storage;
		if (h == null)return 0;
		long c = 0;
		for (StoredItemStack is : lastItems.values()) {
			if (is != null && is.equalItem(filter))c += is.getQuantity();
		}
		return c;
	}

	@Override
	public InventorySlot findSlot(ItemPredicate filter, boolean findEmpty) {
		return findSlot(filter, findEmpty, Collections.emptySet());
	}

	private InventorySlot findSlot(ItemPredicate filter, boolean findEmpty, Set<StorageView<ItemVariant>> seen) {
		Storage<ItemVariant> h = storage;
		if (h == null)return null;
		// Prefer the already-built change snapshot: no per-slot Transaction probe.
		// Extractability is verified later by InventorySlot.transferTo/extract.
		if (!findEmpty && !lastItems.isEmpty()) {
			for (var e : lastItems.entrySet()) {
				StorageView<ItemVariant> uv = e.getKey();
				if (seen.contains(uv))continue;
				StoredItemStack st = e.getValue();
				if (st == null)continue;
				if (!filter.test(st))continue;
				// Resolve a live view for the cached underlying view (one pass).
				for (var slot : h) {
					if (slot.getUnderlyingView() != uv && !slot.getUnderlyingView().equals(uv))continue;
					if (slot.isResourceBlank() || getCount(slot) < 1)break;
					ItemVariant liveVariant = slot.getResource();
					StoredItemStack liveStack = new StoredItemStack(liveVariant.toStack(), slot.getAmount(), liveVariant.hashCode());
					if (!checkFilter(slot) || !filter.test(liveStack))break;
					return new InventorySlot(getSlotHandler(h), getSlotHandler(slot), this, seen);
				}
			}
			return null;
		}
		for (var slot : h) {
			if (slot.isResourceBlank()) {
				if (findEmpty) {
					if (seen.contains(slot.getUnderlyingView()))continue;
					return new InventorySlot(getSlotHandler(h), getSlotHandler(slot), this, seen);
				}
				continue;
			}
			if (getCount(slot) < 1)continue;
			if (seen.contains(slot.getUnderlyingView()))continue;
			ItemVariant iv = slot.getResource();
			ItemStack stack = iv.toStack();
			if (filter.test(new StoredItemStack(stack, slot.getAmount(), iv.hashCode()))) {
				return new InventorySlot(getSlotHandler(h), getSlotHandler(slot), this, seen);
			}
		}
		return null;
	}

	@Override
	public InventorySlot findSlotAfter(InventorySlot slotIn, ItemPredicate filter, boolean findEmpty, boolean loop) {
		if (slotIn == null)return findSlot(filter, findEmpty);
		var sl = findSlot(filter, findEmpty, slotIn.nextSlot());
		if (sl == null && loop) {
			return findSlot(filter, findEmpty);
		}
		return sl;
	}

	@Override
	public InventorySlot findSlotDest(StoredItemStack forStack) {
		return findSlotDest(forStack, Collections.emptySet());
	}

	private InventorySlot findSlotDest(StoredItemStack forStack, Set<StorageView<ItemVariant>> seen) {
		Storage<ItemVariant> h = storage;
		if (h == null)return null;
		if (!checkFilter(forStack))return null;
		ItemVariant iv = ItemVariant.of(forStack.getStack());
		try (Transaction tr = Transaction.openOuter()) {
			long c = h.insert(iv, forStack.getQuantity(), tr);
			if (c > 0)
				return new InventorySlot(getSlotHandler(h), null, this, seen);
		}
		return null;
	}

	@Override
	public InventorySlot findSlotDestAfter(InventorySlot slotIn, StoredItemStack forStack, boolean loop) {
		if (slotIn == null)return findSlotDest(forStack);
		if (slotIn.getView() == null) {
			if (loop)return findSlotDest(forStack);
			else return null;
		}
		var sl = findSlotDest(forStack, slotIn.nextSlot());
		if (sl == null && loop) {
			return findSlotDest(forStack);
		}
		return sl;
	}

	@Override
	public void onSlotChanged(InventorySlot slot) {
		if (slot.getView() != null && updateChange(slot.getView(), new HashSet<>(), new HashMap<>())) {
			lastChange = System.nanoTime();
		}
	}

	@Override
	public InventoryImage prepForOffThread(Level level) {
		if (lastUpdate == level.getGameTime())return null;
		Storage<ItemVariant> h = storage;
		if (h == null)return null;
		long ver = h.getVersion();
		if (ver == lastVersion)return null;
		InventoryImage im = new InventoryImage(ver, lastChange, lastItems, lastVariants);
		for (StorageView<ItemVariant> is : h)im.addStack(is);
		return im;
	}

	@Override
	public InvState processOffThread(InventoryImage array) {
		boolean change = false;
		var st = array.getStacks();
		Map<StorageView<ItemVariant>, StoredItemStack> mod = new HashMap<>();
		Map<StorageView<ItemVariant>, ItemVariant> variantMod = new HashMap<>();
		Map<StorageView<ItemVariant>, StoredItemStack> previousItems = array.getLastItems();
		Map<StorageView<ItemVariant>, ItemVariant> previousVariants = array.getLastVariants();
		Map<ItemVariant, ItemStack> stackCache = new HashMap<>();
		for (int i = 0; i < st.size(); i++) {
			FabricStack s = st.get(i);
			change |= updateChangeM(s, previousItems, previousVariants, mod, variantMod, stackCache);
		}
		boolean removed = !array.getViews().containsAll(previousItems.keySet());
		if (change || removed) return new InvState(System.nanoTime(), array.getVersion(), mod, variantMod, array.getViews());
		return new InvState(array.getLastChange(), array.getVersion(), Collections.emptyMap(), Collections.emptyMap(), null);
	}

	private boolean updateChangeM(FabricStack st, Map<StorageView<ItemVariant>, StoredItemStack> previousItems, Map<StorageView<ItemVariant>, ItemVariant> previousVariants, Map<StorageView<ItemVariant>, StoredItemStack> mod, Map<StorageView<ItemVariant>, ItemVariant> variantMod, Map<ItemVariant, ItemStack> stackCache) {
		StorageView<ItemVariant> uv = st.uv();
		StoredItemStack li = previousItems.get(uv);
		ItemVariant resource = st.item();
		int cnt = getCount(st);
		if (!resource.isBlank() && cnt > 0) {
			ItemVariant oldVariant = previousVariants.get(uv);
			if (li != null && resource.equals(oldVariant)) {
				if(li.getQuantity() != cnt) {
					StoredItemStack updated = new StoredItemStack(li);
					updated.setCount(cnt);
					mod.put(uv, updated);
					variantMod.put(uv, resource);
					return true;
				}
				return false;
			}
			if (!checkFilter(resource, st.count())) {
				if (li != null) {
					mod.put(uv, null);
					return true;
				}
				return false;
			}
			ItemStack is = toStack(resource, stackCache);
			if (li == null || !ItemStack.isSameItemSameComponents(li.getStack(), is)) {
				mod.put(uv, new StoredItemStack(is, cnt, resource.hashCode()));
				variantMod.put(uv, resource);
				return true;
			} else if(li.getQuantity() != cnt) {
				StoredItemStack updated = new StoredItemStack(li);
				updated.setCount(cnt);
				mod.put(uv, updated);
				variantMod.put(uv, resource);
				return true;
			} else {
				variantMod.put(uv, resource);
				return true;
			}
		} else if (li != null) {
			mod.put(uv, null);
			return true;
		}
		return false;
	}

	@Override
	public long finishOffThreadProcess(Level level, InvState ct) {
		if (ct == null)return lastChange;
		lastChange = ct.change();
		lastVersion = ct.version();
		lastUpdate = level.getGameTime();
		if (ct.currentViews() != null) {
			lastItems.keySet().removeIf(uv -> !ct.currentViews().contains(uv));
			lastVariants.keySet().removeIf(uv -> !ct.currentViews().contains(uv));
		}
		ct.mod().forEach((uv, stack) -> {
			if (stack == null) {
				lastItems.remove(uv);
				lastVariants.remove(uv);
			} else {
				lastItems.put(uv, stack);
			}
		});
		ct.variantMod().forEach(lastVariants::put);
		return lastChange;
	}

	public void refresh(Storage<ItemVariant> h) {
		if (storage == h)return;
		storage = h;
		invalidate();
	}

	public void invalidate() {
		lastUpdate = Long.MIN_VALUE;
		lastVersion = Long.MIN_VALUE;
		lastChange = System.nanoTime();
		lastItems.clear();
		lastVariants.clear();
	}
}

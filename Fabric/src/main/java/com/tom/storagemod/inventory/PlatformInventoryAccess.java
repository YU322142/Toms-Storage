package com.tom.storagemod.inventory;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;

import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.tom.storagemod.Config;
import com.tom.storagemod.StorageMod;
import com.tom.storagemod.components.WorldPos;
import com.tom.storagemod.util.IValidInfo;
import com.tom.storagemod.util.WorldStates;

public interface PlatformInventoryAccess extends IInventoryAccess {
	public static final PlatformInventoryAccess EMPTY = new PlatformInventoryAccess() {

		@Override
		public IInventoryChangeTracker tracker() {
			return InventoryChangeTracker.NULL;
		}

		@Override
		public Storage<ItemVariant> get() {
			return Storage.empty();
		}

		@Override
		public ItemStack pullMatchingStack(ItemStack st, long max) {
			return ItemStack.EMPTY;
		}

		@Override
		public ItemStack pushStack(ItemStack stack) {
			return stack;
		}

		@Override
		public int getFreeSlotCount() {
			return 0;
		}

		@Override
		public IInventoryAccess getRootHandler(Set<IProxy> dejaVu) {
			return this;
		}
	};

	public static class BlockInventoryAccess implements PlatformInventoryAccess {
		private static final ClassValue<Optional<Method>> CONTROLLER_METHOD = new ClassValue<>() {
			@Override
			protected Optional<Method> computeValue(Class<?> type) {
				Class<?> current = type;
				while (current != null && !current.getSimpleName().equals("ItemVaultBlockEntity")) {
					current = current.getSuperclass();
				}
				if (current == null)return Optional.empty();
				try {
					return Optional.of(type.getMethod("getController"));
				} catch (ReflectiveOperationException e) {
					return Optional.empty();
				}
			}
		};
		private BlockApiCache<Storage<ItemVariant>, Direction> cache;
		private BlockApiCache<Storage<ItemVariant>, Direction> createControllerCache;
		private Direction d;
		private WorldPos trackingPos;
		private Level trackingLevel;
		private BlockPos inventoryPos;
		private boolean createItemVault;
		private long lastTrackingCheck = Long.MIN_VALUE;
		private WorldPos dynamicTrackingPos;
		private BlockPos createControllerCachePos;
		private Boolean lastVaultStorageAvailable;
		private IInventoryChangeTracker.Delegate tracker = new IInventoryChangeTracker.Delegate();
		private long lastCheck;
		private Storage<ItemVariant> storageCache;

		@Override
		public Storage<ItemVariant> get() {
			refreshInventoryKind();
			BlockApiCache<Storage<ItemVariant>, Direction> baseCache = getOrCreateBaseCache();
			if (baseCache == null)return null;
			if (baseCache.getWorld().getGameTime() == lastCheck) {
				return storageCache;
			}
			BlockApiCache<Storage<ItemVariant>, Direction> activeCache = baseCache;
			BlockPos controllerPos = inventoryPos;
			if (createItemVault) {
				WorldPos resolvedPos = getDynamicTrackingPos();
				if (resolvedPos != null)controllerPos = resolvedPos.pos();
				if (controllerPos != null && !controllerPos.equals(inventoryPos)) {
					if (createControllerCache == null || !controllerPos.equals(createControllerCachePos)) {
						createControllerCache = BlockApiCache.create(ItemStorage.SIDED, (ServerLevel) trackingLevel, controllerPos);
						createControllerCachePos = controllerPos.immutable();
					}
					activeCache = createControllerCache;
				}
			}
			Storage<ItemVariant> sv = activeCache.find(d);
			if (sv == null && activeCache != baseCache)sv = baseCache.find(d);
			lastCheck = baseCache.getWorld().getGameTime();
			storageCache = sv;
			logVaultState(controllerPos, sv != null);
			return sv;
		}

		private BlockApiCache<Storage<ItemVariant>, Direction> getOrCreateBaseCache() {
			if (cache == null && trackingLevel instanceof ServerLevel serverLevel && inventoryPos != null) {
				cache = BlockApiCache.create(ItemStorage.SIDED, serverLevel, inventoryPos);
			}
			return cache;
		}

		private void logVaultState(BlockPos controllerPos, boolean available) {
			if (!createItemVault || !Config.get().terminalScanDebug)return;
			if (lastVaultStorageAvailable == null || lastVaultStorageAvailable.booleanValue() != available) {
				StorageMod.LOGGER.info("Tom's Storage Create vault access: member={}, controller={}, available={}", inventoryPos, controllerPos, available);
				lastVaultStorageAvailable = available;
			}
		}

		@Override
		public IInventoryChangeTracker tracker() {
			var itemHandler = get();
			if (itemHandler != null)
				tracker.setDelegate(WorldStates.getTracker(itemHandler));
			else
				tracker.setDelegate(InventoryChangeTracker.NULL);
			return tracker;
		}

		public void onLoad(Level level, BlockPos p, Direction d, IValidInfo inventoryConnectorBlockEntity) {
			// Capability caches are created lazily after canonical-key de-duplication.
			// Large Create vaults can expose thousands of member blocks for one controller.
			cache = null;
			this.d = d;
			trackingLevel = level;
			inventoryPos = p.immutable();
			createItemVault = isCreateItemVault(level, p);
			trackingPos = new WorldPos(level.dimension(), inventoryPos);
			dynamicTrackingPos = trackingPos;
			lastCheck = Long.MIN_VALUE;
			lastTrackingCheck = Long.MIN_VALUE;
			createControllerCache = null;
			createControllerCachePos = null;
			lastVaultStorageAvailable = null;
		}

		public static boolean hasInventoryAt(Level level, BlockPos pos, BlockState state, Direction direction) {
			if (isCreateItemVault(level, pos)) {
				BlockEntity blockEntity = level.getBlockEntity(pos);
				if (blockEntity != null) {
					// Avoid constructing a full sided wrapper for every member during flood-fill.
					// The selected canonical representative is validated lazily by get().
					return true;
				}
			}
			return ItemStorage.SIDED.find(level, pos, state, null, direction) != null;
		}

		public boolean exists() {
			return get() != null;
		}

		@Override
		public void markInvalid() {
			cache = null;
			createControllerCache = null;
			storageCache = null;
			trackingPos = null;
			trackingLevel = null;
			inventoryPos = null;
			dynamicTrackingPos = null;
			createControllerCachePos = null;
			lastVaultStorageAvailable = null;
			createItemVault = false;
		}

		@Override
		public IInventoryAccess getRootHandler(Set<IProxy> dejaVu) {
			// Create item vaults are known physical inventories, not Tom's Storage
			// proxies. Avoid materializing their storage during network de-duplication.
			if (refreshInventoryKind())return this;
			if (get() instanceof IProxy p) {
				if (dejaVu.add(p)) {
					return p.getRootHandler(dejaVu);
				} else {
					return this;
				}
			}
			return this;
		}

		@Override
		public Object getTrackingKey() {
			boolean vault = refreshInventoryKind();
			if (trackingPos != null)return new BlockInventoryTrackingKey(getDynamicTrackingPos(), vault ? null : d);
			Storage<ItemVariant> storage = get();
			return storage != null ? storage : this;
		}

		@Override
		public Object getTopologyKey() {
			Object trackingKey = getTrackingKey();
			if (createItemVault || trackingLevel == null || inventoryPos == null
					|| !trackingLevel.isLoaded(inventoryPos))return trackingKey;
			BlockEntity blockEntity = trackingLevel.getBlockEntity(inventoryPos);
			if (blockEntity instanceof IInventoryAccess.IInventory inventory) {
				IInventoryAccess access = inventory.getInventoryAccess();
				Set<IProxy> dejaVu = Collections.newSetFromMap(new IdentityHashMap<>());
				IInventoryAccess root = access.getRootHandler(dejaVu);
				return new BlockInventoryTopologyKey(trackingKey, root, root.getTrackingKey());
			}
			return trackingKey;
		}

		@Override
		public Object getRootDeduplicationKey(IInventoryAccess root) {
			if (refreshInventoryKind() && trackingPos != null) {
				return new BlockInventoryTrackingKey(getDynamicTrackingPos(), null);
			}
			return root;
		}

		private static record BlockInventoryTrackingKey(WorldPos pos, Direction side) {}
		private static record BlockInventoryTopologyKey(Object access, IInventoryAccess root, Object rootTrackingKey) {}

		private boolean refreshInventoryKind() {
			if (trackingLevel == null || inventoryPos == null)return createItemVault;
			if (!trackingLevel.isLoaded(inventoryPos))return createItemVault;
			boolean vault = isCreateItemVault(trackingLevel, inventoryPos);
			if (vault != createItemVault) {
				createItemVault = vault;
				lastTrackingCheck = Long.MIN_VALUE;
				dynamicTrackingPos = trackingPos;
				createControllerCache = null;
				createControllerCachePos = null;
				storageCache = null;
				lastCheck = Long.MIN_VALUE;
				lastVaultStorageAvailable = null;
			}
			return vault;
		}

		private WorldPos getDynamicTrackingPos() {
			if (!createItemVault || trackingLevel == null || inventoryPos == null)return trackingPos;
			if (!trackingLevel.isLoaded(inventoryPos))return dynamicTrackingPos;
			long gameTime = trackingLevel.getGameTime();
			if (lastTrackingCheck == gameTime)return dynamicTrackingPos;
			lastTrackingCheck = gameTime;
			dynamicTrackingPos = new WorldPos(trackingLevel.dimension(),
					getCreateController(trackingLevel, inventoryPos, dynamicTrackingPos.pos()));
			return dynamicTrackingPos;
		}

		private static BlockPos getCreateController(Level level, BlockPos pos, BlockPos fallback) {
			if (!level.isLoaded(pos))return fallback;
			BlockEntity blockEntity = level.getBlockEntity(pos);
			if (blockEntity == null)return fallback;
			Optional<Method> method = CONTROLLER_METHOD.get(blockEntity.getClass());
			if (method.isEmpty())return pos;
			try {
				Object controller = method.get().invoke(blockEntity);
				if (controller instanceof BlockPos controllerPos)return controllerPos.immutable();
			} catch (ReflectiveOperationException e) {
				return fallback;
			}
			return fallback;
		}

		private static boolean isCreateItemVault(Level level, BlockPos pos) {
			if (!level.isLoaded(pos))return false;
			BlockEntity blockEntity = level.getBlockEntity(pos);
			return blockEntity != null && CONTROLLER_METHOD.get(blockEntity.getClass()).isPresent();
		}

		protected void onInvalid() {
		}
	}

	@Override
	Storage<ItemVariant> get();

	@Override
	default int getFreeSlotCount() {
		Storage<ItemVariant> h = get();
		if (h == null)return 0;
		int em = 0;
		for (StorageView<ItemVariant> slot : h) {
			if (slot.isResourceBlank())em++;
		}
		return em;
	}

	@Override
	default int getSlotCount() {
		Storage<ItemVariant> h = get();
		if (h == null)return 0;
		int cnt = 0;
		for (StorageView<ItemVariant> slot : h)cnt++;
		return cnt;
	}

	public static BlockFilter getBlockFilterAt(Level level, BlockPos pos, boolean make) {
		BlockEntity be = level.getBlockEntity(pos);
		if (be == null)return null;
		if (!be.hasAttached(StorageMod.BLOCK_FILTER) && !make)return null;
		return be.getAttachedOrCreate(StorageMod.BLOCK_FILTER, () -> new BlockFilter(pos));
	}

	public static void removeBlockFilterAt(Level level, BlockPos pos) {
		BlockEntity be = level.getBlockEntity(pos);
		if (be == null)return;
		var bf = be.getAttachedOrElse(StorageMod.BLOCK_FILTER, null);
		if (bf != null) {
			bf.dropContents(level, pos);
			be.removeAttached(StorageMod.BLOCK_FILTER);
		}
	}
}

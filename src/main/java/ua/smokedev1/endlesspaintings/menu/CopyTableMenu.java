package ua.smokedev1.endlesspaintings.menu;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.item.PaintBucketItem;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;
import ua.smokedev1.endlesspaintings.registry.ModMenus;

import java.util.Optional;

/**
 * Copy Table Menu: Original Painting + Blank Canvas + Paint Bucket -> Copy Painting (Original stays intact!).
 * Deducts the exact number of painted pixels from the Paint Bucket when taking a copy.
 * Copies cannot be copied again.
 */
public final class CopyTableMenu extends AbstractContainerMenu {
	public static final int SLOT_ORIGINAL = 0;
	public static final int SLOT_CANVAS = 1;
	public static final int SLOT_PAINT = 2;
	public static final int SLOT_RESULT = 3;
	private static final int INV_START = 4;
	private static final int INV_END = 31;
	private static final int HOTBAR_START = 31;
	private static final int HOTBAR_END = 40;

	private final ContainerLevelAccess access;
	private final ContainerData costData = new SimpleContainerData(1);
	private String cachedHash = "";
	private int cachedHashCost = -1;

	private final SimpleContainer inputContainer = new SimpleContainer(3) {
		@Override
		public void setChanged() {
			super.setChanged();
			CopyTableMenu.this.slotsChanged(this);
		}
	};
	private final ResultContainer resultContainer = new ResultContainer();

	public CopyTableMenu(int containerId, Inventory playerInventory) {
		this(containerId, playerInventory, ContainerLevelAccess.NULL);
	}

	public CopyTableMenu(int containerId, Inventory playerInventory, ContainerLevelAccess access) {
		super(ModMenus.COPY_TABLE, containerId);
		this.access = access;
		this.costData.set(0, -1);
		this.addDataSlots(this.costData);

		// Slot 0: Original Custom Painting (non-copy only!)
		this.addSlot(new Slot(inputContainer, SLOT_ORIGINAL, 26, 30) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				if (!stack.is(ModItems.CUSTOM_PAINTING)) return false;
				PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
				return data != null && data.hasValidHash() && !data.copy();
			}

			@Override
			public int getMaxStackSize() {
				return 1;
			}
		});

		// Slot 1: Blank Canvas
		this.addSlot(new Slot(inputContainer, SLOT_CANVAS, 56, 30) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return stack.is(ModItems.BLANK_CANVAS);
			}
		});

		// Slot 2: Paint Bucket (deducts exact painted pixel count per copy)
		this.addSlot(new Slot(inputContainer, SLOT_PAINT, 86, 30) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return stack.is(ModItems.PAINT_BUCKET);
			}

			@Override
			public int getMaxStackSize() {
				return 1;
			}
		});

		// Slot 3: Copy Result (take-only)
		this.addSlot(new Slot(resultContainer, 0, 134, 30) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return false;
			}

			@Override
			public void onTake(Player player, ItemStack stack) {
				ItemStack original = inputContainer.getItem(SLOT_ORIGINAL);
				PaintingData data = original.get(ModDataComponents.PAINTING_DATA);
				int cost = Math.max(0, resolvePaintCost(data));

				inputContainer.removeItem(SLOT_CANVAS, 1);

				ItemStack bucket = inputContainer.getItem(SLOT_PAINT);
				if (bucket.is(ModItems.PAINT_BUCKET) && cost > 0
						&& !player.hasInfiniteMaterials() && !PaintBucketItem.isInfinite(bucket)) {
					PaintBucketItem.addPaint(bucket, -cost);
				}

				access.execute((level, pos) -> level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 1.0F, 1.0F));
				super.onTake(player, stack);
				CopyTableMenu.this.slotsChanged(inputContainer);
			}
		});

		// Player inventory (3x9)
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
			}
		}
		// Player hotbar (1x9)
		for (int col = 0; col < 9; col++) {
			this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
		}
	}

	private int resolvePaintCost(PaintingData data) {
		if (data == null || !data.hasValidHash()) {
			return -1;
		}
		if (data.paintedPixels() >= 0) {
			return data.paintedPixels();
		}
		String hash = data.hash();
		if (hash.equals(cachedHash) && cachedHashCost >= 0) {
			return cachedHashCost;
		}
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage != null) {
			Optional<byte[]> raw = storage.readImage(hash);
			if (raw.isPresent()) {
				int counted = ImageValidatorAndEncoder.countPaintedPixels(raw.get());
				cachedHash = hash;
				cachedHashCost = counted;
				return counted;
			}
		}
		// Fallback when image isn't locally available (e.g. client prediction before DataSlot sync)
		return data.effectivePixelWidth() * data.effectivePixelHeight();
	}

	public int getRequiredPaintCost() {
		return this.costData.get(0);
	}

	public boolean hasPaintBucket() {
		return inputContainer.getItem(SLOT_PAINT).is(ModItems.PAINT_BUCKET);
	}

	public boolean hasEnoughPaint() {
		int cost = getRequiredPaintCost();
		if (cost < 0) return false;
		ItemStack bucket = inputContainer.getItem(SLOT_PAINT);
		if (!bucket.is(ModItems.PAINT_BUCKET)) return false;
		return PaintBucketItem.isInfinite(bucket) || PaintBucketItem.getPaint(bucket) >= cost;
	}

	@Override
	public void slotsChanged(Container container) {
		ItemStack original = inputContainer.getItem(SLOT_ORIGINAL);
		ItemStack canvas = inputContainer.getItem(SLOT_CANVAS);
		ItemStack paint = inputContainer.getItem(SLOT_PAINT);

		if (original.is(ModItems.CUSTOM_PAINTING)) {
			PaintingData data = original.get(ModDataComponents.PAINTING_DATA);
			if (data != null && data.hasValidHash() && !data.copy()) {
				int cost = Math.max(0, resolvePaintCost(data));
				this.costData.set(0, cost);
				if (canvas.is(ModItems.BLANK_CANVAS) && paint.is(ModItems.PAINT_BUCKET)) {
					boolean hasEnough = PaintBucketItem.isInfinite(paint) || PaintBucketItem.getPaint(paint) >= cost;
					if (hasEnough) {
						ItemStack copyStack = new ItemStack(ModItems.CUSTOM_PAINTING, 1);
						copyStack.set(ModDataComponents.PAINTING_DATA, data.asCopy());
						resultContainer.setItem(0, copyStack);
						return;
					}
				}
				resultContainer.setItem(0, ItemStack.EMPTY);
				return;
			}
		}
		this.costData.set(0, -1);
		resultContainer.setItem(0, ItemStack.EMPTY);
	}

	@Override
	public boolean stillValid(Player player) {
		return stillValid(this.access, player, ModBlocks.COPY_TABLE);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		this.resultContainer.removeItemNoUpdate(0);
		this.access.execute((level, pos) -> this.clearContainer(player, this.inputContainer));
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = this.slots.get(index);
		if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();

		if (index == SLOT_RESULT) {
			if (!this.moveItemStackTo(stack, INV_START, HOTBAR_END, true)) {
				return ItemStack.EMPTY;
			}
			slot.onQuickCraft(stack, copy);
		} else if (index >= INV_START) {
			if (this.slots.get(SLOT_ORIGINAL).mayPlace(stack)) {
				if (!this.moveItemStackTo(stack, SLOT_ORIGINAL, SLOT_ORIGINAL + 1, false)) return ItemStack.EMPTY;
			} else if (stack.is(ModItems.BLANK_CANVAS)) {
				if (!this.moveItemStackTo(stack, SLOT_CANVAS, SLOT_CANVAS + 1, false)) return ItemStack.EMPTY;
			} else if (stack.is(ModItems.PAINT_BUCKET)) {
				if (!this.moveItemStackTo(stack, SLOT_PAINT, SLOT_PAINT + 1, false)) return ItemStack.EMPTY;
			} else if (index < INV_END) {
				if (!this.moveItemStackTo(stack, HOTBAR_START, HOTBAR_END, false)) return ItemStack.EMPTY;
			} else {
				if (!this.moveItemStackTo(stack, INV_START, INV_END, false)) return ItemStack.EMPTY;
			}
		} else {
			if (!this.moveItemStackTo(stack, INV_START, HOTBAR_END, false)) return ItemStack.EMPTY;
		}

		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		if (stack.getCount() == copy.getCount()) return ItemStack.EMPTY;
		slot.onTake(player, stack);
		return copy;
	}
}

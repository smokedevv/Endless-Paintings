package ua.smokedev1.endlesspaintings.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.block.EaselBlockEntity;
import ua.smokedev1.endlesspaintings.registry.ModItems;
import ua.smokedev1.endlesspaintings.registry.ModMenus;

public final class EaselMenu extends AbstractContainerMenu {
	public static final int SLOT_INPUT = EaselBlockEntity.SLOT_INPUT;
	public static final int SLOT_OUTPUT = EaselBlockEntity.SLOT_OUTPUT;
	public static final int SLOT_PAINT = EaselBlockEntity.SLOT_PAINT;
	private static final int INV_START = 3;
	private static final int INV_END = 30;
	private static final int HOTBAR_START = 30;
	private static final int HOTBAR_END = 39;

	private final Container container;
	private final ContainerData paintData;
	private final BlockPos easelPos;

	public EaselMenu(int containerId, Inventory playerInventory, BlockPos pos) {
		this(containerId, playerInventory, new SimpleContainer(EaselBlockEntity.CONTAINER_SIZE), new SimpleContainerData(1), pos);
	}

	public EaselMenu(int containerId, Inventory playerInventory, Container container, ContainerData paintData, BlockPos pos) {
		super(ModMenus.EASEL, containerId);
		checkContainerSize(container, EaselBlockEntity.CONTAINER_SIZE);
		checkContainerDataCount(paintData, 1);
		this.container = container;
		this.paintData = paintData;
		this.easelPos = pos;
		container.startOpen(playerInventory.player);
		this.addDataSlots(paintData);

		// Easel input slot (1 Blank Canvas, Unfinished Painting, or author's own Original Custom Painting)
		this.addSlot(new Slot(container, SLOT_INPUT, 10, 24) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				if (stack.is(ModItems.BLANK_CANVAS) || stack.is(ModItems.UNFINISHED_PAINTING)) {
					return true;
				}
				if (stack.is(ModItems.CUSTOM_PAINTING)) {
					var data = stack.get(ua.smokedev1.endlesspaintings.registry.ModDataComponents.PAINTING_DATA);
					return data != null && data.hasValidHash() && !data.copy()
							&& data.authorUuid().equals(playerInventory.player.getUUID());
				}
				return false;
			}

			@Override
			public int getMaxStackSize() {
				return 1;
			}
		});

		// Easel output slot (take-only)
		this.addSlot(new Slot(container, SLOT_OUTPUT, 10, 62) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return false;
			}
		});

		// Side-attached Paint Bucket widget slot (aligned inside textures/gui/easel_paint_bucket.png at leftPos - 40, topPos + 18)
		this.addSlot(new Slot(container, SLOT_PAINT, -28, 46) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return stack.is(ModItems.PAINT_BUCKET);
			}

			@Override
			public int getMaxStackSize() {
				return 1;
			}
		});

		// Player inventory (3 rows x 9)
		int invLeft = 74;
		int invTop = 150;
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				this.addSlot(new Slot(playerInventory, col + row * 9 + 9, invLeft + col * 18, invTop + row * 18));
			}
		}

		// Player hotbar (1 row x 9)
		int hotbarTop = invTop + 58;
		for (int col = 0; col < 9; col++) {
			this.addSlot(new Slot(playerInventory, col, invLeft + col * 18, hotbarTop));
		}
	}

	public BlockPos getEaselPos() {
		return easelPos;
	}

	public boolean hasInputCanvas() {
		ItemStack in = container.getItem(SLOT_INPUT);
		return (in.is(ModItems.BLANK_CANVAS) || in.is(ModItems.UNFINISHED_PAINTING) || in.is(ModItems.CUSTOM_PAINTING)) && in.getCount() >= 1;
	}

	public boolean isOutputEmpty() {
		return container.getItem(SLOT_OUTPUT).isEmpty();
	}

	public int getPaintLevel() {
		return ua.smokedev1.endlesspaintings.item.PaintBucketItem.getPaint(this.container.getItem(SLOT_PAINT));
	}

	public int getMaxPaint() {
		ItemStack bucket = this.container.getItem(SLOT_PAINT);
		return bucket.is(ModItems.PAINT_BUCKET)
				? ua.smokedev1.endlesspaintings.item.PaintBucketItem.getMaxPaint(bucket)
				: ua.smokedev1.endlesspaintings.item.PaintBucketItem.MAX_PAINT;
	}

	public boolean isInfiniteBucket() {
		ItemStack bucket = this.container.getItem(SLOT_PAINT);
		return bucket.is(ModItems.PAINT_BUCKET)
				&& ua.smokedev1.endlesspaintings.item.PaintBucketItem.isInfinite(bucket);
	}

	@Override
	public boolean stillValid(Player player) {
		return container.stillValid(player);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = this.slots.get(index);
		if (slot == null || !slot.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();

		if (index == SLOT_INPUT || index == SLOT_OUTPUT || index == SLOT_PAINT) {
			if (!this.moveItemStackTo(stack, INV_START, HOTBAR_END, true)) {
				return ItemStack.EMPTY;
			}
		} else {
			if (this.slots.get(SLOT_PAINT).mayPlace(stack)) {
				if (!this.moveItemStackTo(stack, SLOT_PAINT, SLOT_PAINT + 1, false)) {
					return ItemStack.EMPTY;
				}
			} else if (this.slots.get(SLOT_INPUT).mayPlace(stack)) {
				if (!this.moveItemStackTo(stack, SLOT_INPUT, SLOT_INPUT + 1, false)) {
					return ItemStack.EMPTY;
				}
			} else if (index >= INV_START && index < INV_END) {
				if (!this.moveItemStackTo(stack, HOTBAR_START, HOTBAR_END, false)) {
					return ItemStack.EMPTY;
				}
			} else if (index >= HOTBAR_START && index < HOTBAR_END) {
				if (!this.moveItemStackTo(stack, INV_START, INV_END, false)) {
					return ItemStack.EMPTY;
				}
			}
		}

		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}

		if (stack.getCount() == copy.getCount()) {
			return ItemStack.EMPTY;
		}
		slot.onTake(player, stack);
		return copy;
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		this.container.stopOpen(player);
	}
}

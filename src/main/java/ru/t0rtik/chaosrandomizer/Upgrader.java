package ru.t0rtik.chaosrandomizer;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.LoggerFactory;

/** Окно апгрейдера. Все клики только выбирают: предметы из окна взять нельзя. */
// shortcut: окно сундука вместо своего экрана (без колеса); история только в памяти и в логе.
final class Upgrader {
	private static final Map<Item, Integer> VALUE = new HashMap<>();
	private static final Map<String, Item> TARGETS = new LinkedHashMap<>();

	static {
		VALUE.put(Items.COAL, 2);
		VALUE.put(Items.IRON_INGOT, 10);
		VALUE.put(Items.GOLD_INGOT, 15);
		VALUE.put(Items.EMERALD, 25);
		target("diamond", Items.DIAMOND, 100);
		target("diamond_sword", Items.DIAMOND_SWORD, 220);
		target("totem", Items.TOTEM_OF_UNDYING, 600);
		target("netherite_ingot", Items.NETHERITE_INGOT, 800);
		target("golden_apple", Items.ENCHANTED_GOLDEN_APPLE, 1000);
		target("elytra", Items.ELYTRA, 1500);
		target("nether_star", Items.NETHER_STAR, 2000);
	}

	private static void target(String name, Item item, int value) {
		VALUE.put(item, value);
		TARGETS.put(name, item);
	}

	private static final int INFO = 49;

	private final Map<UUID, List<String>> history = new HashMap<>();
	private final BiConsumer<MinecraftServer, Boolean> onResult;
	private Item item;

	Upgrader(BiConsumer<MinecraftServer, Boolean> onResult) {
		this.onResult = onResult;
	}

	/** Вызывать после Swords.register(). */
	void register() {
		Swords.ALL.forEach((name, sword) -> target("sword_" + name, sword, name.equals("god") ? 3000 : 700));
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("chaosrandomizer", "upgrader"));
		item = new Item(new Item.Properties().setId(key).stacksTo(1));
		Registry.register(BuiltInRegistries.ITEM, key, item);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!player.getItemInHand(hand).is(item)) return InteractionResult.PASS;
			if (player instanceof ServerPlayer server) open(server);
			return InteractionResult.SUCCESS;
		});
		// предмет всегда при игроке: при входе и после каждого возрождения
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> give(listener.player));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> give(newPlayer));
	}

	private void give(ServerPlayer player) {
		if (!player.getInventory().contains(new ItemStack(item))) player.getInventory().add(new ItemStack(item));
	}

	LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("upgrader")
			.executes(c -> {
				open(c.getSource().getPlayerOrException());
				return 1;
			})
			.then(Commands.literal("history").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				List<String> list = history.getOrDefault(player.getUUID(), List.of());
				say(player, list.isEmpty() ? "История пуста" : String.join("\\n", list.subList(Math.max(0, list.size() - 10), list.size())));
				return 1;
			}));
	}

	private void open(ServerPlayer player) {
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new Menu(id, inventory, new SimpleContainer(54)),
			Component.literal("Апгрейдер: выберите ставку внизу")));
	}

	private final class Menu extends ChestMenu {
		private final SimpleContainer box;
		private final List<String> names = List.copyOf(TARGETS.keySet());
		private int stakeSlot = -1;
		private int picked = -1;

		Menu(int id, Inventory inventory, SimpleContainer box) {
			super(MenuType.GENERIC_9x6, id, inventory, box, 6);
			this.box = box;
			draw();
		}

		@Override
		public void clicked(int slot, int button, ContainerInput input, Player player) {
			// super не вызываем: ни один предмет не перемещается
			if (player instanceof ServerPlayer server && input == ContainerInput.PICKUP && slot >= 0 && slot < slots.size()) {
				if (slot >= 54) {
					stakeSlot = slot;
					picked = -1;
				} else if (slot < names.size() && value() > 0) {
					if (picked == slot) play(server, slot);
					else picked = slot;
				}
				draw();
			}
			sendAllDataToRemote();
		}

		@Override
		public ItemStack quickMoveStack(Player player, int slot) {
			return ItemStack.EMPTY;
		}

		/** Ценность выбранной ставки или 0. Стак перечитывается каждый раз. */
		private long value() {
			if (stakeSlot < 0) return 0;
			ItemStack stack = slots.get(stakeSlot).getItem();
			Integer unit = VALUE.get(stack.getItem());
			// изменённые предметы (зачарования, урон, имя) не принимаем: их ценность не посчитать
			if (stack.isEmpty() || unit == null || !stack.getComponentsPatch().isEmpty()) return 0;
			return (long) unit * stack.getCount();
		}

		private String percent(Item target) {
			return String.format(Locale.ROOT, "%.1f%%", Chance.of(value(), VALUE.get(target)) * 100);
		}

		private void draw() {
			long value = value();
			for (int i = 0; i < names.size(); i++) {
				Item target = TARGETS.get(names.get(i));
				ItemStack icon = new ItemStack(target);
				if (value > 0) icon.set(DataComponents.CUSTOM_NAME, Component.literal(names.get(i) + ": шанс " + percent(target)));
				box.setItem(i, icon);
			}
			String text = stakeSlot < 0 ? "1. Нажмите на ставку в своём инвентаре"
				: value == 0 ? "Этот предмет нельзя поставить"
				: picked < 0 ? "2. Выберите цель вверху"
				: "Нажмите ещё раз: шанс " + percent(TARGETS.get(names.get(picked))) + ", при проигрыше стак сгорит";
			ItemStack info = new ItemStack(Items.PAPER);
			info.set(DataComponents.CUSTOM_NAME, Component.literal(text));
			box.setItem(INFO, info);
		}

		private void play(ServerPlayer player, int index) {
			Item target = TARGETS.get(names.get(index));
			Slot slot = slots.get(stakeSlot);
			ItemStack stack = slot.getItem();
			if (value() == 0 || stack.getItem() == target) return;
			double p = Chance.of(value(), VALUE.get(target));
			String line = stack.getCount() + " x " + stack.getItem() + " -> " + names.get(index) + ", шанс " + percent(target);
			boolean win = ThreadLocalRandom.current().nextDouble() < p;
			slot.set(win ? new ItemStack(target) : ItemStack.EMPTY);
			line += win ? ": победа" : ": проигрыш";
			history.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(line);
			LoggerFactory.getLogger("chaosrandomizer").info("{} {}", player.getUUID(), line);
			say(player, line);
			stakeSlot = -1;
			picked = -1;
			onResult.accept(player.level().getServer(), win);
		}
	}

	private static void say(ServerPlayer player, String text) {
		player.sendSystemMessage(Component.literal("[Апгрейдер] " + text));
	}
}

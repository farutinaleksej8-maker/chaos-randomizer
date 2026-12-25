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
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.LoggerFactory;

/** Ставка: весь стак в основной руке. Всё происходит за один вызов в серверном потоке. */
// shortcut: история только в памяти (и в логе); сохранять в мир, когда появится GUI.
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

	private final Map<UUID, List<String>> history = new HashMap<>();
	private final BiConsumer<MinecraftServer, Boolean> onResult;

	Upgrader(BiConsumer<MinecraftServer, Boolean> onResult) {
		this.onResult = onResult;
	}

	LiteralArgumentBuilder<CommandSourceStack> command() {
		Swords.ALL.forEach((name, item) -> target("sword_" + name, item, name.equals("god") ? 3000 : 700));
		var chance = Commands.literal("chance");
		var attempt = Commands.literal("try");
		TARGETS.forEach((name, item) -> {
			chance.then(Commands.literal(name).executes(c -> run(c.getSource().getPlayerOrException(), name, item, false)));
			attempt.then(Commands.literal(name).executes(c -> run(c.getSource().getPlayerOrException(), name, item, true)));
		});
		return Commands.literal("upgrader").then(chance).then(attempt)
			.then(Commands.literal("history").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				List<String> list = history.getOrDefault(player.getUUID(), List.of());
				say(player, list.isEmpty() ? "История пуста" : String.join("\n", list.subList(Math.max(0, list.size() - 10), list.size())));
				return 1;
			}));
	}

	private int run(ServerPlayer player, String name, Item target, boolean commit) {
		ItemStack hand = player.getMainHandItem();
		Integer unit = VALUE.get(hand.getItem());
		// изменённые предметы (зачарования, урон, имя) не принимаем: их ценность не посчитать
		if (hand.isEmpty() || unit == null || hand.getItem() == target || !hand.getComponentsPatch().isEmpty()) {
			say(player, "Возьмите в руку ставку: уголь, железо, золото, изумруды или другой предмет из целей, без зачарований и повреждений");
			return 0;
		}
		double p = Chance.of((long) unit * hand.getCount(), VALUE.get(target));
		String percent = String.format(Locale.ROOT, "%.1f%%", p * 100);
		if (!commit) {
			say(player, "Шанс получить " + name + ": " + percent + ". При проигрыше вся ставка сгорит");
			return 1;
		}
		String stake = hand.getCount() + " x " + hand.getItem();
		boolean win = ThreadLocalRandom.current().nextDouble() < p;
		player.setItemInHand(InteractionHand.MAIN_HAND, win ? new ItemStack(target) : ItemStack.EMPTY);
		String line = stake + " -> " + name + ", шанс " + percent + ": " + (win ? "победа" : "проигрыш");
		history.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(line);
		LoggerFactory.getLogger("chaosrandomizer").info("{} {}", player.getUUID(), line);
		say(player, line);
		onResult.accept(player.level().getServer(), win);
		return 1;
	}

	private static void say(ServerPlayer player, String text) {
		player.sendSystemMessage(Component.literal("[Апгрейдер] " + text));
	}
}

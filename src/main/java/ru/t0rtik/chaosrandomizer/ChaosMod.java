package ru.t0rtik.chaosrandomizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.CommandPermissionLevels;

// shortcut: тексты и интервал зашиты в код; конфиг и ru_ru/en_us появятся вместе с GUI.
public final class ChaosMod implements ModInitializer {
	private static final int INTERVAL = 20 * 120;

	private final Events events = new Events();
	private Scheduler scheduler;
	private final Upgrader upgrader = new Upgrader((server, win) -> {
		if (events.active() == null) events.start(scheduler.pick(win ? Events.GOOD : Events.BAD), server);
	});
	private boolean running;

	@Override
	public void onInitialize() {
		Swords.register();
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !events.protects(entity));
		// Игра начинается сразу при входе в мир; таймер идёт, только пока есть игроки.
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			scheduler = new Scheduler(INTERVAL, new Random());
			running = true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> events.stop());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			events.tick(server);
			if (running && events.active() == null && server.getPlayerList().getPlayerCount() > 0 && scheduler.tick()) {
				List<String> all = new ArrayList<>(Events.GOOD);
				all.addAll(Events.BAD);
				all.addAll(Events.MEME);
				events.start(scheduler.pick(all), server);
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
			dispatcher.register(upgrader.command());
			var choose = Commands.literal("choose");
			for (int i = 1; i <= 3; i++) {
				int option = i;
				choose.then(Commands.literal(String.valueOf(i)).executes(c ->
					events.choose(c.getSource().getPlayerOrException(), option) ? 1 : reply(c.getSource(), "Сейчас выбирать нечего")));
			}
			dispatcher.register(Commands.literal("chaos").then(choose));
			dispatcher.register(Commands.literal("chaos")
				.then(Commands.literal("timer").executes(c -> reply(c.getSource(),
					running ? "До события: " + scheduler.secondsLeft() + " с" : "События остановлены")))
				.then(Commands.literal("start").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
					.executes(c -> {
						running = true;
						return reply(c.getSource(), "События запущены");
					}))
				.then(Commands.literal("stop").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
					.executes(c -> {
						running = false;
						events.stop();
						return reply(c.getSource(), "События остановлены");
					}))
				.then(Commands.literal("event").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
					.then(Commands.literal("good").executes(c -> run(c.getSource(), Events.GOOD)))
					.then(Commands.literal("bad").executes(c -> run(c.getSource(), Events.BAD)))
					.then(Commands.literal("meme").executes(c -> run(c.getSource(), Events.MEME)))));
		});
	}

	private int run(CommandSourceStack source, List<String> ids) {
		String id = scheduler.pick(ids);
		events.start(id, source.getServer());
		return reply(source, "Запущено: " + id);
	}

	private static int reply(CommandSourceStack source, String text) {
		source.sendSuccess(() -> Component.literal(text), false);
		return 1;
	}
}

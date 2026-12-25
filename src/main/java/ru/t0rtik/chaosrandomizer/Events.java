package ru.t0rtik.chaosrandomizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Одно активное событие за раз. Всё, что оно создало, удаляется в stop(). */
// shortcut: временные мобы помнятся только в памяти; после краша или выгрузки чанка они останутся. Пометить тегом и чистить при загрузке.
final class Events {
	static final List<String> GOOD = List.of("heal", "boost", "meteor", "choice");
	static final List<String> BAD = List.of("zombie_steps", "creeper_ring");
	static final List<String> MEME = List.of("chicken_parade", "dance_wave");

	private final List<Entity> spawned = new ArrayList<>();
	private final Map<UUID, Vec3> lastPos = new HashMap<>();
	private String active;
	private final List<UUID> chosen = new ArrayList<>();
	private Vec3 center;
	private int age;

	String active() {
		return active;
	}

	void start(String id, MinecraftServer server) {
		stop();
		active = id;
		age = 0;
		List<ServerPlayer> list = players(server);
		if (list.isEmpty()) return;
		center = list.getFirst().position();
		for (ServerPlayer player : list) {
			switch (id) {
				case "heal" -> {
					player.heal(player.getMaxHealth());
					player.getFoodData().setFoodLevel(20);
					say(player, "Удача: здоровье и голод восстановлены");
				}
				case "zombie_steps" -> say(player, "Через 5 секунд: зомби ходят только вместе с тобой. Замри!");
				case "chicken_parade" -> {
					say(player, "Куриный парад!");
					for (int i = 0; i < 8; i++) spawn(player, EntityTypes.CHICKEN, 4);
				}
				case "boost" -> {
					effect(player, MobEffects.SPEED, 60, 1);
					effect(player, MobEffects.JUMP_BOOST, 60, 1);
					say(player, "Минута скорости и прыжков");
				}
				case "choice" -> say(player, "Выберите за 30 с одно: /chaos choose 1 (сила), 2 (защита), 3 (регенерация)");
				case "meteor" -> say(player, "Метеорит! Найдите столб огня и добегите первым, 60 с");
				case "creeper_ring" -> say(player, "Кольцо криперов сжимается. Оставайтесь внутри!");
				case "dance_wave" -> say(player, "Танцевальная волна!");
				default -> throw new IllegalArgumentException(id);
			}
		}
		ServerLevel level = (ServerLevel) list.getFirst().level();
		if (id.equals("meteor")) {
			double angle = level.getRandom().nextDouble() * Math.PI * 2;
			center = center.add(Math.cos(angle) * 25, 0, Math.sin(angle) * 25);
		}
		if (id.equals("creeper_ring")) for (int i = 0; i < 10; i++) spawn(list.getFirst(), EntityTypes.CREEPER, 10);
		if (id.equals("dance_wave")) for (int i = 0; i < 8; i++) spawn(list.getFirst(), EntityTypes.VILLAGER, 5);
		// статисты: не взрываются, не торгуют с места и не дают лута
		if (id.equals("creeper_ring") || id.equals("dance_wave") || id.equals("chicken_parade")) {
			for (Entity entity : spawned) {
				if (entity instanceof Mob mob && !id.equals("chicken_parade")) mob.setNoAi(true);
			}
		}
	}

	/** Статисты мирных событий и криперы кольца не получают урон. */
	boolean protects(Entity entity) {
		return active != null && !active.equals("zombie_steps") && spawned.contains(entity);
	}

	boolean choose(ServerPlayer player, int option) {
		if (!"choice".equals(active) || chosen.contains(player.getUUID())) return false;
		chosen.add(player.getUUID());
		effect(player, option == 1 ? MobEffects.STRENGTH : option == 2 ? MobEffects.RESISTANCE : MobEffects.REGENERATION, 120, 0);
		say(player, "Выбор принят");
		return true;
	}

	void tick(MinecraftServer server) {
		if (active == null) return;
		age++;
		int duration = switch (active) {
			case "zombie_steps" -> 20 * 65;
			case "chicken_parade", "choice" -> 20 * 30;
			case "meteor", "creeper_ring" -> 20 * 60;
			case "dance_wave" -> 20 * 20;
			default -> 20;
		};
		if (age >= duration || players(server).isEmpty()) {
			stop();
			return;
		}
		switch (active) {
			case "zombie_steps" -> zombieSteps(server);
			case "creeper_ring" -> creeperRing(server);
			case "meteor" -> meteor(server);
			case "dance_wave" -> {
				for (int i = 0; i < spawned.size(); i++) {
					Entity dancer = spawned.get(i);
					double hop = Math.max(0, Math.sin(age * 0.3 - i)) - Math.max(0, Math.sin((age - 1) * 0.3 - i));
					dancer.setPos(dancer.getX(), dancer.getY() + hop, dancer.getZ());
				}
			}
			default -> { }
		}
	}

	// EV-B-002, упрощённо: три цикла по 20 с, радиус 10 -> 3. Урон не добивает.
	private void creeperRing(MinecraftServer server) {
		double radius = 10 - 7 * ((age % 400) / 400.0);
		for (int i = 0; i < spawned.size(); i++) {
			double angle = Math.PI * 2 * i / spawned.size();
			Entity creeper = spawned.get(i);
			creeper.setPos(center.x + Math.cos(angle) * radius, creeper.getY(), center.z + Math.sin(angle) * radius);
		}
		// первые 3 с каждого цикла без урона, чтобы успеть вернуться
		if (age % 20 != 0 || age % 400 < 60) return;
		for (ServerPlayer player : players(server)) {
			if (Math.hypot(player.getX() - center.x, player.getZ() - center.z) > radius && player.getHealth() > 4) {
				ServerLevel level = (ServerLevel) player.level();
				player.hurtServer(level, level.damageSources().magic(), 2);
				say(player, "Вне круга!");
			}
		}
	}

	private void meteor(MinecraftServer server) {
		for (ServerPlayer player : players(server)) {
			ServerLevel level = (ServerLevel) player.level();
			if (age % 10 == 0) {
				for (int y = -5; y < 30; y += 2) level.sendParticles(ParticleTypes.FLAME, center.x, center.y + y, center.z, 3, 0.2, 0.5, 0.2, 0);
			}
			// победа по расстоянию по горизонтали: высота точки падения заранее неизвестна
			if (Math.hypot(player.getX() - center.x, player.getZ() - center.z) < 2) {
				ItemEntity loot = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), new ItemStack(List.copyOf(Swords.ALL.values()).get(level.getRandom().nextInt(Swords.ALL.size()))));
				level.addFreshEntity(loot);
				say(player, "В метеорите был меч!");
				stop();
				return;
			}
		}
	}

	// EV-B-001, упрощённо: 5 с предупреждение, затем три фазы по 15 с с паузами по 5 с.
	private void zombieSteps(MinecraftServer server) {
		int t = age - 100;
		if (t < 0) return;
		boolean pause = t % 400 >= 300;
		if (t % 400 == 0) {
			removeSpawned();
			for (ServerPlayer player : players(server)) {
				for (int i = 0; i < 3; i++) spawn(player, EntityTypes.ZOMBIE, 9);
			}
		}
		boolean moved = false;
		for (ServerPlayer player : players(server)) {
			Vec3 before = lastPos.put(player.getUUID(), player.position());
			if (before != null && before.distanceToSqr(player.position()) > 0.001) moved = true;
			if (age % 10 == 0 && !pause) {
				((ServerLevel) player.level()).sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 2.3, player.getZ(), 5, 0.2, 0.1, 0.2, 0);
			}
		}
		for (Entity entity : spawned) {
			if (entity instanceof Mob mob) {
				mob.setNoAi(pause || !moved);
				mob.clearFire();
			}
		}
	}

	private void spawn(ServerPlayer player, net.minecraft.world.entity.EntityType<?> type, int radius) {
		ServerLevel level = (ServerLevel) player.level();
		double angle = level.getRandom().nextDouble() * Math.PI * 2;
		BlockPos base = player.blockPosition().offset((int) (Math.cos(angle) * radius), 0, (int) (Math.sin(angle) * radius));
		// нет свободного места рядом по высоте: пропускаем, а не замуровываем моба в стене
		for (int dy = 3; dy >= -3; dy--) {
			BlockPos pos = base.above(dy);
			if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir() && !level.getBlockState(pos.below()).isAir()) {
				Entity entity = type.spawn(level, pos, EntitySpawnReason.TRIGGERED);
				if (entity != null) spawned.add(entity);
				return;
			}
		}
	}

	private void removeSpawned() {
		spawned.forEach(Entity::discard);
		spawned.clear();
	}

	void stop() {
		removeSpawned();
		lastPos.clear();
		chosen.clear();
		active = null;
	}

	private static void effect(ServerPlayer player, Holder<MobEffect> effect, int seconds, int amplifier) {
		player.addEffect(new MobEffectInstance(effect, seconds * 20, amplifier));
	}

	private static List<ServerPlayer> players(MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
	}

	private static void say(ServerPlayer player, String text) {
		player.sendSystemMessage(Component.literal("[Хаос] " + text));
	}
}

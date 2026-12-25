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
	static final List<String> GOOD = List.of("heal", "boost", "meteor", "choice", "rune_hunt");
	static final List<String> BAD = List.of("zombie_steps", "creeper_ring", "skeleton_rhythm", "phantom_shadow", "crossfire", "witch_roulette", "hot_plates");
	static final List<String> MEME = List.of("chicken_parade", "dance_wave");

	private final List<Entity> spawned = new ArrayList<>();
	private final Map<UUID, Vec3> lastPos = new HashMap<>();
	private String active;
	private final List<UUID> chosen = new ArrayList<>();
	private Vec3 center;
	private int runes;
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
				case "rune_hunt" -> say(player, "Соберите 3 руны по зелёным огням, 55 с");
				case "skeleton_rhythm" -> say(player, "Залпы по ритму: уходите с подсвеченных клеток");
				case "phantom_shadow" -> say(player, "Фантомы бьют по тени: не стойте на месте");
				case "crossfire" -> say(player, "Перекрёстный огонь: держитесь чистого коридора");
				case "witch_roulette" -> say(player, "Встаньте на руну того цвета, что назовут ведьмы");
				case "hot_plates" -> say(player, "Горячие плиты: уходите с огня до вспышки");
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
		if (id.equals("rune_hunt")) {
			runes = 0;
			nextRune(level);
		}
		var extra = switch (id) {
			case "skeleton_rhythm" -> EntityTypes.SKELETON;
			case "phantom_shadow" -> EntityTypes.PHANTOM;
			case "crossfire" -> EntityTypes.PILLAGER;
			case "witch_roulette" -> EntityTypes.WITCH;
			case "hot_plates" -> EntityTypes.MAGMA_CUBE;
			default -> null;
		};
		if (extra != null) {
			for (int i = 0; i < 4; i++) spawn(list.getFirst(), extra, 9);
			for (Entity entity : spawned) if (entity instanceof Mob mob) mob.setNoAi(true);
		}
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
			case "meteor", "creeper_ring", "skeleton_rhythm", "phantom_shadow", "crossfire", "witch_roulette", "hot_plates" -> 20 * 58;
			case "rune_hunt" -> 20 * 55;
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
			case "rune_hunt" -> runeHunt(server);
			case "skeleton_rhythm", "phantom_shadow", "crossfire", "witch_roulette", "hot_plates" -> strikes(server);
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

	// цикл 3 с: 2,9 с подсветка, затем удар. Урон не добивает.
	private void strikes(MinecraftServer server) {
		int cycle = age / 60;
		boolean shadow = active.equals("phantom_shadow");
		for (ServerPlayer player : players(server)) {
			ServerLevel level = (ServerLevel) player.level();
			if (shadow && age % 60 == 1) lastPos.put(player.getUUID(), player.position());
			Vec3 mark = lastPos.get(player.getUUID());
			if (age % 60 == 2 && active.equals("witch_roulette")) say(player, cycle % 2 == 0 ? "Ведьмы: ЗЕЛЁНАЯ руна!" : "Ведьмы: ФИОЛЕТОВАЯ руна!");
			if (age % 10 == 0) {
				if (shadow && mark != null) {
					level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mark.x, mark.y + 0.2, mark.z, 40, 1.2, 0.05, 1.2, 0);
				} else if (active.equals("witch_roulette")) {
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, center.x + 4, center.y + 0.5, center.z, 20, 0.6, 0.3, 0.6, 0);
					level.sendParticles(ParticleTypes.WITCH, center.x - 4, center.y + 0.5, center.z, 20, 0.6, 0.3, 0.6, 0);
				} else {
					for (int x = -6; x <= 6; x++) {
						for (int z = -6; z <= 6; z++) {
							if (Zones.danger(active, x + 0.5, z + 0.5, cycle)) {
								level.sendParticles(ParticleTypes.FLAME, center.x + x + 0.5, center.y + 0.1, center.z + z + 0.5, 1, 0, 0, 0, 0);
							}
						}
					}
				}
			}
			if (age % 60 != 59 || player.getHealth() <= 4) continue;
			double dx = player.getX() - center.x;
			double dz = player.getZ() - center.z;
			boolean hit = shadow
				? mark != null && Math.hypot(player.getX() - mark.x, player.getZ() - mark.z) < 3
				// дальше 12 блоков игрок вышел из арены: не наказываем
				: Math.hypot(dx, dz) < 12 && Zones.danger(active, dx, dz, cycle);
			if (hit) player.hurtServer(level, level.damageSources().magic(), 3);
		}
	}

	private void nextRune(ServerLevel level) {
		double angle = level.getRandom().nextDouble() * Math.PI * 2;
		center = center.add(Math.cos(angle) * 12, 0, Math.sin(angle) * 12);
	}

	private void runeHunt(MinecraftServer server) {
		for (ServerPlayer player : players(server)) {
			ServerLevel level = (ServerLevel) player.level();
			if (age % 10 == 0) {
				for (int y = -3; y < 8; y++) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, center.x, center.y + y, center.z, 3, 0.2, 0.3, 0.2, 0);
			}
			if (Math.hypot(player.getX() - center.x, player.getZ() - center.z) < 2) {
				if (++runes < 3) {
					say(player, "Руна " + runes + " из 3");
					nextRune(level);
				} else {
					level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY(), player.getZ(), new ItemStack(Items.EMERALD, 12)));
					say(player, "Все руны найдены!");
					stop();
				}
				return;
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

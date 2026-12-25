package ru.t0rtik.chaosrandomizer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;

/** Мечи 001-020 из ТЗ. Эффект срабатывает после нанесённого удара (не добивающего). */
// shortcut: текстуры ванильные; свои модели нужны по ТЗ. Откаты и счётчики не переживают перезапуск.
final class Swords {
	static final Map<String, Item> ALL = new java.util.LinkedHashMap<>();
	private static final Map<String, Long> READY = new HashMap<>();
	private static final Map<String, Integer> HITS = new HashMap<>();

	static void register() {
		for (String name : List.of("god", "dragon", "lightning", "vampire", "darkness", "frog", "slime", "lava", "ice", "time", "gravity", "blast", "slap", "sigma", "sky", "ghost", "poison", "blackhole", "netherite_x", "chaos")) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("chaosrandomizer", "sword_" + name));
			Item item = new Item(new Item.Properties().setId(key).sword(ToolMaterial.DIAMOND, 3.0F, -2.4F));
			Registry.register(BuiltInRegistries.ITEM, key, item);
			ALL.put(name, item);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(tab -> ALL.values().forEach(tab::accept));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
			// только прямой удар игрока; урон способностей идёт без атакующего, поэтому рекурсии нет
			if (blocked || taken <= 0 || !(source.getDirectEntity() instanceof ServerPlayer player) || target == player) return;
			Item held = player.getMainHandItem().getItem();
			ALL.forEach((name, item) -> {
				if (item == held) hit(name, player, target, taken);
			});
		});
	}

	private static void hit(String name, ServerPlayer player, LivingEntity target, float taken) {
		ServerLevel level = (ServerLevel) player.level();
		switch (name) {
			case "god" -> {
				if (ready(player, name, 45)) {
					for (int y = 0; y < 12; y++) level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + y, target.getZ(), 4, 0.1, 0.3, 0.1, 0);
					bonus(level, target, taken + 20);
				}
			}
			case "dragon" -> {
				if (nth(player, name, 3)) target.igniteForSeconds(4);
			}
			// shortcut: "полный заряд" определяется по урону >= 5
			case "lightning" -> {
				if (taken >= 5) {
					for (Mob mob : enemies(level, target, 5).stream().limit(2).toList()) {
						level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mob.getX(), mob.getY() + 1, mob.getZ(), 20, 0.3, 0.6, 0.3, 0);
						mob.hurtServer(level, level.damageSources().magic(), 5);
					}
				}
			}
			case "vampire" -> {
				if (!(target instanceof ServerPlayer)) player.heal(Math.min(2, taken * 0.04F));
			}
			case "darkness" -> {
				effect(target, MobEffects.WEAKNESS, 4, 0);
				effect(target, MobEffects.DARKNESS, 2, 0);
			}
			case "frog" -> {
				target.push(0, 0.5, 0);
				effect(player, MobEffects.JUMP_BOOST, 3, 1);
			}
			case "slime" -> {
				if (nth(player, name, 4)) {
					for (Mob mob : enemies(level, player, 4)) {
						double dx = mob.getX() - player.getX();
						double dz = mob.getZ() - player.getZ();
						double length = Math.max(0.1, Math.hypot(dx, dz));
						mob.push(dx / length, 0.3, dz / length);
					}
				}
			}
			case "lava" -> {
				target.igniteForSeconds(3);
				level.sendParticles(ParticleTypes.FLAME, target.getX(), target.getY() + 0.5, target.getZ(), 25, 0.4, 0.5, 0.4, 0.02);
			}
			case "ice" -> effect(target, MobEffects.SLOWNESS, 3, 3);
			case "time" -> {
				if (ready(player, name, 30)) {
					for (Mob mob : enemies(level, player, 8)) effect(mob, MobEffects.SLOWNESS, 3, 4);
				}
			}
			case "gravity" -> {
				if (taken >= 5 && ready(player, name, 8)) pull(level, target, 6);
			}
			case "blast" -> {
				if (ready(player, name, 6)) {
					level.sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + 1, target.getZ(), 3, 0.5, 0.5, 0.5, 0);
					for (Mob mob : enemies(level, target, 4)) {
						mob.hurtServer(level, level.damageSources().magic(), 6);
						mob.push((mob.getX() - target.getX()) * 0.3, 0.5, (mob.getZ() - target.getZ()) * 0.3);
					}
				}
			}
			case "slap" -> {
				if (level.getRandom().nextInt(8) == 0) {
					level.sendParticles(ParticleTypes.HEART, target.getX(), target.getY() + 2, target.getZ(), 6, 0.4, 0.3, 0.4, 0);
					player.sendOverlayMessage(Component.literal("МЯУ!"));
					bonus(level, target, taken + 10);
				}
			}
			case "sigma" -> {
				if (nth(player, name, 4)) {
					effect(player, MobEffects.GLOWING, 5, 0);
					bonus(level, target, taken + 14);
				}
			}
			case "sky" -> {
				if (ready(player, name, 10)) {
					effect(target, MobEffects.GLOWING, 6, 0);
					level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + 3, target.getZ(), 20, 0.1, 1.5, 0.1, 0);
					bonus(level, target, taken + 12);
				}
			}
			case "ghost" -> {
				if (ready(player, name, 10)) {
					effect(player, MobEffects.SPEED, 2, 3);
					effect(player, MobEffects.RESISTANCE, 2, 1);
				}
			}
			case "poison" -> effect(target, MobEffects.POISON, 4, 0);
			case "blackhole" -> {
				if (ready(player, name, 20)) {
					level.sendParticles(ParticleTypes.PORTAL, target.getX(), target.getY() + 1, target.getZ(), 80, 1, 1, 1, 0.5);
					pull(level, target, 7);
					for (Mob mob : enemies(level, target, 7)) mob.hurtServer(level, level.damageSources().magic(), 6);
				}
			}
			case "netherite_x" -> {
				if (nth(player, name, 3)) target.push(0, 0.6, 0);
			}
			case "chaos" -> {
				switch (level.getRandom().nextInt(6)) {
					case 0 -> target.igniteForSeconds(3);
					case 1 -> effect(target, MobEffects.SLOWNESS, 3, 3);
					case 2 -> {
						level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY() + 1, target.getZ(), 20, 0.3, 0.6, 0.3, 0);
						bonus(level, target, taken + 11);
					}
					case 3 -> target.push(0, 0.6, 0);
					case 4 -> player.heal(1);
					default -> effect(target, MobEffects.GLOWING, 6, 0);
				}
			}
			default -> { }
		}
	}

	/** Доп. урон сразу после удара: из-за неуязвимости проходит только разница с ударом, поэтому он прибавлен в amount. */
	private static void bonus(ServerLevel level, LivingEntity target, float amount) {
		target.hurtServer(level, level.damageSources().magic(), amount);
	}

	private static void pull(ServerLevel level, LivingEntity to, double radius) {
		for (Mob mob : enemies(level, to, radius)) {
			mob.push((to.getX() - mob.getX()) * 0.25, 0.2, (to.getZ() - mob.getZ()) * 0.25);
		}
	}

	private static List<Mob> enemies(ServerLevel level, LivingEntity around, double radius) {
		return new ArrayList<>(level.getEntitiesOfClass(Mob.class, around.getBoundingBox().inflate(radius), m -> m instanceof Enemy && m != around));
	}

	private static boolean ready(ServerPlayer player, String name, int seconds) {
		String key = player.getUUID() + name;
		long now = player.level().getGameTime();
		Long until = READY.get(key);
		// until дальше, чем на один откат, означает, что это другой мир
		if (until != null && now < until && until - now <= seconds * 20L) return false;
		READY.put(key, now + seconds * 20L);
		return true;
	}

	private static boolean nth(ServerPlayer player, String name, int n) {
		return HITS.merge(player.getUUID() + name, 1, Integer::sum) % n == 0;
	}

	private static void effect(LivingEntity target, Holder<MobEffect> effect, int seconds, int amplifier) {
		target.addEffect(new MobEffectInstance(effect, seconds * 20, amplifier));
	}
}

package ru.t0rtik.chaosrandomizer;

/** Геометрия опасных зон относительно центра арены. Без классов Minecraft, чтобы тестировать отдельно. */
public final class Zones {
	public static boolean danger(String id, double dx, double dz, int cycle) {
		return switch (id) {
			// EV-B-003: три рисунка по очереди
			case "skeleton_rhythm" -> switch (cycle % 3) {
				case 0 -> Math.floorMod((int) Math.floor(dx), 4) < 2;
				case 1 -> Math.floorMod((int) Math.floor(dz), 4) < 2;
				default -> Math.hypot(dx, dz) < 3;
			};
			// EV-B-007: безопасен только коридор, он поворачивается после залпа
			case "crossfire" -> Math.abs(cycle % 2 == 0 ? dx : dz) > 1.5;
			// EV-B-008: безопасна только руна названного цвета
			case "witch_roulette" -> Math.hypot(dx - (cycle % 2 == 0 ? 4 : -4), dz) > 1.5;
			// EV-B-009: шахматные плиты меняются местами
			case "hot_plates" -> Math.floorMod((int) Math.floor(dx / 2) + (int) Math.floor(dz / 2) + cycle, 2) == 0;
			default -> false;
		};
	}
}

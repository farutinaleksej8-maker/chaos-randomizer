package ru.t0rtik.chaosrandomizer;

/** Формула апгрейдера из ТЗ: p = clamp(base * ставка / цель, 0.5%, 95%). */
public final class Chance {
	public static double of(long stake, long target) {
		return Math.clamp(0.95 * stake / target, 0.005, 0.95);
	}
}

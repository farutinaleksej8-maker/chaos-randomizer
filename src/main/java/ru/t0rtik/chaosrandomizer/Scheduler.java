package ru.t0rtik.chaosrandomizer;

import java.util.List;
import java.util.Random;

/** Таймер между событиями и выбор без повтора подряд. Без классов Minecraft, чтобы тестировать отдельно. */
public final class Scheduler {
	private final int interval;
	private final Random random;
	private int left;
	private String last;

	public Scheduler(int interval, int first, Random random) {
		this.interval = interval;
		this.random = random;
		this.left = first;
	}

	/** true ровно в тот тик, когда пора запускать событие. */
	public boolean tick() {
		if (--left > 0) return false;
		left = interval;
		return true;
	}

	public int secondsLeft() {
		return (left + 19) / 20;
	}

	public String pick(List<String> ids) {
		List<String> pool = ids.stream().filter(id -> !id.equals(last)).toList();
		if (pool.isEmpty()) pool = ids;
		return last = pool.get(random.nextInt(pool.size()));
	}
}

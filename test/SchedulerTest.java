import java.util.List;
import java.util.Random;
import ru.t0rtik.chaosrandomizer.Chance;
import ru.t0rtik.chaosrandomizer.Scheduler;
import ru.t0rtik.chaosrandomizer.Zones;

public class SchedulerTest {
	public static void main(String[] args) {
		Scheduler s = new Scheduler(40, 40, new Random(1));
		for (int i = 0; i < 39; i++) assert !s.tick();
		assert s.tick() && s.secondsLeft() == 2;
		String prev = null;
		for (int i = 0; i < 1000; i++) {
			String id = s.pick(List.of("a", "b", "c"));
			assert !id.equals(prev);
			prev = id;
		}
		assert s.pick(List.of("x")).equals("x") && s.pick(List.of("x")).equals("x");
		assert Math.abs(Chance.of(50, 100) - 0.475) < 1e-9;
		assert Chance.of(1, 1_000_000) == 0.005 && Chance.of(5000, 100) == 0.95;
		for (String id : new String[] {"skeleton_rhythm", "crossfire", "witch_roulette", "hot_plates"}) {
			for (int cycle = 0; cycle < 6; cycle++) {
				int hit = 0, safe = 0;
				for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
					if (Zones.danger(id, x, z, cycle)) hit++; else safe++;
				}
				assert hit > 0 && safe > 0 : id + " " + cycle;
			}
		}
		System.out.println("OK");
	}
}

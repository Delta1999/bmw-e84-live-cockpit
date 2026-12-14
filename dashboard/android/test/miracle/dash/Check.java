package miracle.dash;

/** Comprobación ejecutable de la lógica pura (sin Android): ./test.sh */
public class Check {
    static void eq(Object a, Object b) { if (!a.equals(b)) throw new AssertionError(a + " != " + b); }
    public static void main(String[] x) {
        eq(NavListener.q("a\"b\\c\nd"), "\"a\\\"b\\\\c d\"");
        eq(NavListener.q(""), "\"\"");
        eq(MainActivity.gear(0, "x"), "P"); eq(MainActivity.gear(1, "x"), "R");
        eq(MainActivity.gear(2, "x"), "N"); eq(MainActivity.gear(4, "x"), "D"); eq(MainActivity.gear(9, "D"), "D");
        eq(NavListener.isNav(true, false, "", ""), true);
        eq(NavListener.isNav(false, true, "300 m", "Gira"), true);
        eq(NavListener.isNav(false, true, "Waze", ""), false);
        eq(NavListener.isNav(false, false, "a", "b"), false);
        // velocidad KWP: 0x000D (u8 km/h) y 0x0884 (u16 × 0,01); se queda con la mayor válida
        eq(ObdCoolant.kwpSpeed("3C1770"), 60.0);
        eq(ObdCoolant.kwpSpeed("FF1770"), 60.0);
        eq(ObdCoolant.kwpSpeed("00FFFF"), 0.0);
        eq(ObdCoolant.kwpSpeed("FFFFFF"), -1.0);
        // la marcha (job 4) y la velocidad (job 21) se piden en cada tramo de 6 peticiones, también al dar la vuelta
        for (int job : new int[] {4, 21}) {
            int n = ObdCoolant.ORDER.length, first = -1, prev = -1;
            for (int i = 0; i < n; i++) if (ObdCoolant.ORDER[i] == job) { if (first < 0) first = i; else if (i - prev > 6) throw new AssertionError("job " + job + " hueco " + (i - prev)); prev = i; }
            if (first + n - prev > 6) throw new AssertionError("job " + job + " hueco al dar la vuelta");
        }
        System.out.println("OK");
    }
}

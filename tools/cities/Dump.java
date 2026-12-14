import com.sparky.lanternring.cities.*;
import com.sparky.lanternring.cities.Plot.Pen;
import java.io.PrintWriter;
import java.util.Map;
import java.util.Random;

/** Writes designs as "x y z state" lines for draw.py. java -cp <classes> Dump <outdir> [name...] ; see draw.sh */
public class Dump {
	public static void main(String[] a) throws Exception {
		String[] all = {"smithy_0", "smithy_1", "smithy_2", "cathedral_0", "cathedral_1", "cathedral_2", "cathedral_3", "houses", "market"};
		for (String n : a.length > 1 ? java.util.Arrays.copyOfRange(a, 1, a.length) : all) {
			int k = n.charAt(n.length() - 1) - '0';
			Plot p = n.startsWith("city") ? new CityPlan(11 + k, k % 3, k < 3, k % 3 == 0 ? Builds.DARK : k % 3 == 1 ? Builds.COLD : Builds.DARK).plot : new Plot();
			Pen b = new Pen(p, new Random(7 + k), 0, 0, 0, 0);
			if (n.startsWith("city")) { }
			else if (n.equals("hall")) Builds.hall(b, Builds.DARK);
			else if (n.equals("well")) Builds.well(b, Builds.DARK);
			else if (n.startsWith("stall")) Builds.stall(b, Builds.DARK, k, Builds.GOODS[new int[] {4, 3, 6}[k]][0], Builds.GOODS[new int[] {4, 3, 6}[k]][1]);
			else if (n.startsWith("smithy")) Smithies.build(b, Builds.DARK, k);
			else if (n.startsWith("cathedral")) Cathedral.build(b, k, new int[] {0, 2, 1, 1}[k], new String[] {"blue", "cyan", "purple", "blue"}[k], k != 1);
			else if (n.equals("houses")) {
				String[] jobs = {"", "butcher", "", "farmer", "librarian", "", "mason", "fletcher"};
				for (int i = 0; i < 8; i++) Builds.house(new Pen(p, new Random(20 + i), i * 12, 0, 0, 0), i < 4 ? Builds.DARK : i < 6 ? Builds.COLD : Builds.HOT, 8 + i % 2, 9, i % 4, jobs[i]);
			} else {
				Builds.hall(new Pen(p, new Random(1), 10, 0, 12, 0), Builds.DARK);
				Builds.well(new Pen(p, new Random(1), 34, 0, 10, 0), Builds.DARK);
				for (int i = 0; i < 5; i++) Builds.stall(new Pen(p, new Random(i), i * 8, 0, i % 2 * 2, 0), Builds.DARK, i % 3, Builds.GOODS[i][0], Builds.GOODS[i][1]);
			}
			if (!n.startsWith("city")) p.join();
			try (PrintWriter w = new PrintWriter(a[0] + "/" + n + ".txt", "UTF-8")) {
				for (Map.Entry<Long, String> e : p.blocks.entrySet()) w.println(Plot.kx(e.getKey()) + " " + Plot.ky(e.getKey()) + " " + Plot.kz(e.getKey()) + " " + e.getValue());
			}
			System.out.println(n + " " + p.blocks.size() + " blocks, " + p.spots.size() + " spots");
		}
	}
}

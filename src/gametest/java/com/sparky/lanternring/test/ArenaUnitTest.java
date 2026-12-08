package com.sparky.lanternring.test;

import java.util.List;

/**
 * ARENA2: the Fossil canyon's checks with no game. Run: javac arena/FossilCanyon.java ArenaChecks.java
 * ArenaUnitTest.java, then java -cp <classes> com.sparky.lanternring.test.ArenaUnitTest. The rope range is WebRope.RANGE.
 */
public final class ArenaUnitTest {
	public static void main(String[] args) {
		List<String> fail = ArenaChecks.run(50);
		for (String f : fail) System.out.println("FAIL " + f);
		System.out.println(fail.isEmpty() ? "ArenaUnitTest: all green" : "ArenaUnitTest: " + fail.size() + " failed");
		if (!fail.isEmpty()) System.exit(1);
	}
}

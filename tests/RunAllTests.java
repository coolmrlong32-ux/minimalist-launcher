import com.niagara.local.ColorOsBackgroundPolicyTest;
import com.niagara.local.RecentAppsTrackerTest;

public final class RunAllTests {
    public static void main(String[] args) {
        ColorOsBackgroundPolicyTest.run();
        RecentAppsTrackerTest.run();
        System.out.println("ALL TESTS PASSED.");
    }
}

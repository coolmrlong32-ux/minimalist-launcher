import com.niagara.local.AppSearchEngineTest;
import com.niagara.local.AuroraThemeTest;
import com.niagara.local.ColorOsBackgroundPolicyTest;
import com.niagara.local.IconContentAnalyzerTest;
import com.niagara.local.LunarStatusEngineTest;
import com.niagara.local.NotificationDisplayPolicyTest;
import com.niagara.local.PinyinEngineTest;
import com.niagara.local.QuickCalcEngineTest;
import com.niagara.local.RecentAppsTrackerTest;
import com.niagara.local.WaveRailGeometryTest;
import com.niagara.local.WeatherSyncEngineTest;

public final class RunAllTests {
    public static void main(String[] args) {
        ColorOsBackgroundPolicyTest.run();
        NotificationDisplayPolicyTest.run();
        WaveRailGeometryTest.run();
        IconContentAnalyzerTest.run();
        RecentAppsTrackerTest.run();
        PinyinEngineTest.run();
        QuickCalcEngineTest.run();
        LunarStatusEngineTest.run();
        WeatherSyncEngineTest.run();
        AppSearchEngineTest.run();
        AuroraThemeTest.run();
        System.out.println("ALL 11 TEST SUITES PASSED.");
    }
}

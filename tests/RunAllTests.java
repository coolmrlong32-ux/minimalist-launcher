package com.niagara.local;

/**
 * Aggregated pure-JVM test runner for all launcher core engines.
 */
public final class RunAllTests {

    public static void main(String[] args) {
        PinyinEngineTest.main(args);
        HomeSlotStoreTest.main(args);
        NotificationSummaryTest.main(args);
        QuickCalcEngineTest.main(args);
        AnyconCategoryTest.main(args);
        System.out.println("RunAllTests: ALL 5 SUITES PASSED");
    }
}

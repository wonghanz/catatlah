package catatlah.test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Minimal test runner: every public no-argument method whose name starts with "test" is run on a fresh
 * instance. Exit code 1 if anything fails. Optional argument: a class-name filter.
 */
public final class TestRunner {

    static final List<Class<?>> SUITES = List.of(
            MoneyTest.class,
            JsonTest.class,
            EventLogTest.class,
            LedgerTest.class,
            DecisionTest.class,
            SplitBillTest.class,
            ReceivablesTest.class,
            ReceiptTest.class,
            FirstInkTest.class,
            AgentPartsTest.class,
            AgentTest.class,
            ShareTest.class,
            HttpApiTest.class,
            WebAssetsTest.class);

    public static void main(String[] args) {
        String filter = args.length > 0 ? args[0] : null;
        int passed = 0;
        List<String> failures = new ArrayList<>();
        long start = System.nanoTime();
        for (Class<?> suite : SUITES) {
            if (filter != null && !suite.getSimpleName().contains(filter)) {
                continue;
            }
            Method[] methods = suite.getDeclaredMethods();
            Arrays.sort(methods, Comparator.comparing(Method::getName));
            for (Method m : methods) {
                if (!m.getName().startsWith("test") || m.getParameterCount() != 0) {
                    continue;
                }
                String name = suite.getSimpleName() + "." + m.getName();
                try {
                    Object instance = suite.getDeclaredConstructor().newInstance();
                    m.setAccessible(true);
                    m.invoke(instance);
                    passed++;
                    System.out.println("  ok   " + name);
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    failures.add(name + ": " + describe(cause));
                    System.out.println("  FAIL " + name + ": " + describe(cause));
                } catch (ReflectiveOperationException e) {
                    failures.add(name + ": " + describe(e));
                    System.out.println("  FAIL " + name + ": " + describe(e));
                }
            }
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        System.out.println();
        System.out.println(passed + " passed, " + failures.size() + " failed (" + ms + " ms)");
        if (!failures.isEmpty()) {
            System.out.println("Failures:");
            failures.forEach(f -> System.out.println("  - " + f));
            System.exit(1);
        }
    }

    private static String describe(Throwable t) {
        StackTraceElement where = null;
        for (StackTraceElement el : t.getStackTrace()) {
            if (el.getClassName().startsWith("catatlah.test.") && !el.getClassName().endsWith("Check")) {
                where = el;
                break;
            }
        }
        return t.getClass().getSimpleName() + ": " + t.getMessage()
                + (where == null ? "" : " (" + where.getFileName() + ":" + where.getLineNumber() + ")");
    }
}

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

/**
 * The standalone judging harness baked into the sandbox image (brief P4,
 * decision D5; ADR-010 §3). Dependency-light (Jackson 3 only) and
 * deterministic.
 *
 * <p>
 * User-code contract: the submission must define {@code class Solution} in
 * the default package (the transfer step imposes the filename
 * {@code /work/Solution.java}); the entry method (camelCase of the problem
 * slug, decision D4) must be public and take a no-arg-constructible instance.
 * Parameters are bound BY NAME from each case's {@code input} JSON object —
 * the worker compiles with {@code javac -parameters}, which this harness
 * relies on.
 *
 * <p>
 * Tests file shape (written by the worker via exec stdin):
 * {@code {"entryMethod": "...", "cases": [{"id": "...", "input": {...},
 * "expectedOutput": ...}]}}.
 *
 * <p>
 * Ordering (decision D6): visible cases always run; hidden cases run ONLY
 * when all visible passed. Comparison is semantic deep equality — numbers
 * via {@code BigDecimal.compareTo} (so {@code 1 == 1.0}), arrays
 * element-wise in order, objects key-wise.
 *
 * <p>
 * Containment (gate AC3): visible rows are {@code {id, passed, actualOutput}};
 * hidden cases contribute ONLY to the {@code hiddenAllPassed} boolean — no
 * hidden id, input, expected value, or count ever reaches stdout/stderr or
 * {@code /work/result.json}. A hidden-case exception is reported with a
 * fixed generic stderr line.
 *
 * <p>
 * Exit codes: 0 = judging completed (pass/fail lives in the aggregate JSON —
 * the worker maps a failed case to WRONG_ANSWER, not to a non-zero exit);
 * 2 = the harness itself failed or a case threw (worker maps to
 * RUNTIME_ERROR); 137 = the kernel OOM-killed the JVM (worker maps to
 * RUNTIME_ERROR "memory limit exceeded").
 */
public final class TestHarness {

    private static final int EXIT_OK = 0;
    private static final int EXIT_HARNESS_FAILURE = 2;

    private TestHarness() {
    }

    /** One parsed tests file. */
    private record TestsFile(String entryMethod, List<TestCase> cases) {
    }

    /** One parsed test case ({@code input}/{@code expectedOutput} kept as trees). */
    private record TestCase(String id, JsonNode input, JsonNode expectedOutput) {
    }

    /** One case outcome; {@code actual} is null when the case threw. */
    private record CaseOutcome(boolean passed, JsonNode actual, boolean threw) {
    }

    public static void main(String[] args) {
        ObjectMapper mapper = JsonMapper.builder().build();
        try {
            if (args.length < 1 || args.length > 2) {
                harnessFailure("usage: TestHarness <tests-visible.json> [tests-hidden.json]");
            }
            TestsFile visible = readTestsFile(mapper, Path.of(args[0]));
            TestsFile hidden = args.length == 2 ? readTestsFile(mapper, Path.of(args[1])) : null;

            Class<?> solutionClass = Class.forName("Solution");
            Object instance = solutionClass.getDeclaredConstructor().newInstance();

            List<Map<String, Object>> visibleRows = new ArrayList<>();
            int visiblePassed = 0;
            boolean threw = false;
            for (TestCase testCase : visible.cases) {
                Method method = findEntryMethod(solutionClass, visible.entryMethod(), testCase.input.size());
                CaseOutcome outcome = runCase(mapper, method, instance, testCase);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", testCase.id());
                row.put("passed", outcome.passed());
                row.put("actualOutput", outcome.actual());
                visibleRows.add(row);
                if (outcome.passed()) {
                    visiblePassed++;
                }
                if (outcome.threw()) {
                    threw = true;
                    // Visible ids are safe to name (they are the user's own
                    // case ids); the exception CLASS only — never values.
                    System.err.println("Test case " + testCase.id() + " threw an exception");
                }
            }

            // D6 ordering: hidden cases run only when ALL visible passed.
            boolean hiddenAllPassed = true;
            if (hidden != null && visiblePassed == visible.cases().size()) {
                for (TestCase testCase : hidden.cases) {
                    Method method = findEntryMethod(solutionClass, hidden.entryMethod(), testCase.input.size());
                    CaseOutcome outcome = runCase(mapper, method, instance, testCase);
                    if (!outcome.passed()) {
                        hiddenAllPassed = false;
                    }
                    if (outcome.threw()) {
                        threw = true;
                        // Containment: fixed generic line — no hidden id, no
                        // values, no counts (AC3).
                        System.err.println("A hidden test case threw an exception");
                    }
                }
            }

            String json = mapper.writeValueAsString(aggregate(visiblePassed, visible.cases().size(),
                    hiddenAllPassed, visibleRows));
            try {
                Files.writeString(Path.of("/work/result.json"), json);
            } catch (Exception ignored) {
                // /work/result.json is a convenience copy; stdout is the
                // source of truth the worker parses.
            }
            System.out.println(json);
            System.out.flush();
            System.exit(threw ? EXIT_HARNESS_FAILURE : EXIT_OK);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            System.err.println(ex.getClass().getSimpleName() + ": " + String.valueOf(ex.getMessage()));
            System.exit(EXIT_HARNESS_FAILURE);
        }
    }

    private static Map<String, Object> aggregate(int visiblePassed, int visibleTotal, boolean hiddenAllPassed,
            List<Map<String, Object>> visibleRows) {
        Map<String, Object> aggregate = new LinkedHashMap<>();
        aggregate.put("visiblePassed", visiblePassed);
        aggregate.put("visibleTotal", visibleTotal);
        aggregate.put("hiddenAllPassed", hiddenAllPassed);
        aggregate.put("compileOk", true);
        aggregate.put("visible", visibleRows);
        return aggregate;
    }

    private static TestsFile readTestsFile(ObjectMapper mapper, Path path) {
        JsonNode root;
        try {
            root = mapper.readTree(path);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("cannot parse tests file " + path, ex);
        }
        JsonNode entryMethodNode = root.path("entryMethod");
        if (!entryMethodNode.isString() || entryMethodNode.asString().isBlank()) {
            throw new IllegalArgumentException("tests file " + path + " has no entryMethod");
        }
        JsonNode casesNode = root.path("cases");
        if (!casesNode.isArray()) {
            throw new IllegalArgumentException("tests file " + path + " has no cases array");
        }
        List<TestCase> cases = new ArrayList<>();
        for (int i = 0; i < casesNode.size(); i++) {
            JsonNode entry = casesNode.get(i);
            JsonNode idNode = entry.path("id");
            if (!idNode.isString() || idNode.asString().isBlank()) {
                throw new IllegalArgumentException("tests file " + path + " has a case without an id");
            }
            JsonNode input = entry.path("input");
            if (!input.isObject()) {
                throw new IllegalArgumentException(
                        "case " + idNode.asString() + " in " + path + " has a non-object input");
            }
            JsonNode expected = entry.has("expectedOutput") ? entry.get("expectedOutput") : NullNode.getInstance();
            cases.add(new TestCase(idNode.asString(), input, expected));
        }
        return new TestsFile(entryMethodNode.asString(), cases);
    }

    /**
     * Finds the public entry method. Prefers an exact parameter-count match
     * against the case input's field count (overload safety); falls back to
     * the first public method with the name.
     */
    private static Method findEntryMethod(Class<?> solutionClass, String entryMethod, int parameterCount) {
        Method fallback = null;
        for (Method method : solutionClass.getMethods()) { // public methods only (contract)
            if (!method.getName().equals(entryMethod) || method.isSynthetic()) {
                continue;
            }
            if (method.getParameterCount() == parameterCount) {
                return method;
            }
            if (fallback == null) {
                fallback = method;
            }
        }
        if (fallback == null) {
            throw new IllegalStateException(
                    "entry method '" + entryMethod + "' not found on class Solution");
        }
        return fallback;
    }

    private static CaseOutcome runCase(ObjectMapper mapper, Method method, Object instance, TestCase testCase) {
        try {
            Object[] arguments = bindArguments(mapper, method, testCase.input());
            Object actual = method.invoke(instance, arguments);
            JsonNode actualNode = actual == null ? NullNode.getInstance() : mapper.valueToTree(actual);
            return new CaseOutcome(deepEquals(actualNode, testCase.expectedOutput()), actualNode, false);
        } catch (InvocationTargetException ex) {
            // The user code threw: a case-level failure, reported via the
            // aggregate (and exit 2 by the caller when this case is visible).
            return new CaseOutcome(false, null, true);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            // Harness-side failure (input shape vs signature mismatch, ...).
            return new CaseOutcome(false, null, true);
        }
    }

    /** Binds parameters BY NAME from the case input (requires -parameters). */
    private static Object[] bindArguments(ObjectMapper mapper, Method method, JsonNode input) {
        Parameter[] parameters = method.getParameters();
        Object[] arguments = new Object[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            Parameter parameter = parameters[i];
            String name = parameter.getName();
            JsonNode value = input.path(name);
            if (value.isMissingNode()) {
                throw new IllegalArgumentException("test input is missing parameter '" + name + "'");
            }
            JavaType type = mapper.constructType(parameter.getParameterizedType());
            arguments[i] = mapper.treeToValue(value, type);
        }
        return arguments;
    }

    /**
     * Semantic deep equality (D5): numbers via BigDecimal.compareTo, arrays
     * element-wise in order, objects key-wise; everything else by node
     * equality. Type mismatches (array vs object, number vs string, ...) are
     * false.
     */
    private static boolean deepEquals(JsonNode actual, JsonNode expected) {
        if (actual == null || expected == null) {
            return actual == expected;
        }
        if (actual.isNumber() && expected.isNumber()) {
            return new BigDecimal(actual.asString()).compareTo(new BigDecimal(expected.asString())) == 0;
        }
        if (actual.isArray() && expected.isArray()) {
            if (actual.size() != expected.size()) {
                return false;
            }
            for (int i = 0; i < actual.size(); i++) {
                if (!deepEquals(actual.get(i), expected.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (actual.isObject() && expected.isObject()) {
            if (actual.size() != expected.size()) {
                return false;
            }
            for (String key : actual.propertyNames()) {
                if (!expected.has(key) || !deepEquals(actual.get(key), expected.get(key))) {
                    return false;
                }
            }
            return true;
        }
        return actual.equals(expected);
    }

    private static void harnessFailure(String message) {
        System.err.println(message);
        System.exit(EXIT_HARNESS_FAILURE);
    }
}

-- V4: Two Sum rich content (brief P3, decision D4) — versioned JSON, sections A-I.
-- Problem: Two Sum, id 00000002-0000-4000-8000-00000000002c (slug two-sum, EASY,
-- category Hashmap, position 44 per the V2 catalog seed).
-- Section mapping (columns fixed by V1):
--   explanation           = A  original beginner explanation (short paragraphs) + progressive hints
--   approaches            = C+D brute force AND optimized hashmap, each with Java 25 code + complexity
--   execution_trace       = E  step-by-step trace for nums=[2,7,11,15], target=9
--   complexity_comparison = H  Big-O comparison of both approaches
--   test_cases            = G  visible AND hidden cases (3 visible, 2 hidden; hidden entries are
--                             stripped from every public response by the service — brief P3, decision D3)
--   knowledge_checks      = I  multiple-choice questions with feedback
--   visualization         = B  reference to the array-hashmap primitive (id/name + problem link,
--                             no step data here; the steps live in the visualization service)
-- LICENSE: all prose and code below is ORIGINAL, authored for this platform (brief P3, D4).
-- Only titles/slugs/difficulties are LeetCode facts (already stored by the V2 seed).

INSERT INTO learning.problem_content
    (problem_id, version, status, explanation, approaches, execution_trace,
     complexity_comparison, test_cases, knowledge_checks, visualization)
VALUES (
    '00000002-0000-4000-8000-00000000002c',
    1,
    'PUBLISHED',
    '{
      "paragraphs": [
        "The task: given a list of integers called nums and an integer called target, find two different positions in the list whose values add up to the target, and return those two positions. The same position cannot be used twice, and the data guarantees that exactly one valid pair exists.",
        "The obvious first idea is to try every pair. Walk the list, and for each element compare it with every later element. If two values sum to the target, stop and report their positions. This works and is easy to reason about, but it checks roughly n-squared pairs, which gets slow on long lists.",
        "The faster idea keeps a hashmap of everything seen so far: each value mapped to the position where it was first seen. For the current element, compute the complement, which is target minus the current value, and ask the hashmap whether the complement was already seen. If yes, the pair is complete. If no, record the current value and move on. One pass, one hashmap.",
        "Two details matter. First, check the hashmap before recording the current value, otherwise an element could pair with itself. Second, when the same value appears twice, for example [3, 3] with target 6, the two positions are different even though the values are equal, so storing the first position of each value is safe."
      ],
      "hints": [
        "Start with the brute force idea and get it correct before optimizing: two nested loops over all pairs of positions.",
        "Notice what the brute force repeats: for every element it asks, has the complement been seen before? Asking repeatedly is what costs the time.",
        "A hashmap answers that question in constant time. Keep one hashmap of the values seen so far, mapped to their positions.",
        "For each element, compute complement = target - value. Look it up first, then record the current value. If the lookup hits, you are done."
      ]
    }'::jsonb,
    '[
      {
        "name": "Brute force: all pairs",
        "description": "Compare every element with every later element until a pair sums to the target. Simple and always correct; the price is quadratic time.",
        "language": "java",
        "code": "public int[] twoSum(int[] nums, int target) {\n    for (int i = 0; i < nums.length; i++) {\n        for (int j = i + 1; j < nums.length; j++) {\n            if (nums[i] + nums[j] == target) {\n                return new int[] {i, j};\n            }\n        }\n    }\n    throw new IllegalArgumentException(\"no valid pair exists\");\n}",
        "timeComplexity": "O(n^2)",
        "spaceComplexity": "O(1)",
        "notes": "The inner loop starts at i + 1, so no position is ever paired with itself and no pair is checked twice. The trailing throw is unreachable under the guarantee that exactly one pair exists."
      },
      {
        "name": "One pass with a hashmap",
        "description": "Scan the list once. For each value, look up its complement (target minus the value) in a hashmap of previously seen values; on a hit, report the pair. On a miss, record the current value with its position.",
        "language": "java",
        "code": "import java.util.HashMap;\nimport java.util.Map;\n\npublic int[] twoSum(int[] nums, int target) {\n    Map<Integer, Integer> seen = new HashMap<>();\n    for (int i = 0; i < nums.length; i++) {\n        int complement = target - nums[i];\n        Integer partner = seen.get(complement);\n        if (partner != null) {\n            return new int[] {partner, i};\n        }\n        seen.put(nums[i], i);\n    }\n    throw new IllegalArgumentException(\"no valid pair exists\");\n}",
        "timeComplexity": "O(n)",
        "spaceComplexity": "O(n)",
        "notes": "Checking the hashmap before recording the current value prevents an element from pairing with itself. The hashmap holds at most n entries, which is the space trade-off for linear time."
      }
    ]'::jsonb,
    '{
      "input": {"nums": [2, 7, 11, 15], "target": 9},
      "approach": "One pass with a hashmap",
      "steps": [
        {
          "step": 1,
          "index": 0,
          "value": 2,
          "complement": 7,
          "hashmapState": {},
          "hit": false,
          "explanation": "Scan 2. The complement is 9 - 2 = 7. The hashmap is empty, so the lookup misses. Record 2 at position 0."
        },
        {
          "step": 2,
          "index": 1,
          "value": 7,
          "complement": 2,
          "hashmapState": {"2": 0},
          "hit": true,
          "explanation": "Scan 7. The complement is 9 - 7 = 2, and the hashmap already holds 2 at position 0. The pair is complete: positions [0, 1]."
        }
      ],
      "result": {"indices": [0, 1], "values": [2, 7], "sum": 9}
    }'::jsonb,
    '{
      "bruteForce": {"time": "O(n^2)", "space": "O(1)"},
      "optimized": {"time": "O(n)", "space": "O(n)"},
      "summary": "The brute force checks up to n-squared pairs and uses no extra memory. The hashmap approach scans once and answers each complement lookup in constant time, trading at most n hashmap entries for linear time. For this problem the hashmap version is the one to reach for."
    }'::jsonb,
    '[
      {
        "id": "tc-visible-1",
        "input": {"nums": [2, 7, 11, 15], "target": 9},
        "expectedOutput": [0, 1],
        "explanation": "2 + 7 = 9, and the values sit at positions 0 and 1.",
        "hidden": false
      },
      {
        "id": "tc-visible-2",
        "input": {"nums": [3, 2, 4], "target": 6},
        "expectedOutput": [1, 2],
        "explanation": "2 + 4 = 6 at positions 1 and 2; position 0 takes part in no valid pair.",
        "hidden": false
      },
      {
        "id": "tc-visible-3",
        "input": {"nums": [3, 3], "target": 6},
        "expectedOutput": [0, 1],
        "explanation": "Equal values can still form a pair: the two positions are different even though the values are the same.",
        "hidden": false
      },
      {
        "id": "tc-hidden-1",
        "input": {"nums": [1, 5, 8, 12], "target": 9},
        "expectedOutput": [0, 2],
        "explanation": "The complement 8 appears later in the list; the hashmap lookup finds it at position 2.",
        "hidden": true
      },
      {
        "id": "tc-hidden-2",
        "input": {"nums": [-1, -2, -3, -4, -5], "target": -8},
        "expectedOutput": [2, 4],
        "explanation": "Negative values behave identically: -3 + -5 = -8 at positions 2 and 4.",
        "hidden": true
      }
    ]'::jsonb,
    '[
      {
        "id": "kc-1",
        "question": "Why must the hashmap lookup happen before recording the current value?",
        "options": [
          "So an element cannot be paired with itself",
          "So the hashmap stays sorted",
          "So the loop runs fewer iterations",
          "So duplicate values are removed from the list"
        ],
        "answerIndex": 0,
        "feedback": "Recording first would let an element find its own value as the complement and pair with itself. Lookup first, record second."
      },
      {
        "id": "kc-2",
        "question": "What is the time complexity of the one-pass hashmap approach?",
        "options": ["O(n^2)", "O(n)", "O(log n)", "O(n log n)"],
        "answerIndex": 1,
        "feedback": "One scan of n elements, each doing constant-time hashmap work: O(n) total."
      },
      {
        "id": "kc-3",
        "question": "What does the hashmap approach trade for its linear time?",
        "options": [
          "It needs no extra memory",
          "It gives up correctness on duplicate values",
          "Up to n extra hashmap entries",
          "It must sort the input first"
        ],
        "answerIndex": 2,
        "feedback": "The hashmap holds at most one entry per element, O(n) space, in exchange for O(n) time."
      },
      {
        "id": "kc-4",
        "question": "For nums = [3, 3] with target 6, why is [0, 1] a valid answer?",
        "options": [
          "The same position may be used twice",
          "Two different positions hold equal values",
          "The problem allows reusing elements",
          "The hashmap merges duplicate keys"
        ],
        "answerIndex": 1,
        "feedback": "Positions must be different, but values may be equal. Positions 0 and 1 are distinct, so the pair is valid."
      }
    ]'::jsonb,
    '{
      "primitiveId": "00000000-0000-0000-0000-000000000101",
      "primitiveName": "array-hashmap",
      "problemId": "00000002-0000-4000-8000-00000000002c",
      "stepsEndpoint": "/api/v1/visualizations/00000002-0000-4000-8000-00000000002c/steps"
    }'::jsonb
);
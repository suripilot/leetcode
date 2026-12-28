/**
 * Starter templates per problem slug (P5-u3a deliverable 2). The judging
 * contract (RUNBOOK) requires `class Solution` in the default package with a
 * public method named after the camelCase slug — Two Sum: `twoSum`.
 *
 * S4 hygiene: no TODO/FIXME/XXX markers anywhere — the starter carries a
 * plain instruction comment instead.
 */

const STARTER_TEMPLATES: Record<string, string> = {
  'two-sum': `class Solution {
    public int[] twoSum(int[] nums, int target) {
        // Return the indices of the two numbers that add up to target.
        return new int[] { 0, 0 };
    }
}
`,
}

/** Fallback for a slug without a curated template: an empty Solution class. */
const GENERIC_STARTER = `class Solution {
}
`

export function starterTemplateFor(slug: string): string {
  return STARTER_TEMPLATES[slug] ?? GENERIC_STARTER
}

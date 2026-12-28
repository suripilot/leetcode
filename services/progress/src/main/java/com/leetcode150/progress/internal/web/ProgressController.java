package com.leetcode150.progress.internal.web;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.common.web.CurrentUser;
import com.leetcode150.common.web.CurrentUserPrincipal;
import com.leetcode150.progress.api.ProblemProgressResponse;
import com.leetcode150.progress.api.ProgressSummaryResponse;
import com.leetcode150.progress.internal.Bookmark;
import com.leetcode150.progress.internal.BookmarkRepository;
import com.leetcode150.progress.internal.ProgressStatus;
import com.leetcode150.progress.internal.StreakRepository;
import com.leetcode150.progress.internal.UserProblemState;
import com.leetcode150.progress.internal.UserProblemStateRepository;

/**
 * Progress read API (brief P4b, decision D7): the caller's OWN aggregates and
 * per-problem state. Identities come from the common-web {@code @CurrentUser}
 * principal; every endpoint carries an explicit {@code PROBLEM_VIEW}
 * authority.
 * <p>
 * Owner scoping is built into every query ({@code user_id} is part of the
 * lookup key), so a foreign or unknown {@code problemId} can never surface
 * another user's data. The service does not hold the problem catalog (learning
 * owns it — no cross-DB reads), so an unknown problem id is indistinguishable
 * from a never-attempted one: per decision D7 ("defaults when never attempted:
 * status null/ATTEMPTED per your model — document") the per-problem endpoint
 * answers 200 with {@code status} null and zeroed counters instead of 404.
 * The literal {@code summary} segment always wins over the {@code {problemId}}
 * variable (covered by {@code ProgressApiIntegrationTest}).
 */
@RestController
public class ProgressController {

    private final UserProblemStateRepository stateRepository;

    private final StreakRepository streakRepository;

    private final BookmarkRepository bookmarkRepository;

    public ProgressController(UserProblemStateRepository stateRepository,
            StreakRepository streakRepository,
            BookmarkRepository bookmarkRepository) {
        this.stateRepository = stateRepository;
        this.streakRepository = streakRepository;
        this.bookmarkRepository = bookmarkRepository;
    }

    /**
     * Own aggregates + streak row. A user with no activity gets zeros and a
     * null {@code lastActiveDate} (no streak row yet).
     */
    @GetMapping("/api/v1/progress/summary")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public ProgressSummaryResponse summary(@CurrentUser CurrentUserPrincipal user) {
        long solvedCount = this.stateRepository.countByUserIdAndStatus(user.userId(), ProgressStatus.SOLVED);
        long attemptedCount = this.stateRepository.countByUserId(user.userId());
        return this.streakRepository.findById(user.userId())
                .map(streak -> new ProgressSummaryResponse(solvedCount, attemptedCount,
                        streak.getCurrentStreak(), streak.getLongestStreak(), streak.getLastActiveDate()))
                .orElseGet(() -> new ProgressSummaryResponse(solvedCount, attemptedCount, 0, 0, null));
    }

    /**
     * Own state for one problem. Never attempted → {@code status} null,
     * counters 0, timestamps null (decision D7 default, documented above);
     * {@code bookmarked} reflects the caller's own bookmark row.
     */
    @GetMapping("/api/v1/progress/{problemId}")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public ProblemProgressResponse problemProgress(@CurrentUser CurrentUserPrincipal user,
            @PathVariable("problemId") UUID problemId) {
        boolean bookmarked = this.bookmarkRepository.existsById(new Bookmark.Pk(user.userId(), problemId));
        return this.stateRepository
                .findById(new UserProblemState.Pk(user.userId(), problemId))
                .map(state -> new ProblemProgressResponse(problemId, state.getStatus().name(),
                        state.getAttempts(), state.getAcceptedCount(), state.getSolvedAt(),
                        state.getLastSubmittedAt(), bookmarked))
                .orElseGet(() -> new ProblemProgressResponse(problemId, null, 0, 0, null, null, bookmarked));
    }
}

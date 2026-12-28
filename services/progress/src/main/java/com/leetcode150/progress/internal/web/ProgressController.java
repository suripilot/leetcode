package com.leetcode150.progress.internal.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.common.web.CurrentUser;
import com.leetcode150.common.web.CurrentUserPrincipal;
import com.leetcode150.progress.api.BookmarkResponse;
import com.leetcode150.progress.api.NoteRequest;
import com.leetcode150.progress.api.NoteResponse;
import com.leetcode150.progress.api.ProblemProgressResponse;
import com.leetcode150.progress.api.ProgressSummaryResponse;
import com.leetcode150.progress.internal.Bookmark;
import com.leetcode150.progress.internal.BookmarkRepository;
import com.leetcode150.progress.internal.Note;
import com.leetcode150.progress.internal.NoteNotFoundException;
import com.leetcode150.progress.internal.NoteRepository;
import com.leetcode150.progress.internal.ProgressStatus;
import com.leetcode150.progress.internal.StreakRepository;
import com.leetcode150.progress.internal.UserProblemState;
import com.leetcode150.progress.internal.UserProblemStateRepository;

import jakarta.validation.Valid;

/**
 * Progress API (brief P4b, decision D7): the caller's OWN aggregates,
 * per-problem state, bookmarks and notes. Identities come from the
 * common-web {@code @CurrentUser} principal; every endpoint carries an
 * explicit {@code PROBLEM_VIEW} authority.
 * <p>
 * Owner scoping is built into every query ({@code user_id} is part of the
 * lookup key), so a foreign or unknown {@code problemId} can never surface
 * another user's data. The service does not hold the problem catalog (learning
 * owns it — no cross-DB reads), so an unknown problem id is indistinguishable
 * from a never-attempted one: per decision D7 ("defaults when never attempted:
 * status null/ATTEMPTED per your model — document") the per-problem endpoint
 * answers 200 with {@code status} null and zeroed counters instead of 404.
 * The literal {@code summary}/{@code notes} segments always win over the
 * {@code {problemId}} variable (covered by {@code ProgressApiIntegrationTest}
 * and {@code BookmarkNoteApiIntegrationTest}). Note lookups are owner-scoped:
 * a foreign or unknown {@code noteId} both answer 404
 * ({@link NoteNotFoundException} via {@code ProgressExceptionHandler}).
 */
@RestController
public class ProgressController {

    private final UserProblemStateRepository stateRepository;

    private final StreakRepository streakRepository;

    private final BookmarkRepository bookmarkRepository;

    private final NoteRepository noteRepository;

    public ProgressController(UserProblemStateRepository stateRepository,
            StreakRepository streakRepository,
            BookmarkRepository bookmarkRepository,
            NoteRepository noteRepository) {
        this.stateRepository = stateRepository;
        this.streakRepository = streakRepository;
        this.bookmarkRepository = bookmarkRepository;
        this.noteRepository = noteRepository;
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

    // ---- bookmarks (AC7: idempotent upsert / delete, owner-scoped) ----

    /**
     * Idempotent bookmark upsert (decision D7): a repeated POST is a no-op on
     * the existing row; the response is always {@code {"bookmarked": true}}.
     */
    @PostMapping("/api/v1/progress/{problemId}/bookmark")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    @Transactional
    public BookmarkResponse addBookmark(@CurrentUser CurrentUserPrincipal user,
            @PathVariable("problemId") UUID problemId) {
        this.bookmarkRepository.insertIfAbsent(user.userId(), problemId);
        return new BookmarkResponse(problemId, true);
    }

    /**
     * Idempotent bookmark delete (decision D7 / AC7): 204 whether or not the
     * caller had bookmarked the problem — the delete only ever touches the
     * caller's own row.
     */
    @DeleteMapping("/api/v1/progress/{problemId}/bookmark")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBookmark(@CurrentUser CurrentUserPrincipal user,
            @PathVariable("problemId") UUID problemId) {
        this.bookmarkRepository.deleteOwned(user.userId(), problemId);
    }

    // ---- notes (AC7: CRUD, owner-scoped, body 1-4000) ----

    /** The caller's own notes on one problem, oldest first. */
    @GetMapping("/api/v1/progress/{problemId}/notes")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public List<NoteResponse> listNotes(@CurrentUser CurrentUserPrincipal user,
            @PathVariable("problemId") UUID problemId) {
        return this.noteRepository.findByUserIdAndProblemIdOrderByCreatedAtAscIdAsc(user.userId(), problemId)
                .stream()
                .map(ProgressController::toResponse)
                .toList();
    }

    /**
     * Create a note. Body validation (1-4000, decision D7) is enforced by
     * {@link NoteRequest} + {@code ProgressExceptionHandler} (400 on violation,
     * mirroring the DB CHECK on {@code progress.note}).
     */
    @PostMapping("/api/v1/progress/{problemId}/notes")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    @ResponseStatus(HttpStatus.CREATED)
    public NoteResponse createNote(@CurrentUser CurrentUserPrincipal user,
            @PathVariable("problemId") UUID problemId,
            @Valid @RequestBody NoteRequest request) {
        Instant now = Instant.now();
        Note note = this.noteRepository.saveAndFlush(new Note(UUID.randomUUID(), user.userId(), problemId,
                request.body(), now));
        return toResponse(note);
    }

    /**
     * Update a note's body. Foreign or unknown ids both answer 404 (owner
     * scoping never distinguishes the two — decision D7).
     */
    @PutMapping("/api/v1/progress/notes/{noteId}")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    public NoteResponse updateNote(@CurrentUser CurrentUserPrincipal user,
            @PathVariable("noteId") UUID noteId,
            @Valid @RequestBody NoteRequest request) {
        Note note = this.noteRepository.findByIdAndUserId(noteId, user.userId())
                .orElseThrow(() -> new NoteNotFoundException(noteId));
        note.setBody(request.body());
        note.setUpdatedAt(Instant.now());
        return toResponse(this.noteRepository.saveAndFlush(note));
    }

    /** Delete a note. Foreign or unknown ids both answer 404. */
    @DeleteMapping("/api/v1/progress/notes/{noteId}")
    @PreAuthorize("hasAuthority('PROBLEM_VIEW')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNote(@CurrentUser CurrentUserPrincipal user,
            @PathVariable("noteId") UUID noteId) {
        Note note = this.noteRepository.findByIdAndUserId(noteId, user.userId())
                .orElseThrow(() -> new NoteNotFoundException(noteId));
        this.noteRepository.delete(note);
    }

    private static NoteResponse toResponse(Note note) {
        return new NoteResponse(note.getId(), note.getProblemId(), note.getBody(),
                note.getCreatedAt(), note.getUpdatedAt());
    }
}

package com.leetcode150.progress.internal;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.leetcode150.common.events.SubmissionCompletedEvent;

/**
 * Applies one {@code submission.completed} event to the progress read model
 * (brief P4b, decision D7 / ADR-010 §7) in ONE transaction:
 * <ol>
 * <li>dedupe: {@code INSERT INTO progress.consumer_dedup (event_id) ... ON
 * CONFLICT (event_id) DO NOTHING} — no row inserted means the event was
 * already applied and the method returns {@code false} without touching
 * state;</li>
 * <li>state upsert on every event: {@code attempts += 1}, status
 * ATTEMPTED→SOLVED (sticky), and on {@code verdict == "ACCEPTED"}:
 * {@code accepted_count += 1}, first solve sets {@code solved_at};</li>
 * <li>streak (ACCEPTED only): per {@code leetcode150.progress.streak-timezone}
 * via {@link StreakCalculator}; the row is locked {@code FOR UPDATE} so
 * concurrent accepts for the same user serialize.</li>
 * </ol>
 * {@code topic_mastery} stays untouched (dormant by decision D7).
 * <p>
 * Like the outbox relay, this unit of work owns its transaction: it is pure
 * JDBC on a dedicated {@link DataSourceTransactionManager} so the dedupe row
 * and every state/streak write commit or roll back together on one
 * connection. A failure propagates to the listener container, which retries
 * and redelivers (at-least-once; dedupe makes replay safe).
 */
@Service
public class SubmissionEventApplier {

    private static final Logger log = LoggerFactory.getLogger(SubmissionEventApplier.class);

    static final String ACCEPTED_VERDICT = "ACCEPTED";

    static final String INSERT_DEDUP_SQL = """
            INSERT INTO progress.consumer_dedup (event_id)
            VALUES (?)
            ON CONFLICT (event_id) DO NOTHING
            """;

    static final String UPSERT_STATE_SQL = """
            INSERT INTO progress.user_problem_state
                (user_id, problem_id, status, attempts, accepted_count, last_submitted_at, solved_at, updated_at)
            VALUES (?, ?, ?, 1, ?, ?, ?, now())
            ON CONFLICT (user_id, problem_id) DO UPDATE SET
                attempts = progress.user_problem_state.attempts + 1,
                accepted_count = progress.user_problem_state.accepted_count + EXCLUDED.accepted_count,
                status = CASE
                    WHEN progress.user_problem_state.status = 'SOLVED' THEN 'SOLVED'
                    ELSE EXCLUDED.status
                END,
                solved_at = COALESCE(progress.user_problem_state.solved_at, EXCLUDED.solved_at),
                last_submitted_at = EXCLUDED.last_submitted_at,
                updated_at = now()
            """;

    static final String ENSURE_STREAK_SQL = """
            INSERT INTO progress.streak (user_id, current_streak, longest_streak, last_active_date, updated_at)
            VALUES (?, 0, 0, NULL, now())
            ON CONFLICT (user_id) DO NOTHING
            """;

    static final String SELECT_STREAK_FOR_UPDATE_SQL = """
            SELECT current_streak, longest_streak, last_active_date
            FROM progress.streak
            WHERE user_id = ?
            FOR UPDATE
            """;

    static final String UPDATE_STREAK_SQL = """
            UPDATE progress.streak
            SET current_streak = ?, longest_streak = ?, last_active_date = ?, updated_at = now()
            WHERE user_id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    private final TransactionTemplate transactionTemplate;

    private final ProgressProperties properties;

    public SubmissionEventApplier(DataSource dataSource, ProgressProperties properties) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.transactionTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        this.properties = properties;
    }

    /**
     * @return {@code true} when the event was applied, {@code false} when its
     * {@code eventId} had already been processed (duplicate delivery)
     */
    public boolean apply(SubmissionCompletedEvent event) {
        Boolean applied = this.transactionTemplate.execute(status -> applyInTransaction(event));
        return Boolean.TRUE.equals(applied);
    }

    private boolean applyInTransaction(SubmissionCompletedEvent event) {
        int dedupInserted = this.jdbcTemplate.update(INSERT_DEDUP_SQL, event.eventId());
        if (dedupInserted == 0) {
            return false;
        }
        boolean accepted = ACCEPTED_VERDICT.equals(event.verdict());
        Timestamp occurredAt = Timestamp.from(event.occurredAt());
        // java.sql.Timestamp / java.sql.Date: Spring JDBC cannot infer a SQL
        // type for bare java.time values (OutboxRelay precedent).
        this.jdbcTemplate.update(UPSERT_STATE_SQL, event.userId(), event.problemId(),
                accepted ? ProgressStatus.SOLVED.name() : ProgressStatus.ATTEMPTED.name(),
                accepted ? 1 : 0, occurredAt, accepted ? occurredAt : null);
        if (accepted) {
            LocalDate today = event.occurredAt().atZone(this.properties.getStreakTimezone()).toLocalDate();
            applyStreak(event, today);
        }
        log.info("Applied submission.completed eventId={} problemId={} verdict={}",
                event.eventId(), event.problemId(), event.verdict());
        return true;
    }

    private void applyStreak(SubmissionCompletedEvent event, LocalDate today) {
        // Ensure-then-lock: concurrent first-time accepts for one user cannot
        // collide on the PK insert, and the FOR UPDATE read serializes the
        // read-modify-write of the streak row.
        this.jdbcTemplate.update(ENSURE_STREAK_SQL, event.userId());
        StreakSnapshot snapshot = this.jdbcTemplate.queryForObject(SELECT_STREAK_FOR_UPDATE_SQL,
                (rs, rowNum) -> new StreakSnapshot(
                        rs.getInt("current_streak"),
                        rs.getInt("longest_streak"),
                        rs.getObject("last_active_date", LocalDate.class)),
                event.userId());
        if (snapshot == null) {
            throw new IllegalStateException("streak row missing for user " + event.userId());
        }
        StreakUpdate update = StreakCalculator.apply(today, snapshot.lastActiveDate(),
                snapshot.currentStreak(), snapshot.longestStreak());
        if (today.equals(snapshot.lastActiveDate())) {
            // Same-day solve: no-op on the streak (decision D7).
            return;
        }
        this.jdbcTemplate.update(UPDATE_STREAK_SQL, update.currentStreak(), update.longestStreak(),
                Date.valueOf(update.lastActiveDate()), event.userId());
    }

    record StreakSnapshot(int currentStreak, int longestStreak, LocalDate lastActiveDate) {
    }
}

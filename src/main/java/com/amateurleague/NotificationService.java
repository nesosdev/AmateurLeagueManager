package com.amateurleague;

import static org.springframework.http.HttpStatus.*;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NotificationService {

    public record Notification(String id, @Schema(types = { "string", "null" }) String leagueId, String message, String link, LocalDateTime createdAt, boolean read) {}

    public interface Channel {
        void send(String userId, Notification notification);
    }

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final JdbcTemplate db;
    private final ObjectProvider<Channel> channels;

    public NotificationService(JdbcTemplate db, ObjectProvider<Channel> channels) {
        this.db = db;
        this.channels = channels;
    }

    public void notifyUser(String userId, String leagueId, String message, String link) {
        Notification notification = new Notification(UUID.randomUUID().toString(), leagueId, message, link, LocalDateTime.now(ZoneOffset.UTC), false);
        db.update("INSERT INTO notifications (id, user_id, league_id, message, link, created_at) VALUES (?, ?, ?, ?, ?, ?)", notification.id(), userId, leagueId, message, link, notification.createdAt());
        Runnable send = () -> channels.orderedStream().forEach(channel -> deliver(channel, userId, notification));
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
            new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            }
        );
    }

    private static void deliver(Channel channel, String userId, Notification notification) {
        try {
            channel.send(userId, notification);
        } catch (RuntimeException error) {
            log.warn("Notification channel {} failed for notification {}", channel.getClass().getSimpleName(), notification.id(), error);
        }
    }

    public void notifyTeamManagers(String teamId, String leagueId, String message, String link) {
        db.queryForList("SELECT user_id FROM team_memberships WHERE team_id = ? AND role = 'MANAGER'", String.class, teamId).forEach(userId -> notifyUser(userId, leagueId, message, link));
    }

    public List<Notification> recent(String email) {
        return db.query(
            """
            SELECT n.* FROM notifications n
            JOIN users u ON u.id = n.user_id
            WHERE u.email = ?
            ORDER BY n.created_at DESC, n.id
            LIMIT 20
            """,
            (r, n) -> new Notification(r.getString("id"), r.getString("league_id"), r.getString("message"), r.getString("link"), r.getTimestamp("created_at").toLocalDateTime(), r.getTimestamp("read_at") != null),
            email
        );
    }

    public void markRead(String email, String id) {
        if (db.update("UPDATE notifications SET read_at = COALESCE(read_at, ?) WHERE id = ? AND user_id = (SELECT id FROM users WHERE email = ?)", LocalDateTime.now(ZoneOffset.UTC), id, email) == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Notification not found.");
        }
    }

    public void markAllRead(String email) {
        db.update("UPDATE notifications SET read_at = ? WHERE read_at IS NULL AND user_id = (SELECT id FROM users WHERE email = ?)", LocalDateTime.now(ZoneOffset.UTC), email);
    }
}

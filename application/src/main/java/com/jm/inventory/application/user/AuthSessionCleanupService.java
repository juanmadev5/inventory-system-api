package com.jm.inventory.application.user;

import com.jm.inventory.domain.user.AuthSessionRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps {@code auth_sessions} from growing forever. Purely housekeeping - an expired
 * session is already rejected by {@link AuthenticationService#refresh}, purged or not.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthSessionCleanupService {

    private final AuthSessionRepository authSessionRepository;

    @Scheduled(fixedDelayString = "${app.security.session.cleanup-interval-ms}")
    @Transactional
    public void deleteExpiredSessions() {
        int deletedCount = authSessionRepository.deleteAllExpiredAt(Instant.now());
        if (deletedCount > 0) {
            log.info("Deleted {} expired auth sessions", deletedCount);
        }
    }
}

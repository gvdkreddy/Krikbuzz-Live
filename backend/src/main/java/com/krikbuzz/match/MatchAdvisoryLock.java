package com.krikbuzz.match;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

/**
 * Acquires a PostgreSQL transaction-scoped advisory lock per matchId so ball
 * insertion and prediction lock checks execute strictly serialized across instances.
 */
@Component
public class MatchAdvisoryLock {
    @PersistenceContext
    private EntityManager entityManager;

    public void lockMatch(String matchId) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:matchId))")
                .setParameter("matchId", "krikbuzz:" + matchId)
                .getSingleResult();
    }
}

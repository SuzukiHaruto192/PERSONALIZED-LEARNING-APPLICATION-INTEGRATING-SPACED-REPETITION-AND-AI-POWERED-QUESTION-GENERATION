package backend.dev.PLA.repositories.auth;

import backend.dev.PLA.entities.auth.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    // Khoá dòng token để 2 request refresh cùng lúc với cùng 1 token không cùng xoay được:
    // request sau phải chờ request trước commit rồi mới thấy revoked_at đã được set.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT rt FROM RefreshToken rt
            JOIN FETCH rt.user
            WHERE rt.tokenHash = :tokenHash
            """)
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE RefreshToken rt SET rt.revokedAt = :now
            WHERE rt.familyId = :familyId AND rt.revokedAt IS NULL
            """)
    int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE RefreshToken rt SET rt.revokedAt = :now
            WHERE rt.revokedAt IS NULL AND rt.user.id = :id
            """)
    int revokeFamilyByUserId(@Param("id") Long id, @Param("now") Instant now);

    @Modifying
    @Query("""
       DELETE FROM RefreshToken rt
       WHERE rt.expiresAt < :now
          OR (rt.revokedAt IS NOT NULL AND rt.revokedAt < :revokedBefore)
       """)
    int deleteStale(@Param("now") Instant now, @Param("revokedBefore") Instant revokedBefore);
}

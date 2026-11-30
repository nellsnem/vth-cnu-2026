package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;

public record Match(
        String id,
        String rosterId,
        String mapName,
        MatchResult result,
        int roundMargin,
        String playerId,
        PlayerStats stats,
        int deltaRR,
        String tierStatus) {

    public Match {
        if (id == null || id.isBlank()) {
            throw new MatchDomainException("INVALID_MATCH_ID", "Match id is required");
        }
        if (rosterId == null || rosterId.isBlank()) {
            throw new MatchDomainException("INVALID_ROSTER_ID", "Roster id is required");
        }
        if (mapName == null || mapName.isBlank()) {
            throw new MatchDomainException("INVALID_MAP_NAME", "Map name is required");
        }
        if (playerId == null || playerId.isBlank()) {
            throw new MatchDomainException("INVALID_PLAYER_ID", "Player id is required");
        }
        if (result == null) {
            throw new MatchDomainException("INVALID_RESULT", "Result is required");
        }
        if (stats == null) {
            throw new MatchDomainException("INVALID_STATS", "Stats are required");
        }
    }
}
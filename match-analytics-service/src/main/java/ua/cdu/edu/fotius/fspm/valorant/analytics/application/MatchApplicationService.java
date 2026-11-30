package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

import java.util.List;
import java.util.UUID;

@Singleton
public class MatchApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchApplicationService.class);

    private final MatchRepository matchRepository;
    private final RankCalculatorClient rankClient;
    private final RosterServiceClient rosterClient;

    public record SubmitMatchCommand(String rosterId, String playerId, String mapName,
                                     boolean isWin, int roundMargin,
                                     int kills, int deaths, int assists, int combatScore,
                                     boolean isAfk) {}
    @Inject
    public MatchApplicationService(MatchRepository matchRepository, RankCalculatorClient rankClient, RosterServiceClient rosterClient) {
        this.matchRepository = matchRepository;
        this.rankClient = rankClient;
        this.rosterClient = rosterClient;
    }

    public Match submitMatch(SubmitMatchCommand cmd, String token){
        ensureRosterIsLocked(cmd.rosterId(), token);

        var rank = rankClient.calculateRating(new RankCalculatorClient.RankCalculationRequest(
                cmd.isWin(), cmd.roundMargin(), cmd.kills(),
                cmd.deaths(), cmd.assists(), cmd.combatScore(), cmd.isAfk()
        ));
        log.info("submitMatch - rank calc: deltaRR={}, tierStatus={}", rank.deltaRR(), rank.tierStatus());

        Match match = new Match(
                UUID.randomUUID().toString(),
                cmd.rosterId(),
                cmd.mapName(),
                cmd.isWin() ? MatchResult.WIN : MatchResult.LOSS,
                cmd.roundMargin(),
                cmd.playerId(),
                new PlayerStats(cmd.kills(), cmd.deaths(), cmd.assists(), cmd.combatScore()),
                rank.deltaRR(),
                rank.tierStatus()
        );

        archiveRoster(cmd.rosterId(), token);
        try {
            matchRepository.save(match);
        } catch (Exception e) {
            try {
                rosterClient.unarchiveRoster(cmd.rosterId(), token);
                log.info("submitMatch - compensated: roster {} unarchived", cmd.rosterId());
            } catch (Exception ignored) {
                log.warn("submitMatch - compensation failed for roster {}: {}", cmd.rosterId(), ignored.getMessage());
            }
            throw new MatchDomainException("MATCH_PERSIST_FAILED", "Failed to persist match: " + e.getMessage());
        }

        log.info("submitMatch - match recorded: matchId={}", match.id());
        return match;
    }

    public List<Match> getHistory(String playerId) {
        return matchRepository.findHistoryByPlayer(playerId);
    }
    private void ensureRosterIsLocked(String rosterId, String token) {
        RosterServiceClient.RosterResponse roster;
        try {
            roster = rosterClient.getRoster(rosterId, token);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 404) {
                throw new MatchDomainException("ROSTER_NOT_FOUND", "Roster not found for roster " + rosterId);
            }
            throw new MatchDomainException("ROSTER_CHECK_FAILED",
                    "Could not verify roster status for roster " + rosterId + ": " + e.getMessage());
        } catch (Exception e) {
            throw new MatchDomainException("ROSTER_CHECK_FAILED",
                    "Could not verify roster status for roster " + rosterId + ": " + e.getMessage());
        }
        if ("ARCHIVED".equals(roster.status())) {
            throw new MatchDomainException("ROSTER_ALREADY_SUBMITTED",
                    "Match already submitted for roster " + rosterId);
        }
        if (!"LOCKED".equals(roster.status())) {
            throw new MatchDomainException("ROSTER_NOT_LOCKED",
                    "Roster must be LOCKED before match submission (current status: " + roster.status() + ")");
        }
    }
    private void archiveRoster(String rosterId, String token){
    try{
        rosterClient.archiveRoster(rosterId, token);
    } catch (HttpClientResponseException e) {
        if (e.getStatus().getCode() == 409) {
            throw new MatchDomainException("ROSTER_ALREADY_SUBMITTED",
                    "Match already submitted for roster " + rosterId);
        }
        throw new MatchDomainException("ROSTER_ARCHIVE_FAILED",
                "Failed to archive roster " + rosterId + ": " + e.getMessage());
    } catch (Exception e) {
        throw new MatchDomainException("ROSTER_ARCHIVE_FAILED",
                "Failed to archive roster " + rosterId + ": " + e.getMessage());


    }
    }
}




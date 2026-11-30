package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest;

import java.util.List;
import java.util.Optional;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.*;
import io.micronaut.http.exceptions.HttpStatusException;
import jakarta.inject.Inject;

import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.MatchDomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;

@Controller("/api/v1/matches")
public class MatchController {

    private static final Logger log = LoggerFactory.getLogger(MatchController.class);

    private final MatchApplicationService matchService;

    @Inject
    public MatchController(MatchApplicationService matchService) {
        this.matchService = matchService;
    }

    @Serdeable public record MatchSubmissionRequest(String rosterId, String playerId, String mapName, boolean isWin, int roundMargin, int kills, int deaths, int assists, int combatScore, boolean isAfk) {}
    @Serdeable public record MatchSubmissionResponse(String matchId, int deltaRR, String tierStatus) {}
    @Serdeable public record MatchHistoryItemDto(String matchId, String mapName, String result, int deltaRR, String tierStatus) {}

    @ExecuteOn(TaskExecutors.BLOCKING)
    @Post("/submit")
    public MatchSubmissionResponse submitMatch(@Body MatchSubmissionRequest request,
                                               @Header("Authorization") Optional<String> authHeader) {

        String token = authHeader
                .filter(h -> !h.isBlank() && h.startsWith("Bearer "))
                .orElseThrow(() -> new HttpStatusException(HttpStatus.UNAUTHORIZED, "Missing or invalid Bearer token"));


        var command = new MatchApplicationService.SubmitMatchCommand(
                request.rosterId(), request.playerId(), request.mapName(),
                request.isWin(), request.roundMargin(),
                request.kills(), request.deaths(), request.assists(), request.combatScore(),
                request.isAfk()
        );

        try {
            Match match = matchService.submitMatch(command, token);

            return new MatchSubmissionResponse(match.id(), match.deltaRR(), match.tierStatus());
        } catch (MatchDomainException e) {
            throw new HttpStatusException(toHttpStatus(e.getCode()), e.getMessage());
        }
    }

    @Get("/history/{playerId}")
    public HttpResponse<List<MatchHistoryItemDto>> getMatchHistory(String playerId) {
        log.info("GET /matches/history/{}", playerId);
        List<MatchHistoryItemDto> history = matchService.getHistory(playerId).stream()
                .map(m -> new MatchHistoryItemDto(m.id(), m.mapName(), m.result().name(), m.deltaRR(), m.tierStatus()))
                .toList();

        log.info("GET /matches/history/{} - {} matches found", playerId, history.size());
        return HttpResponse.ok(history);
    }
    private HttpStatus toHttpStatus(String code) {
        return switch (code) {
            case "ROSTER_ALREADY_SUBMITTED" -> HttpStatus.CONFLICT;
            case "MATCH_PERSIST_FAILED" -> HttpStatus.INTERNAL_SERVER_ERROR;
            default -> HttpStatus.BAD_REQUEST;
        };
    }
}
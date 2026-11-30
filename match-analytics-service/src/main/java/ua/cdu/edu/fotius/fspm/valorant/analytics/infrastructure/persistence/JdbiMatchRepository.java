package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdbi.v3.core.Jdbi;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;

import java.util.List;
import java.util.UUID;

@Singleton
public class JdbiMatchRepository implements MatchRepository {

    private final Jdbi jdbi;
    @Inject
    public  JdbiMatchRepository(Jdbi jdbi){this.jdbi = jdbi;}

    @Override
    public void save(Match match) {
        jdbi.useTransaction((handle -> {
            handle.createUpdate("INSERT INTO matches (id, roster_id, map_name, result, round_margin) VALUES (:id, :rid, :map, :res, :margin)")
                    .bind("id", match.id())
                    .bind("rid", match.rosterId())
                    .bind("map", match.mapName())
                    .bind("res", match.result().name())
                    .bind("margin", match.roundMargin())
                    .execute();

            handle.createUpdate("INSERT INTO match_players (id, match_id, player_id, kills, deaths, assists, combat_score, delta_rr, tier_status) " +
                            "VALUES (:id, :mid, :pid, :k, :d, :a, :score, :rr, :tier)")
                    .bind("id", UUID.randomUUID().toString())
                    .bind("mid", match.id())
                    .bind("pid", match.playerId())
                    .bind("k", match.stats().kills())
                    .bind("d", match.stats().deaths())
                    .bind("a", match.stats().assists())
                    .bind("score", match.stats().combatScore())
                    .bind("rr", match.deltaRR())
                    .bind("tier", match.tierStatus())
                    .execute();
        }));

    }

    @Override
    public List<Match> findHistoryByPlayer(String playerId) {
        return jdbi.withHandle(handle ->
                handle.createQuery("SELECT m.id, m.roster_id, m.map_name, m.result, m.round_margin, " +
                                "mp.player_id, mp.kills, mp.deaths, mp.assists, mp.combat_score, " +
                                "mp.delta_rr, mp.tier_status " +
                                "FROM matches m JOIN match_players mp ON m.id = mp.match_id " +
                                "WHERE mp.player_id = :pid ORDER BY m.played_at DESC")
                        .bind("pid", playerId)
                        .map((rs, ctx) -> new Match(
                                rs.getString("id"),
                                rs.getString("roster_id"),
                                rs.getString("map_name"),
                                MatchResult.valueOf(rs.getString("result")),
                                rs.getInt("round_margin"),
                                rs.getString("player_id"),
                                new PlayerStats(
                                        rs.getInt("kills"),
                                        rs.getInt("deaths"),
                                        rs.getInt("assists"),
                                        rs.getInt("combat_score")
                                ),
                                rs.getInt("delta_rr"),
                                rs.getString("tier_status")
                        ))
                        .list()
        );
    }
}

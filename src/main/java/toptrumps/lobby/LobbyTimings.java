package toptrumps.lobby;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param turn      how long a player has to pick before a random pick is made
 * @param reconnect how long a disconnected player has to come back
 * @param reveal    the longest the cards are shown after a round if someone doesn't press continue
 * @param idle      how long a lobby can sit unused outside a game before it is closed
 */
@ConfigurationProperties("toptrumps.timings")
public record LobbyTimings(@DefaultValue("20s") Duration turn,
                           @DefaultValue("35s") Duration reconnect,
                           @DefaultValue("30s") Duration reveal,
                           @DefaultValue("15m") Duration idle) {
}

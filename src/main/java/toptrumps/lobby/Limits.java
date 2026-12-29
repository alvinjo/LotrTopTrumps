package toptrumps.lobby;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Stops one person, or a sudden crowd, from using up the server. People in the same home, school or
 * office usually share an address, so those limits leave room for several players.
 *
 * @param lobbies               open at once on the whole site
 * @param connections           open at once on the whole site
 * @param messagesPerSecond     on average for one connection, with short bursts allowed
 * @param requestsPerMinute     of any kind to the API for one address
 */
@ConfigurationProperties("toptrumps.limits")
public record Limits(@DefaultValue("200") int lobbies,
                     @DefaultValue("1200") int connections,
                     @DefaultValue("40") int connectionsPerAddress,
                     @DefaultValue("10") int messagesPerSecond,
                     @DefaultValue("300") int requestsPerMinute,
                     @DefaultValue("10") int createsPerMinute,
                     @DefaultValue("30") int joinsPerMinute,
                     @DefaultValue("10") int uploadsPerMinute) {
}

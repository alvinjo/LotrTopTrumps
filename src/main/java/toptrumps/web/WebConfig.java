package toptrumps.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import toptrumps.lobby.Limits;
import toptrumps.lobby.LobbyException;

/** Limits how fast one address can use the API, and tells browsers to only trust this site's own files. */
@Configuration
class WebConfig implements WebMvcConfigurer {

    private final Limits limits;
    private final RateLimiter limiter;

    WebConfig(Limits limits, RateLimiter limiter) {
        this.limits = limits;
        this.limiter = limiter;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                response.setHeader("Content-Security-Policy", "default-src 'self'; font-src 'self' data:; "
                        + "img-src 'self' data:; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'");
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setHeader("Referrer-Policy", "no-referrer"); //links contain lobby codes
                return true;
            }
        });
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (handler instanceof HandlerMethod method) {
                    check(ClientAddress.of(request), method.getMethod().getName());
                }
                return true;
            }
        }).addPathPatterns("/api/**").excludePathPatterns("/api/health");
    }

    private void check(String address, String action) {
        boolean allowed = limiter.allow("any " + address, limits.requestsPerMinute()) && switch (action) {
            case "create" -> limiter.allow("create " + address, limits.createsPerMinute());
            case "join" -> limiter.allow("join " + address, limits.joinsPerMinute());
            case "uploadDeck" -> limiter.allow("upload " + address, limits.uploadsPerMinute());
            default -> true;
        };
        if (!allowed) {
            throw new LobbyException(LobbyException.Code.TOO_MANY, "You're doing that too often. Wait a minute and try again");
        }
    }
}

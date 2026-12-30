package io.github.mrmtd.orchestrator.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.time.Clock;

/**
 * Rate limits POST {@code /api/**}, because every call spends OpenAI tokens. Over the limit, the
 * answer is a 429 problem detail with {@code Retry-After}.
 *
 * <p>An interceptor rather than a filter, so a 429 still carries the CORS headers and the browser
 * lets the front end read it.
 */
@Configuration
public class RateLimitConfig implements WebMvcConfigurer {

    private final RequestLimiter limiter;

    public RateLimitConfig(@Value("${orchestrator.rate-limit.per-minute}") int perMinute,
                           @Value("${orchestrator.rate-limit.per-day}") int perDay) {
        this.limiter = new RequestLimiter(perMinute, perDay, Clock.systemUTC());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                    throws IOException {
                return !"POST".equals(request.getMethod()) || allow(request, response);
            }
        }).addPathPatterns("/api/**");
    }

    private boolean allow(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RequestLimiter.Decision decision = limiter.check(clientAddress(request));
        if (decision.allowed()) {
            return true;
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(decision.retryAfterSeconds()));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        // The messages are fixed text without quotes, so they need no JSON escaping.
        response.getWriter().write("""
                {"type":"about:blank","title":"Too Many Requests","status":429,"detail":"%s"}"""
                .formatted(decision.message()));
        return false;
    }

    /**
     * The last X-Forwarded-For entry. CloudFront appends the address it saw, and only CloudFront can
     * reach this app in production, so a caller can fake earlier entries but not this one.
     */
    static String clientAddress(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return request.getRemoteAddr();
        }
        return forwarded.substring(forwarded.lastIndexOf(',') + 1).trim();
    }
}

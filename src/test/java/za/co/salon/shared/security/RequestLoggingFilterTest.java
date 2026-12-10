package za.co.salon.shared.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit-level coverage for request logging: one line per request, WARN on
 * failures, and noise paths (swagger/docs) skipped entirely.
 */
class RequestLoggingFilterTest {

    private final RequestLoggingFilter filter = new RequestLoggingFilter();

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        logger = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    @Test
    void successfulRequestLogsInfoLine() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/sales");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chainSettingStatus(200));

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getFormattedMessage())
                .contains("GET")
                .contains("/api/v1/sales")
                .contains("200")
                .contains("ms");
    }

    @Test
    void serverErrorLogsWarn() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/sales");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chainSettingStatus(500));

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.WARN);
    }

    @Test
    void swaggerPathsAreNotLogged() {
        MockHttpServletRequest swagger = new MockHttpServletRequest("GET", "/swagger-ui/index.html");
        MockHttpServletRequest apiDocs = new MockHttpServletRequest("GET", "/api-docs");

        assertThat(filter.shouldNotFilter(swagger)).isTrue();
        assertThat(filter.shouldNotFilter(apiDocs)).isTrue();
    }

    private FilterChain chainSettingStatus(int status) {
        return (request, response) -> ((HttpServletResponse) response).setStatus(status);
    }
}

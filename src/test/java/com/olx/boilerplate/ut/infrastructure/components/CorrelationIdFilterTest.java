package com.olx.boilerplate.ut.infrastructure.components;

import com.olx.boilerplate.infrastructure.components.CorrelationIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.UUID;
import java.util.stream.Stream;

import static com.olx.boilerplate.infrastructure.components.CorrelationIdFilter.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        MDC.put("unrelated", "preserved");
    }

    @AfterEach
    void tearDown() {
        MDC.remove(MDC_TRACE_ID);
        MDC.remove(MDC_CORRELATION_ID);
        MDC.remove("unrelated");
    }

    @Test
    void preservesIncomingHeadersUnchanged() throws Exception {
        request.addHeader(TRACE_ID_HEADER, " trace-id ");
        request.addHeader(CORRELATION_ID_HEADER, "correlation-id");

        filterRequest();

        assertEquals(" trace-id ", response.getHeader(TRACE_ID_HEADER));
        assertEquals("correlation-id", response.getHeader(CORRELATION_ID_HEADER));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " \t ")
    void generatesOnlyTheMissingOrBlankTraceId(String traceId) throws Exception {
        if (traceId != null) {
            request.addHeader(TRACE_ID_HEADER, traceId);
        }
        request.addHeader(CORRELATION_ID_HEADER, "correlation-id");

        filterRequest();

        assertUuid(response.getHeader(TRACE_ID_HEADER));
        assertEquals("correlation-id", response.getHeader(CORRELATION_ID_HEADER));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " \t ")
    void generatesOnlyTheMissingOrBlankCorrelationId(String correlationId) throws Exception {
        request.addHeader(TRACE_ID_HEADER, "trace-id");
        if (correlationId != null) {
            request.addHeader(CORRELATION_ID_HEADER, correlationId);
        }

        filterRequest();

        assertEquals("trace-id", response.getHeader(TRACE_ID_HEADER));
        assertUuid(response.getHeader(CORRELATION_ID_HEADER));
    }

    @Test
    void generatesBothIdsWhenNeitherHeaderIsSupplied() throws Exception {
        filterRequest();

        assertUuid(response.getHeader(TRACE_ID_HEADER));
        assertUuid(response.getHeader(CORRELATION_ID_HEADER));
    }

    @ParameterizedTest
    @MethodSource("chainFailures")
    void cleansUpMdcAndPropagatesChainFailure(Exception failure) throws Exception {
        FilterChain chain = mock(FilterChain.class);
        doAnswer(invocation -> {
            assertContextMatchesResponse();
            throw failure;
        }).when(chain).doFilter(request, response);

        Exception thrown = assertThrows(failure.getClass(), () -> filter.doFilter(request, response, chain));

        assertSame(failure, thrown);
        assertContextCleanedUp();
    }

    static Stream<Exception> chainFailures() {
        return Stream.of(new ServletException("chain failed"), new IOException("chain failed"),
                         new IllegalStateException("chain failed"));
    }

    private void filterRequest() throws ServletException, IOException {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, (req, res) -> {
            assertContextMatchesResponse();
            chain.doFilter(req, res);
        });
        assertSame(request, chain.getRequest());
        assertContextCleanedUp();
    }

    private void assertContextMatchesResponse() {
        assertNotNull(response.getHeader(TRACE_ID_HEADER));
        assertNotNull(response.getHeader(CORRELATION_ID_HEADER));
        assertEquals(response.getHeader(TRACE_ID_HEADER), MDC.get(MDC_TRACE_ID));
        assertEquals(response.getHeader(CORRELATION_ID_HEADER), MDC.get(MDC_CORRELATION_ID));
    }

    private void assertContextCleanedUp() {
        assertNull(MDC.get(MDC_TRACE_ID));
        assertNull(MDC.get(MDC_CORRELATION_ID));
        assertEquals("preserved", MDC.get("unrelated"));
    }

    private void assertUuid(String value) {
        assertNotNull(value);
        assertEquals(value, UUID.fromString(value).toString());
    }
}

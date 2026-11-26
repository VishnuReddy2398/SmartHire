package com.smarthire.auth.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    @DisplayName("Should generate new X-Correlation-ID and bind to MDC if header is missing")
    void testGenerateCorrelationIdWhenMissing() throws ServletException, IOException {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).thenReturn(null);

        doAnswer(invocation -> {
            assertNotNull(MDC.get(CorrelationIdFilter.MDC_KEY));
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilter(request, response, chain);

        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY), "MDC key should be cleared in finally block");
        verify(response, times(1)).setHeader(eq(CorrelationIdFilter.CORRELATION_ID_HEADER), anyString());
    }

    @Test
    @DisplayName("Should preserve existing X-Correlation-ID if valid")
    void testPreserveExistingCorrelationId() throws ServletException, IOException {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        String existingId = "valid-trace-id-12345";
        when(request.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).thenReturn(existingId);

        doAnswer(invocation -> {
            assertEquals(existingId, MDC.get(CorrelationIdFilter.MDC_KEY));
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilter(request, response, chain);

        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
        verify(response, times(1)).setHeader(CorrelationIdFilter.CORRELATION_ID_HEADER, existingId);
    }

    @Test
    @DisplayName("CR-013: Replace CRLF/malicious X-Correlation-ID header with fresh UUID")
    void testRejectCrlfCorrelationId() throws ServletException, IOException {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).thenReturn("bad-id\r\nX-Injected: true");
        org.mockito.ArgumentCaptor<String> idCaptor = org.mockito.ArgumentCaptor.forClass(String.class);

        filter.doFilter(request, response, chain);

        verify(response).setHeader(eq(CorrelationIdFilter.CORRELATION_ID_HEADER), idCaptor.capture());
        assertFalse(idCaptor.getValue().contains("\r"));
        assertFalse(idCaptor.getValue().contains("bad-id"));
    }
}

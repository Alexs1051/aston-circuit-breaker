package org.aston.learning.stage2.controller;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/circuit-breaker")
public class CircuitBreakerController {

    private static final Logger logger = LoggerFactory.getLogger(CircuitBreakerController.class);

    @Autowired
    private RestTemplate restTemplate;

    @Value("${app.services.user-service.base-url:http://user-service:8080}")
    private String userServiceUrl;

    @Value("${app.services.notification-service.base-url:http://notification-service:8081}")
    private String notificationServiceUrl;

    @RequestMapping(value = "/user-service/**", method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE})
    @CircuitBreaker(name = "userService", fallbackMethod = "userServiceFallback")
    @Retry(name = "userService")
    public ResponseEntity<?> routeToUserService(HttpServletRequest request) {

        String originalPath = (String) request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
        String endpoint = extractEndpoint(originalPath, "/circuit-breaker/user-service/");

        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        logger.info("Routing {} to User Service: {}", method, endpoint);

        String url = userServiceUrl + "/" + endpoint;

        String queryString = request.getQueryString();
        if (queryString != null && !queryString.isEmpty()) {
            url += "?" + queryString;
        }

        logger.info("Calling User Service URL: {} with method: {}", url, method);

        HttpHeaders httpHeaders = new HttpHeaders();
        Collections.list(request.getHeaderNames())
                .forEach(headerName -> httpHeaders.add(headerName, request.getHeader(headerName)));

        String body = getRequestBody(request);

        HttpEntity<String> entity = new HttpEntity<>(body, httpHeaders);

        try {
            ResponseEntity<String> response = restTemplate.exchange(url, method, entity, String.class);
            logger.info("User Service response: {}", response.getStatusCode());
            return response;
        } catch (Exception e) {
            logger.error("Error calling User Service: {}", e.getMessage());
            throw e;
        }
    }

    @RequestMapping(value = "/notification-service/**", method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE})
    @CircuitBreaker(name = "notificationService", fallbackMethod = "notificationServiceFallback")
    @Retry(name = "notificationService")
    public ResponseEntity<?> routeToNotificationService(HttpServletRequest request) {

        String originalPath = (String) request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
        String endpoint = extractEndpoint(originalPath, "/circuit-breaker/notification-service/");

        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        logger.info("Routing {} to Notification Service: {}", method, endpoint);

        String baseUrl = notificationServiceUrl.replace("/api", "");
        String url;

        if (endpoint.equals("health") || endpoint.equals("actuator/health")) {
            url = baseUrl + "/actuator/health";
        } else if (endpoint.startsWith("actuator/")) {
            url = baseUrl + "/" + endpoint;
        } else if (endpoint.startsWith("api/notifications/")) {
            url = baseUrl + "/" + endpoint;
        } else if (endpoint.startsWith("api/")) {
            String subPath = endpoint.substring(4); // убираем "api/"
            url = baseUrl + "/api/notifications/" + subPath;
        } else {
            url = baseUrl + "/api/notifications/" + endpoint;
        }

        String queryString = request.getQueryString();
        if (queryString != null && !queryString.isEmpty()) {
            url += "?" + queryString;
        }

        logger.info("Calling Notification Service URL: {} with method: {}", url, method);

        HttpHeaders httpHeaders = new HttpHeaders();
        Collections.list(request.getHeaderNames())
                .forEach(headerName -> httpHeaders.add(headerName, request.getHeader(headerName)));

        String body = getRequestBody(request);
        HttpEntity<String> entity = new HttpEntity<>(body, httpHeaders);

        try {
            ResponseEntity<String> response = restTemplate.exchange(url, method, entity, String.class);
            logger.info("Notification Service response: {}", response.getStatusCode());
            return response;
        } catch (Exception e) {
            logger.error("Error calling Notification Service: {}", e.getMessage());
            throw e;
        }
    }

    private String extractEndpoint(String fullPath, String prefix) {
        return fullPath.substring(prefix.length());
    }

    private String getRequestBody(HttpServletRequest request) {
        try {
            return request.getReader().lines().collect(Collectors.joining(System.lineSeparator()));
        } catch (IOException e) {
            return null;
        }
    }

    // Fallback methods
    public ResponseEntity<Map<String, Object>> userServiceFallback(HttpServletRequest request, Exception ex) {
        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        logger.warn("User Service fallback triggered for {}: {}", method, ex.getMessage());
        return createFallbackResponse("User Service", ex);
    }

    public ResponseEntity<Map<String, Object>> notificationServiceFallback(HttpServletRequest request, Exception ex) {
        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        logger.warn("Notification Service fallback triggered for {}: {}", method, ex.getMessage());
        return createFallbackResponse("Notification Service", ex);
    }

    private ResponseEntity<Map<String, Object>> createFallbackResponse(String serviceName, Exception ex) {
        Map<String, Object> response = new HashMap<>();
        response.put("status", "SERVICE_UNAVAILABLE");
        response.put("message", serviceName + " is temporarily unavailable");
        response.put("fallback", true);
        response.put("timestamp", System.currentTimeMillis());

        if (ex != null) {
            response.put("error", ex.getClass().getSimpleName());
            response.put("errorMessage", ex.getMessage());
        }

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(response);
    }
}
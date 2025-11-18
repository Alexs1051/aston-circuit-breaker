package org.aston.learning.stage2.controller;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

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

    @GetMapping("/user-service/{endpoint:.+}")
    @CircuitBreaker(name = "userService", fallbackMethod = "userServiceFallback")
    @Retry(name = "userService")
    public ResponseEntity<?> routeToUserService(
            @PathVariable String endpoint,
            @RequestParam Map<String, String> allParams,
            @RequestHeader Map<String, String> headers) {

        logger.info("Routing to User Service: {}", endpoint);

        // Используем Docker имя сервиса
        String baseUrl = userServiceUrl; // Это http://user-service:8080/api
        String url = baseUrl + "/" + endpoint;

        if (!allParams.isEmpty()) {
            url += "?" + buildQueryString(allParams);
        }

        logger.info("Calling User Service URL: {}", url);

        HttpHeaders httpHeaders = new HttpHeaders();
        headers.forEach(httpHeaders::add);

        HttpEntity<String> entity = new HttpEntity<>(httpHeaders);

        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            logger.info("User Service response: {}", response.getStatusCode());
            return response;
        } catch (ResourceAccessException e) {
            logger.error("User Service connection failed: {}", e.getMessage());
            throw e;
        } catch (HttpServerErrorException e) {
            logger.error("User Service returned error: {}", e.getStatusCode());
            throw e;
        } catch (Exception e) {
            logger.error("Unexpected error calling User Service: {}", e.getMessage());
            throw e;
        }
    }

    @GetMapping("/notification-service/{endpoint:.+}")
    @CircuitBreaker(name = "notificationService", fallbackMethod = "notificationServiceFallback")
    @Retry(name = "notificationService")
    public ResponseEntity<?> routeToNotificationService(
            @PathVariable String endpoint,
            @RequestParam Map<String, String> allParams,
            @RequestHeader Map<String, String> headers) {

        logger.info("Routing to Notification Service: {}", endpoint);

        // Для Notification Service путь должен быть /api/notifications/{endpoint}
        String actualEndpoint = "api/notifications/" + endpoint;
        String baseUrl = notificationServiceUrl.replace("/api", ""); // Убираем /api из baseUrl
        String url = baseUrl + "/" + actualEndpoint;

        if (!allParams.isEmpty()) {
            url += "?" + buildQueryString(allParams);
        }

        logger.info("Calling Notification Service URL: {}", url);

        HttpHeaders httpHeaders = new HttpHeaders();
        headers.forEach(httpHeaders::add);

        HttpEntity<String> entity = new HttpEntity<>(httpHeaders);

        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            logger.info("Notification Service response: {}", response.getStatusCode());
            return response;
        } catch (ResourceAccessException e) {
            logger.error("Notification Service connection failed: {}", e.getMessage());
            throw e;
        } catch (HttpServerErrorException e) {
            logger.error("Notification Service returned error: {}", e.getStatusCode());
            throw e;
        } catch (Exception e) {
            logger.error("Unexpected error calling Notification Service: {}", e.getMessage());
            throw e;
        }
    }

    // Fallback methods
    public ResponseEntity<Map<String, Object>> userServiceFallback(
            String endpoint, Map<String, String> params, Map<String, String> headers, Exception ex) {

        logger.warn("User Service fallback triggered for endpoint: {}, error: {}", endpoint, ex.getMessage());
        return createFallbackResponse("User Service", ex);
    }

    public ResponseEntity<Map<String, Object>> notificationServiceFallback(
            String endpoint, Map<String, String> params, Map<String, String> headers, Exception ex) {

        logger.warn("Notification Service fallback triggered for endpoint: {}, error: {}", endpoint, ex.getMessage());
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

    private String buildQueryString(Map<String, String> params) {
        StringBuilder queryString = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (queryString.length() > 0) {
                queryString.append("&");
            }
            queryString.append(entry.getKey()).append("=").append(entry.getValue());
        }
        return queryString.toString();
    }
}
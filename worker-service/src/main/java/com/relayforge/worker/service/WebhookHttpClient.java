package com.relayforge.worker.service;

import com.relayforge.worker.config.HttpClientConfig;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Component
public class WebhookHttpClient {

    private final HttpClient httpClient;

    public WebhookHttpClient(@Qualifier("javaHttpClient") HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    public HttpDeliveryResult post(String targetUrl, String jsonBody, String signature, UUID eventId) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .timeout(HttpClientConfig.READ_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("X-RelayForge-Signature", signature)
                    .header("X-RelayForge-Event-Id", eventId.toString())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();
            if (statusCode >= 200 && statusCode < 300) {
                return new HttpDeliveryResult(statusCode, null);
            }
            return new HttpDeliveryResult(statusCode, "Non-2xx HTTP status: " + statusCode);
        } catch (HttpTimeoutException ex) {
            return new HttpDeliveryResult(null, "Request timed out: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new HttpDeliveryResult(null, "Delivery interrupted: " + ex.getMessage());
        } catch (Exception ex) {
            return new HttpDeliveryResult(null, ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    public record HttpDeliveryResult(Integer statusCode, String error) {
        public boolean isSuccess() {
            return statusCode != null && statusCode >= 200 && statusCode < 300;
        }
    }
}

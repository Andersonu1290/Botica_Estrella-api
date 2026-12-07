package com.boticaestrella.servicio;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailSendException;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

@Service
public class GmailApiEmailSender {

    private static final URI TOKEN_URI = URI.create("https://oauth2.googleapis.com/token");
    private static final URI SEND_URI =
            URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String clientId;
    private final String clientSecret;
    private final String refreshToken;
    private volatile CachedAccessToken cachedAccessToken;

    @Autowired
    public GmailApiEmailSender(
            ObjectMapper objectMapper,
            @Value("${gmail.api.client-id:}") String clientId,
            @Value("${gmail.api.client-secret:}") String clientSecret,
            @Value("${gmail.api.refresh-token:}") String refreshToken
    ) {
        this(
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                clientId,
                clientSecret,
                refreshToken
        );
    }

    GmailApiEmailSender(
            ObjectMapper objectMapper,
            HttpClient httpClient,
            String clientId,
            String clientSecret,
            String refreshToken
    ) {
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.refreshToken = refreshToken;
    }

    public void send(MimeMessage message) {
        validarConfiguracion();

        try {
            ByteArrayOutputStream mimeBytes = new ByteArrayOutputStream();
            message.writeTo(mimeBytes);
            String rawMessage = Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(mimeBytes.toByteArray());
            String requestBody = objectMapper.writeValueAsString(Map.of("raw", rawMessage));

            HttpRequest request = HttpRequest.newBuilder(SEND_URI)
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + obtenerAccessToken())
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw falloHttp("Gmail API", response.statusCode(), obtenerCodigoError(response.body()));
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new MailSendException("Se interrumpió la comunicación HTTPS con Gmail API.", exception);
        } catch (IOException | MessagingException exception) {
            throw new MailSendException(
                    "No se pudo preparar o enviar el correo mediante Gmail API: "
                            + exception.getClass().getSimpleName(),
                    exception
            );
        }
    }

    private synchronized String obtenerAccessToken() throws IOException, InterruptedException {
        if (cachedAccessToken != null
                && cachedAccessToken.expiresAt().isAfter(Instant.now().plusSeconds(30))) {
            return cachedAccessToken.value();
        }

        String form = "client_id=" + codificar(clientId)
                + "&client_secret=" + codificar(clientSecret)
                + "&refresh_token=" + codificar(refreshToken)
                + "&grant_type=refresh_token";
        HttpRequest request = HttpRequest.newBuilder(TOKEN_URI)
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
        );

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw falloHttp("OAuth de Google", response.statusCode(), obtenerCodigoError(response.body()));
        }

        JsonNode tokenResponse = objectMapper.readTree(response.body());
        String accessToken = tokenResponse.path("access_token").asText("");
        if (accessToken.isBlank()) {
            throw new MailSendException("Google OAuth respondió sin un access token válido.");
        }

        long expiresIn = Math.max(1, tokenResponse.path("expires_in").asLong(3600));
        cachedAccessToken = new CachedAccessToken(accessToken, Instant.now().plusSeconds(expiresIn));
        return accessToken;
    }

    private void validarConfiguracion() {
        if (clientId.isBlank() || clientSecret.isBlank() || refreshToken.isBlank()) {
            throw new MailSendException(
                    "Falta configurar GMAIL_API_CLIENT_ID, GMAIL_API_CLIENT_SECRET y GMAIL_API_REFRESH_TOKEN."
            );
        }
    }

    private MailSendException falloHttp(String servicio, int statusCode, String codigoError) {
        return new MailSendException(
                servicio + " rechazó el envío o la autenticación (HTTP "
                        + statusCode + ", " + codigoError + ")."
        );
    }

    private String obtenerCodigoError(String responseBody) {
        try {
            JsonNode error = objectMapper.readTree(responseBody).path("error");
            if (error.isTextual()) {
                return error.asText();
            }
            return error.path("status").asText("error_desconocido");
        } catch (JsonProcessingException exception) {
            return "respuesta_no_interpretable";
        }
    }

    private String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }

    private record CachedAccessToken(String value, Instant expiresAt) {
    }
}

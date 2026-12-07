package com.boticaestrella.servicio;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mail.MailSendException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GmailApiEmailSenderTest {

    @Test
    @SuppressWarnings("unchecked")
    void send_renuevaTokenYEnviaMensajePorGmailApi() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> respuestaToken = (HttpResponse<String>) mock(HttpResponse.class);
        HttpResponse<String> respuestaEnvio = (HttpResponse<String>) mock(HttpResponse.class);
        when(respuestaToken.statusCode()).thenReturn(200);
        when(respuestaToken.body()).thenReturn(
                "{\"access_token\":\"access-token\",\"expires_in\":3600}");
        when(respuestaEnvio.statusCode()).thenReturn(200);
        when(respuestaEnvio.body()).thenReturn("{\"id\":\"message-id\"}");
        when(httpClient.<String>send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(respuestaToken, respuestaEnvio);

        GmailApiEmailSender sender = new GmailApiEmailSender(
                new ObjectMapper(), httpClient, "client-id", "client-secret", "refresh-token");
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        message.setFrom("alertas@example.com");
        message.setRecipients(jakarta.mail.Message.RecipientType.TO, "paciente@example.com");
        message.setSubject("SmartCare");
        message.setText("Aviso de tratamiento");

        sender.send(message);

        var requests = org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(2))
                .<String>send(requests.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals(
                URI.create("https://oauth2.googleapis.com/token"),
                requests.getAllValues().get(0).uri());
        assertEquals(
                URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send"),
                requests.getAllValues().get(1).uri());
        assertEquals(
                "Bearer access-token",
                requests.getAllValues().get(1).headers()
                        .firstValue("Authorization").orElseThrow());
    }

    @Test
    void send_rechazaConfiguracionOAuthIncompletaSinHacerSolicitudes() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        GmailApiEmailSender sender = new GmailApiEmailSender(
                new ObjectMapper(), httpClient, "", "", "");
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));

        MailSendException exception = assertThrows(
                MailSendException.class,
                () -> sender.send(message));

        assertTrue(exception.getMessage().contains("GMAIL_API_CLIENT_ID"));
        verifyNoInteractions(httpClient);
    }

    @Test
    void springPuedeCrearElSenderSinBeanObjectMapper() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                    "gmail-test",
                    Map.of(
                            "gmail.api.client-id", "client-id",
                            "gmail.api.client-secret", "client-secret",
                            "gmail.api.refresh-token", "refresh-token"
                    )
            ));
            context.register(GmailApiEmailSender.class);
            context.refresh();

            Assertions.assertNotNull(context.getBean(GmailApiEmailSender.class));
        }
    }
}

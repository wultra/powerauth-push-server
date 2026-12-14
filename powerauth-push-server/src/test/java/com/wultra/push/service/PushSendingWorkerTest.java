/*
 * Copyright 2024 Wultra s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.wultra.push.service;

import com.eatthepath.pushy.apns.ApnsClient;
import com.eatthepath.pushy.apns.PushNotificationResponse;
import com.eatthepath.pushy.apns.util.SimpleApnsPushNotification;
import com.eatthepath.pushy.apns.util.concurrent.PushNotificationFuture;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.wultra.core.rest.client.base.RestClientException;
import com.wultra.push.configuration.PushServiceConfiguration;
import com.wultra.push.errorhandling.exceptions.FcmMissingTokenException;
import com.wultra.push.model.entity.PushMessageAttributes;
import com.wultra.push.model.entity.PushMessageBody;
import com.wultra.push.model.enumeration.FcmRegistrationType;
import com.wultra.push.model.enumeration.Priority;
import com.wultra.push.service.fcm.FcmClient;
import com.wultra.push.service.fcm.FcmModelConverter;
import com.wultra.push.service.fcm.model.FcmSuccessResponse;
import com.wultra.push.service.hms.HmsClient;
import com.wultra.push.service.hms.HmsSendResponse;
import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;

/**
 * Tests of {@link PushSendingWorker}
 *
 * @author Jan Dusil, jan.dusil@wultra.com
 */
@ExtendWith(MockitoExtension.class)
class PushSendingWorkerTest {

    @Mock
    private FcmClient fcmClient;

    @Mock
    private HmsClient hmsClient;

    @Mock
    private ApnsClient apnsClient;

    @Mock
    private PushNotificationResponse<SimpleApnsPushNotification> apnsResponse;

    @Mock
    private PushSendingCallback callback;

    @Mock
    private PushServiceConfiguration pushServiceConfiguration;

    @Mock
    private FcmModelConverter fcmModelConverter;

    @InjectMocks
    private PushSendingWorker tested;

    @Test
    void testSendMessageToFcmError() throws FcmMissingTokenException {
        final RestClientException simulatedException = new RestClientException("Simulated INVALID_ARGUMENT error");
        when(pushServiceConfiguration.isFcmDataNotificationOnly()).thenReturn(false);
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.AUTO);
        when(fcmModelConverter.convertExceptionToErrorCode(simulatedException)).thenReturn(MessagingErrorCode.INVALID_ARGUMENT);
        when(fcmModelConverter.convertExceptionToErrorName(simulatedException)).thenReturn("INVALID_ARGUMENT");
        doAnswer(invocation -> {
            final Consumer<Throwable> onError = invocation.getArgument(3);
            onError.accept(simulatedException);
            return null;
        }).when(fcmClient).exchange(any(), anyBoolean(), any(), any());

        tested.sendMessageToFcm(fcmClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", callback);
        verify(callback).didFinishSendingMessage(PushSendingCallback.Result.FAILED_DELETE, "INVALID_ARGUMENT");
    }

    @Test
    void testSendMessageToFcmSuccessReportsProviderMessageId() throws FcmMissingTokenException {
        final FcmSuccessResponse response = new FcmSuccessResponse();
        response.setName("projects/p/messages/1");
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.AUTO);
        doAnswer(invocation -> {
            final Consumer<ResponseEntity<FcmSuccessResponse>> onSuccess = invocation.getArgument(2);
            onSuccess.accept(ResponseEntity.ok(response));
            return null;
        }).when(fcmClient).exchange(any(), anyBoolean(), any(), any());

        tested.sendMessageToFcm(fcmClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", callback);

        verify(callback).didFinishSendingMessage(PushSendingCallback.Result.OK, null, "projects/p/messages/1");
    }

    @Test
    void testSendMessageToFcmInvalidResponseFormatReportsProviderMessageId() throws FcmMissingTokenException {
        final FcmSuccessResponse response = new FcmSuccessResponse();
        response.setName("invalid");
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.AUTO);
        doAnswer(invocation -> {
            final Consumer<ResponseEntity<FcmSuccessResponse>> onSuccess = invocation.getArgument(2);
            onSuccess.accept(ResponseEntity.ok(response));
            return null;
        }).when(fcmClient).exchange(any(), anyBoolean(), any(), any());

        tested.sendMessageToFcm(fcmClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", callback);

        verify(callback).didFinishSendingMessage(PushSendingCallback.Result.FAILED, "INVALID_RESPONSE", "invalid");
    }

    @Test
    void testSendMessageToHmsSuccessReportsProviderMessageId() throws Exception {
        when(hmsClient.sendMessage(any(), eq(false))).thenReturn(Mono.just(new HmsSendResponse(HmsClient.SUCCESS_CODE, "Success", "hms-request-1")));

        tested.sendMessageToHms(hmsClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", callback);

        verify(callback).didFinishSendingMessage(PushSendingCallback.Result.OK, null, "hms-request-1");
    }

    @Test
    void testSendMessageToHmsFailureReportsProviderMessageId() throws Exception {
        when(hmsClient.sendMessage(any(), eq(false))).thenReturn(Mono.just(new HmsSendResponse("80300007", "Invalid token", "hms-request-2")));

        tested.sendMessageToHms(hmsClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", callback);

        verify(callback).didFinishSendingMessage(PushSendingCallback.Result.FAILED, "80300007", "hms-request-2");
    }

    @Test
    void testSendMessageToApnsAcceptedReportsProviderMessageId() {
        final UUID apnsId = UUID.randomUUID();
        when(apnsResponse.getApnsId()).thenReturn(apnsId);
        when(apnsResponse.isAccepted()).thenReturn(true);
        mockApnsResponse();

        tested.sendMessageToApns(apnsClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", "topic", callback);

        verify(callback, timeout(2000)).didFinishSendingMessage(PushSendingCallback.Result.OK, null, apnsId.toString());
    }

    @Test
    void testSendMessageToApnsRejectedReportsProviderMessageId() {
        final UUID apnsId = UUID.randomUUID();
        when(apnsResponse.getApnsId()).thenReturn(apnsId);
        when(apnsResponse.isAccepted()).thenReturn(false);
        when(apnsResponse.getRejectionReason()).thenReturn(Optional.of("BadDeviceToken"));
        mockApnsResponse();

        tested.sendMessageToApns(apnsClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", "topic", callback);

        verify(callback, timeout(2000)).didFinishSendingMessage(PushSendingCallback.Result.FAILED_DELETE, "BadDeviceToken", apnsId.toString());
    }

    private void mockApnsResponse() {
        final PushNotificationFuture<SimpleApnsPushNotification, PushNotificationResponse<SimpleApnsPushNotification>> future = new PushNotificationFuture<>(null);
        future.complete(apnsResponse);
        doReturn(future).when(apnsClient).sendNotification(any());
    }

    @ParameterizedTest
    @CsvSource({
            "PERMISSION_DENIED, FAILED",
            "UNAUTHENTICATED, FAILED",
            "INTERNAL, PENDING",
            "UNAVAILABLE, PENDING",
            "RESOURCE_EXHAUSTED, PENDING"
    })
    void testSendMessageToFcmErrorWithoutFcmDetails(final String status, final PushSendingCallback.Result expected) throws FcmMissingTokenException {
        final RestClientException exception = new RestClientException("Simulated " + status + " error");
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.AUTO);
        when(fcmModelConverter.convertExceptionToErrorCode(exception)).thenReturn(MessagingErrorCode.INTERNAL);
        when(fcmModelConverter.convertExceptionToErrorName(exception)).thenReturn(status);
        doAnswer(invocation -> {
            final Consumer<Throwable> onError = invocation.getArgument(3);
            onError.accept(exception);
            return null;
        }).when(fcmClient).exchange(any(), anyBoolean(), any(), any());

        tested.sendMessageToFcm(fcmClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyToken", callback);

        verify(callback).didFinishSendingMessage(expected, status);
    }

    @Test
    void testSendMessageToFcmFidError() throws FcmMissingTokenException {
        final RestClientException simulatedException = new RestClientException("Simulated UNREGISTERED error");
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.FID);
        when(fcmModelConverter.convertExceptionToErrorCode(simulatedException)).thenReturn(MessagingErrorCode.UNREGISTERED);
        when(fcmModelConverter.convertExceptionToErrorName(simulatedException)).thenReturn("UNREGISTERED");
        doAnswer(invocation -> {
            final Consumer<Throwable> onError = invocation.getArgument(3);
            onError.accept(simulatedException);
            return null;
        }).when(fcmClient).exchange(any(), anyBoolean(), any(), any());

        tested.sendMessageToFcm(fcmClient, new PushMessageBody(), new PushMessageAttributes(), Priority.HIGH, "dummyFid", callback);

        verify(fcmClient, times(1)).exchange(any(), anyBoolean(), any(), any());
        verify(callback).didFinishSendingMessage(PushSendingCallback.Result.FAILED_DELETE, "UNREGISTERED");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "dummyToken",
            "fKs8a1Qs-0abcdefghij12:APA91bHun4MxP5egoKMwt2KZFBaFUH-1RYqx",
            "aKs8a1Qs-0abcdefghij12",
            "fKs8a1Qs-0abcdefghij1",
            "fKs8a1Qs-0abcdefghij123",
            "fKs8a1Qs+0abcdefghij12"
    })
    void testSendMessageToFcmAutoRegistrationTokenTarget(final String pushToken) throws Exception {
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.AUTO);

        final JsonNode message = sendAndCaptureMessage(pushToken);

        assertEquals(pushToken, message.path("token").asString());
        assertFalse(message.has("fid"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cKs8a1Qs-0abcdefghij12", "dKs8a1Qs_0abcdefghij12", "eAAAAAAAAAAAAAAAAAAAAA", "fKs8a1Qs-0abcdefghij12"})
    void testSendMessageToFcmAutoFidTarget(final String pushToken) throws Exception {
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.AUTO);

        final JsonNode message = sendAndCaptureMessage(pushToken);

        assertEquals(pushToken, message.path("fid").asString());
        assertFalse(message.has("token"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"dummyToken", "fKs8a1Qs-0abcdefghij12"})
    void testSendMessageToFcmFidTarget(final String pushToken) throws Exception {
        when(fcmClient.getRegistrationType()).thenReturn(FcmRegistrationType.FID);

        final JsonNode message = sendAndCaptureMessage(pushToken);

        assertEquals(pushToken, message.path("fid").asString());
        assertFalse(message.has("token"));
    }

    private JsonNode sendAndCaptureMessage(final String pushToken) throws Exception {
        final PushMessageBody body = new PushMessageBody();
        body.setTitle("title");
        tested.sendMessageToFcm(fcmClient, body, new PushMessageAttributes(), Priority.HIGH, pushToken, callback);

        final ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(fcmClient).exchange(messageCaptor.capture(), eq(false), any(), any());

        final String json = new FcmModelConverter().convertMessageToFlux(messageCaptor.getValue(), false)
                .map(dataBuffer -> dataBuffer.toString(StandardCharsets.UTF_8))
                .collect(Collectors.joining())
                .block();
        final JsonNode message = new ObjectMapper().readTree(json).path("message");
        assertEquals("title", message.path("android").path("notification").path("title").asString());
        return message;
    }
}

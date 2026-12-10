/*
 * Copyright 2026 Wultra s.r.o.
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

import com.github.benmanes.caffeine.cache.LoadingCache;
import com.wultra.push.configuration.PushServiceConfiguration;
import com.wultra.push.model.entity.*;
import com.wultra.push.model.enumeration.MessageErrorSource;
import com.wultra.push.model.enumeration.MessageStatus;
import com.wultra.push.model.enumeration.MobilePlatform;
import com.wultra.push.model.enumeration.Mode;
import com.wultra.push.repository.PushDeviceRepository;
import com.wultra.push.repository.dao.PushMessageDAO;
import com.wultra.push.repository.model.AppCredentialsEntity;
import com.wultra.push.repository.model.Platform;
import com.wultra.push.repository.model.PushDeviceRegistrationEntity;
import com.wultra.push.repository.model.PushMessageEntity;
import com.wultra.push.service.fcm.FcmClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Test for {@link PushMessageSenderService}.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@ExtendWith(MockitoExtension.class)
class PushMessageSenderServiceTest {

    private static final String APP_ID = "app";

    @Mock
    private PushSendingWorker pushSendingWorker;

    @Mock
    private PushDeviceRepository pushDeviceRepository;

    @Mock
    private PushMessageDAO pushMessageDAO;

    @Mock
    private LoadingCache<String, AppRelatedPushClient> appRelatedPushClientCache;

    @Mock
    private PushServiceConfiguration configuration;

    @InjectMocks
    private PushMessageSenderService tested;

    @BeforeEach
    void setUp() {
        final AppCredentialsEntity credentials = new AppCredentialsEntity();
        credentials.setId(1L);
        final AppRelatedPushClient client = new AppRelatedPushClient();
        client.setAppCredentials(credentials);
        client.setFcmClient(mock(FcmClient.class));
        when(appRelatedPushClientCache.get(APP_ID)).thenReturn(client);
    }

    @Test
    void testNoDevice() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(1, result.getMessages().size());
        final PushMessageResult messageResult = result.getMessages().get(0);
        assertEquals("ext-1", messageResult.externalMessageId());
        assertEquals(MessageStatus.FAILED, messageResult.status());
        assertEquals(PushMessageError.builder().source(MessageErrorSource.INTERNAL).code("NO_DEVICE").build(), messageResult.error());
        assertEquals(List.of(), messageResult.devices());
    }

    @Test
    void testSentAndFailed() throws Exception {
        final PushDeviceRegistrationEntity device = device();
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device));
        final int[] call = {0};
        doAnswer(invocation -> {
            final PushSendingCallback callback = invocation.getArgument(5);
            if (call[0]++ == 0) {
                callback.didFinishSendingMessage(PushSendingCallback.Result.OK);
            } else {
                callback.didFinishSendingMessage(PushSendingCallback.Result.FAILED, "INVALID_ARGUMENT");
            }
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1"), message("ext-2")));

        assertEquals(2, result.getMessages().size());
        final PushMessageResult result1 = PushMessageResult.builder()
                .externalMessageId("ext-1")
                .status(MessageStatus.SENT)
                .devices(List.of(sentDevice(MobilePlatform.FCM)))
                .build();
        assertEquals(result1, result.getMessages().get(0));
        final PushMessageResult result2 = PushMessageResult.builder()
                .externalMessageId("ext-2")
                .status(MessageStatus.FAILED)
                .error(PushMessageError.builder()
                        .source(MessageErrorSource.FCM)
                        .code("INVALID_ARGUMENT")
                        .build())
                .devices(List.of(failedDevice(MobilePlatform.FCM, MessageErrorSource.FCM, "INVALID_ARGUMENT")))
                .build();
        assertEquals(result2, result.getMessages().get(1));
        assertEquals(1, result.getFcm().getSent());
        assertEquals(1, result.getFcm().getFailed());
        assertEquals(2, result.getFcm().getTotal());
    }

    @Test
    void testApnsEnvironmentMismatch() throws Exception {
        final PushDeviceRegistrationEntity device = device();
        device.setPlatform(Platform.APNS);
        device.setEnvironment("development");
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device));

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(List.of(PushMessageResult.builder()
                .externalMessageId("ext-1")
                .status(MessageStatus.FAILED)
                .error(PushMessageError.builder().source(MessageErrorSource.INTERNAL).code("APNS_ENVIRONMENT_MISMATCH").build())
                .devices(List.of(failedDevice(MobilePlatform.APNS, MessageErrorSource.INTERNAL, "APNS_ENVIRONMENT_MISMATCH")))
                .build()), result.getMessages());
        assertEquals(1, result.getApns().getFailed());
    }

    @Test
    void testMultipleDevicesOneAccepted() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device(1L), device(2L)));
        final int[] call = {0};
        doAnswer(invocation -> {
            final PushSendingCallback callback = invocation.getArgument(5);
            if (call[0]++ == 0) {
                callback.didFinishSendingMessage(PushSendingCallback.Result.FAILED, "INVALID_ARGUMENT");
            } else {
                callback.didFinishSendingMessage(PushSendingCallback.Result.OK);
            }
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(List.of(PushMessageResult.builder()
                .externalMessageId("ext-1")
                .status(MessageStatus.SENT)
                .devices(List.of(failedDevice(MobilePlatform.FCM, MessageErrorSource.FCM, "INVALID_ARGUMENT"), sentDevice(MobilePlatform.FCM)))
                .build()), result.getMessages());
    }

    @Test
    void testMultipleDevicesAllFailedReportsErrorOfFirstDevice() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device(2L), device(1L)));
        doAnswer(invocation -> {
            final PushSendingCallback callback = invocation.getArgument(5);
            callback.didFinishSendingMessage(PushSendingCallback.Result.FAILED, "ERROR_" + invocation.getArgument(4));
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(List.of(PushMessageResult.builder()
                .externalMessageId("ext-1")
                .status(MessageStatus.FAILED)
                .error(PushMessageError.builder().source(MessageErrorSource.FCM).code("ERROR_token-1").build())
                .devices(List.of(
                        failedDevice(MobilePlatform.FCM, MessageErrorSource.FCM, "ERROR_token-1"),
                        failedDevice(MobilePlatform.FCM, MessageErrorSource.FCM, "ERROR_token-2")))
                .build()), result.getMessages());
    }

    @Test
    void testProviderMessageIdIsReported() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device()));
        doAnswer(invocation -> {
            final PushSendingCallback callback = invocation.getArgument(5);
            callback.didFinishSendingMessage(PushSendingCallback.Result.OK, null, "projects/p/messages/1");
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(List.of(DeviceResult.builder()
                .platform(MobilePlatform.FCM)
                .status(MessageStatus.SENT)
                .providerMessageId("projects/p/messages/1")
                .build()), result.getMessages().get(0).devices());
    }

    @Test
    void testMissingTokenIsInternalError() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device()));
        doAnswer(invocation -> {
            final PushSendingCallback callback = invocation.getArgument(5);
            callback.didFinishSendingMessage(PushSendingCallback.Result.FAILED, "MISSING_TOKEN");
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(PushMessageError.builder().source(MessageErrorSource.INTERNAL).code("MISSING_TOKEN").build(), result.getMessages().get(0).error());
    }

    @Test
    void testResultsKeepRequestOrderWhenCallbacksCompleteOutOfOrder() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device()));
        final List<PushSendingCallback> callbacks = new ArrayList<>();
        doAnswer(invocation -> {
            callbacks.add(invocation.getArgument(5));
            if (callbacks.size() == 2) {
                // complete in reverse order from another thread, the sender is waiting for all callbacks
                new Thread(() -> {
                    callbacks.get(1).didFinishSendingMessage(PushSendingCallback.Result.OK);
                    callbacks.get(0).didFinishSendingMessage(PushSendingCallback.Result.FAILED, "INVALID_ARGUMENT");
                }).start();
            }
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1"), message("ext-2")));

        assertEquals(List.of("ext-1", "ext-2"), result.getMessages().stream().map(PushMessageResult::externalMessageId).toList());
        assertEquals(MessageStatus.FAILED, result.getMessages().get(0).status());
        assertEquals(MessageStatus.SENT, result.getMessages().get(1).status());
    }

    @Test
    void testCountersAreExactWhenCallbacksCompleteConcurrently() throws Exception {
        final int messageCount = 200;
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device()));
        final ExecutorService executor = Executors.newFixedThreadPool(16);
        doAnswer(invocation -> {
            final PushSendingCallback callback = invocation.getArgument(5);
            executor.execute(() -> callback.didFinishSendingMessage(PushSendingCallback.Result.OK));
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());
        final List<PushMessage> messages = IntStream.range(0, messageCount)
                .mapToObj(i -> message("ext-" + i))
                .toList();

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, messages);
        executor.shutdown();

        assertEquals(messageCount, result.getFcm().getSent());
        assertEquals(messageCount, result.getFcm().getTotal());
    }

    @Test
    void testPendingReportedAsFailed() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device()));
        doAnswer(invocation -> {
            final PushSendingCallback callback = invocation.getArgument(5);
            callback.didFinishSendingMessage(PushSendingCallback.Result.PENDING, "QUOTA_EXCEEDED");
            return null;
        }).when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(List.of(PushMessageResult.builder()
                .externalMessageId("ext-1")
                .status(MessageStatus.FAILED)
                .error(PushMessageError.builder().source(MessageErrorSource.FCM).code("QUOTA_EXCEEDED").build())
                .devices(List.of(failedDevice(MobilePlatform.FCM, MessageErrorSource.FCM, "QUOTA_EXCEEDED")))
                .build()), result.getMessages());
        assertEquals(1, result.getFcm().getPending());
    }

    @Test
    void testApnsNotConfigured() throws Exception {
        final PushDeviceRegistrationEntity device = device();
        device.setPlatform(Platform.APNS);
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device));

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(List.of(PushMessageResult.builder()
                .externalMessageId("ext-1")
                .status(MessageStatus.FAILED)
                .error(PushMessageError.builder().source(MessageErrorSource.INTERNAL).code("APNS_NOT_CONFIGURED").build())
                .devices(List.of(failedDevice(MobilePlatform.APNS, MessageErrorSource.INTERNAL, "APNS_NOT_CONFIGURED")))
                .build()), result.getMessages());
    }

    @Test
    void testPreparationFailureDoesNotAbortBatch() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device()));
        doThrow(new NullPointerException("invalid extras"))
                .doAnswer(invocation -> {
                    final PushSendingCallback callback = invocation.getArgument(5);
                    callback.didFinishSendingMessage(PushSendingCallback.Result.OK);
                    return null;
                })
                .when(pushSendingWorker).sendMessageToFcm(any(), any(), any(), any(), anyString(), any());

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1"), message("ext-2")));

        assertEquals(List.of(PushMessageResult.builder()
                        .externalMessageId("ext-1")
                        .status(MessageStatus.FAILED)
                        .error(PushMessageError.builder().source(MessageErrorSource.INTERNAL).code("MESSAGE_PREPARATION_FAILED").build())
                        .devices(List.of(failedDevice(MobilePlatform.FCM, MessageErrorSource.INTERNAL, "MESSAGE_PREPARATION_FAILED")))
                        .build(),
                PushMessageResult.builder()
                        .externalMessageId("ext-2")
                        .status(MessageStatus.SENT)
                        .devices(List.of(sentDevice(MobilePlatform.FCM)))
                        .build()), result.getMessages());
        assertEquals(0, result.getFcm().getFailed());
        assertEquals(1, result.getFcm().getSent());
        assertEquals(1, result.getFcm().getTotal());
    }

    @Test
    void testStoredMessageIsFailedWhenProviderNotConfigured() throws Exception {
        final PushDeviceRegistrationEntity device = device();
        device.setPlatform(Platform.APNS);
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device));
        final PushMessageEntity stored = new PushMessageEntity();
        stored.setStatus(PushMessageEntity.Status.PENDING);
        when(configuration.isMessageStorageEnabled()).thenReturn(true);
        when(pushMessageDAO.storePushMessageObject(any(PushMessage.class), any())).thenReturn(stored);

        tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message("ext-1")));

        assertEquals(PushMessageEntity.Status.FAILED, stored.getStatus());
        verify(pushMessageDAO).save(stored);
    }

    @Test
    void testStoredMessageIsFailedWhenDeviceInactive() throws Exception {
        final PushDeviceRegistrationEntity device = device();
        device.setActive(false);
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device));
        final PushMessageEntity stored = new PushMessageEntity();
        stored.setStatus(PushMessageEntity.Status.PENDING);
        when(configuration.isMessageStorageEnabled()).thenReturn(true);
        when(pushMessageDAO.storePushMessageObject(any(PushMessage.class), any())).thenReturn(stored);
        final PushMessage message = message("ext-1");
        message.getAttributes().setPersonal(true);

        tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message));

        assertEquals(PushMessageEntity.Status.FAILED, stored.getStatus());
        verify(pushMessageDAO).save(stored);
    }

    @Test
    void testPersistenceFailureOfFailedStatusIsNotPropagated() throws Exception {
        final PushDeviceRegistrationEntity inactive = device();
        inactive.setActive(false);
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(inactive));
        when(configuration.isMessageStorageEnabled()).thenReturn(true);
        when(pushMessageDAO.storePushMessageObject(any(PushMessage.class), any())).thenReturn(new PushMessageEntity());
        doThrow(new IllegalStateException("db down")).when(pushMessageDAO).save(any());
        final PushMessage message = message("ext-1");
        message.getAttributes().setPersonal(true);

        final PushMessageSendResult result = (PushMessageSendResult) tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message));

        assertEquals(1, result.getMessages().size());
        assertEquals(PushMessageError.builder().source(MessageErrorSource.INTERNAL).code("DEVICE_INACTIVE").build(), result.getMessages().get(0).error());
    }

    @Test
    void testExternalMessageIdIsStored() throws Exception {
        final PushDeviceRegistrationEntity device = device();
        device.setPlatform(Platform.APNS);
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of(device));
        when(configuration.isMessageStorageEnabled()).thenReturn(true);
        when(pushMessageDAO.storePushMessageObject(any(PushMessage.class), any())).thenReturn(new PushMessageEntity());
        final PushMessage message = message("ext-1");

        tested.sendPushMessage(APP_ID, Mode.SYNCHRONOUS, List.of(message));

        verify(pushMessageDAO).storePushMessageObject(message, device.getId());
    }

    @Test
    void testAsynchronousHasNoMessages() throws Exception {
        when(pushDeviceRepository.findByUserIdAndAppCredentialsId("user", 1L)).thenReturn(List.of());

        final Object result = tested.sendPushMessage(APP_ID, Mode.ASYNCHRONOUS, List.of(message("ext-1")));

        assertFalse(result instanceof PushMessageSendResult);
    }

    private static DeviceResult sentDevice(final MobilePlatform platform) {
        return DeviceResult.builder().platform(platform).status(MessageStatus.SENT).build();
    }

    private static DeviceResult failedDevice(final MobilePlatform platform, final MessageErrorSource source, final String code) {
        return DeviceResult.builder()
                .platform(platform)
                .status(MessageStatus.FAILED)
                .error(PushMessageError.builder().source(source).code(code).build())
                .build();
    }

    private static PushDeviceRegistrationEntity device(final Long id) {
        final PushDeviceRegistrationEntity device = device();
        device.setId(id);
        device.setPushToken("token-" + id);
        return device;
    }

    private static PushDeviceRegistrationEntity device() {
        final PushDeviceRegistrationEntity device = new PushDeviceRegistrationEntity();
        device.setPlatform(Platform.FCM);
        device.setPushToken("token");
        device.setActive(true);
        return device;
    }

    private static PushMessage message(final String externalMessageId) {
        final PushMessageBody body = new PushMessageBody();
        body.setTitle("title");
        body.setBody("body");
        final PushMessage message = new PushMessage();
        message.setExternalMessageId(externalMessageId);
        message.setUserId("user");
        message.setBody(body);
        return message;
    }
}

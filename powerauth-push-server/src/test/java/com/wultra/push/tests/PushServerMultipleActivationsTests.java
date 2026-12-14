/*
 * Copyright 2019 Wultra s.r.o.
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

package com.wultra.push.tests;

import com.github.benmanes.caffeine.cache.LoadingCache;
import com.wultra.push.api.PowerAuthTestClient;
import com.wultra.push.client.PushServerClient;
import com.wultra.push.client.PushServerClientException;
import com.wultra.push.client.PushServerTestClientFactory;
import com.wultra.push.configuration.PushServerAppCredentialConfiguration;
import com.wultra.push.controller.MockFcmPushMessageController;
import com.wultra.push.model.entity.PushMessage;
import com.wultra.push.model.entity.PushMessageBody;
import com.wultra.push.model.enumeration.ApnsEnvironment;
import com.wultra.push.model.enumeration.FcmRegistrationType;
import com.wultra.push.model.enumeration.MobilePlatform;
import com.wultra.push.model.enumeration.Mode;
import com.wultra.push.model.request.CreateDeviceForActivationsRequest;
import com.wultra.push.model.request.CreateDeviceRequest;
import com.wultra.push.model.request.UpdateFcmRequest;
import com.wultra.push.repository.PushDeviceRepository;
import com.wultra.push.repository.model.PushDeviceRegistrationEntity;
import com.wultra.push.service.AppRelatedPushClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Class used for testing multi-activation registrations.
 *
 * @author Roman Strobl, roman.strobl@wultra.com
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@TestPropertySource(locations = "classpath:application-test-multiple-activations.properties")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ActiveProfiles("test")
class PushServerMultipleActivationsTests {

    private static final String MOCK_PUSH_TOKEN = "1234567890987654321234567890";
    private static final String MOCK_PUSH_TOKEN_2 = "9876543212345678901234567890";
    private static final String LEGACY_TOKEN = "legacy-registration-token:APA91bExample";
    private static final String MOCK_FID = "cY2FtTMGShOo4V0ZmYzmcM";

    @Autowired
    private PushDeviceRepository pushDeviceRepository;

    @LocalServerPort
    private int port;

    @Autowired
    private PushServerTestClientFactory testClientFactory;

    @Autowired
    private PushServerAppCredentialConfiguration appCredentialConfig;

    @Autowired
    private LoadingCache<String, AppRelatedPushClient> appRelatedPushClientCache;

    @MockitoSpyBean
    private MockFcmPushMessageController mockFcmPushMessageController;

    private PushServerClient pushServerClient;

    private PowerAuthTestClient powerAuthTestClient;

    @BeforeEach
    public void setUp() throws Exception {
        pushServerClient = testClientFactory.createPushServerClient("http://localhost:" + port);
        powerAuthTestClient = testClientFactory.createPowerAuthTestClient();
        appCredentialConfig.configure(powerAuthTestClient.getApplicationId());
    }

    @Test
    public void createDeviceWithMultipleActivationsTest() throws Exception {
        List<String> activationIds = new ArrayList<>();
        activationIds.add(powerAuthTestClient.getActivationId());
        activationIds.add(powerAuthTestClient.getActivationId2());
        CreateDeviceForActivationsRequest request = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request.getActivationIds().addAll(activationIds);
        boolean result = pushServerClient.createDeviceForActivations(request);
        assertTrue(result);
        pushDeviceRepository.deleteAll(pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN));
    }

    @ParameterizedTest
    @EnumSource(RegistrationEndpoint.class)
    void sendMixedFcmRegistrationsAndSwitchToFidTest(final RegistrationEndpoint endpoint) throws Exception {
        final String appId = powerAuthTestClient.getApplicationId();
        try {
            registerFcmDevice(endpoint, LEGACY_TOKEN);
            sendPushMessage(endpoint);

            registerFcmDevice(endpoint, MOCK_FID);
            sendPushMessage(endpoint);

            updateFcmRegistrationType(FcmRegistrationType.FID);
            registerFcmDevice(endpoint, MOCK_FID);
            sendPushMessage(endpoint);

            final ArgumentCaptor<JsonNode> request = ArgumentCaptor.captor();
            verify(mockFcmPushMessageController, times(3)).testSendMessage(request.capture());
            final JsonNode legacyMessage = request.getAllValues().get(0).path("message");
            assertEquals(LEGACY_TOKEN, legacyMessage.path("token").asString());
            assertFalse(legacyMessage.has("fid"));
            final JsonNode transitionalMessage = request.getAllValues().get(1).path("message");
            assertEquals(MOCK_FID, transitionalMessage.path("token").asString());
            assertFalse(transitionalMessage.has("fid"));
            final JsonNode fidMessage = request.getAllValues().get(2).path("message");
            assertEquals(MOCK_FID, fidMessage.path("fid").asString());
            assertFalse(fidMessage.has("token"));
        } finally {
            updateFcmRegistrationType(FcmRegistrationType.REGISTRATION_TOKEN);
            pushServerClient.deleteDevice(appId, LEGACY_TOKEN);
            pushServerClient.deleteDevice(appId, MOCK_FID);
        }
    }

    private void updateFcmRegistrationType(final FcmRegistrationType registrationType) throws Exception {
        final String appId = powerAuthTestClient.getApplicationId();
        final UpdateFcmRequest request = UpdateFcmRequest.builder()
                .appId(appId)
                .projectId("test-project")
                .privateKeyBase64(Base64.getEncoder().encodeToString(new byte[128]))
                .registrationType(registrationType)
                .build();
        assertEquals("OK", pushServerClient.updateFcm(request).getStatus());
        // Wait for the asynchronous refresh before clearing the cache to simulate a restart.
        appRelatedPushClientCache.refresh(appId).get(10, TimeUnit.SECONDS);
        appRelatedPushClientCache.invalidate(appId);
    }

    private void sendPushMessage(final RegistrationEndpoint endpoint) throws PushServerClientException {
        final PushMessageBody body = new PushMessageBody();
        body.setTitle("FCM migration");
        final PushMessage pushMessage = new PushMessage();
        pushMessage.setBody(body);
        pushMessage.setUserId(PushServerTestClientFactory.TEST_USER_ID);
        pushMessage.setActivationId(switch (endpoint) {
            case SINGLE -> powerAuthTestClient.getActivationId();
            case MULTIPLE -> powerAuthTestClient.getActivationId2();
        });

        final var response = pushServerClient.sendPushMessage(powerAuthTestClient.getApplicationId(), Mode.SYNCHRONOUS, pushMessage);
        assertEquals("OK", response.getStatus());
        assertEquals(1, response.getResponseObject().getFcm().getSent());
    }

    private void registerFcmDevice(final RegistrationEndpoint endpoint, final String token) throws PushServerClientException {
        final String appId = powerAuthTestClient.getApplicationId();
        final String activationId = powerAuthTestClient.getActivationId();
        final boolean registered = switch (endpoint) {
            case SINGLE -> pushServerClient.createDevice(CreateDeviceRequest.builder()
                    .appId(appId)
                    .platform(MobilePlatform.FCM)
                    .token(token)
                    .activationId(activationId)
                    .build());
            case MULTIPLE -> pushServerClient.createDeviceForActivations(CreateDeviceForActivationsRequest.builder()
                    .appId(appId)
                    .platform(MobilePlatform.FCM)
                    .token(token)
                    .activationIds(List.of(activationId, powerAuthTestClient.getActivationId2()))
                    .build());
        };
        assertTrue(registered);
    }

    private enum RegistrationEndpoint {
        SINGLE, MULTIPLE
    }

    @Test
    public void createDeviceWithMultipleActivationsInvalidTest() {
        CreateDeviceForActivationsRequest request = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        assertThrows(PushServerClientException.class, () ->
                pushServerClient.createDeviceForActivations(request));
    }

    @Test
    public void createDeviceSameActivationsSamePushTokenUpdatesTest() throws PushServerClientException {
        List<String> activationIds = new ArrayList<>();
        activationIds.add(powerAuthTestClient.getActivationId());
        activationIds.add(powerAuthTestClient.getActivationId2());
        // This test tests refresh of a device registration
        CreateDeviceForActivationsRequest request = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request.getActivationIds().addAll(activationIds);
        boolean actual = pushServerClient.createDeviceForActivations(request);
        assertTrue(actual);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(2, devices.size());
        Set<Long> rowIds = new HashSet<>();
        devices.forEach(device -> rowIds.add(device.getId()));
        boolean actual2 = pushServerClient.createDeviceForActivations(request);
        assertTrue(actual2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(2, devices2.size());
        Set<Long> rowIds2 = new HashSet<>();
        devices2.forEach(device -> rowIds2.add(device.getId()));
        assertEquals(rowIds, rowIds2);
        pushDeviceRepository.deleteAll(pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN));
    }

    @Test
    public void createDeviceSameActivationsDifferentPushTokenUpdatesTest() throws PushServerClientException {
        List<String> activationIds = new ArrayList<>();
        activationIds.add(powerAuthTestClient.getActivationId());
        activationIds.add(powerAuthTestClient.getActivationId2());
        // This test tests refresh of a device registration
        CreateDeviceForActivationsRequest request = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request.getActivationIds().addAll(activationIds);
        boolean actual = pushServerClient.createDeviceForActivations(request);
        assertTrue(actual);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(2, devices.size());
        Set<Long> rowIds = new HashSet<>();
        devices.forEach(device -> rowIds.add(device.getId()));
        CreateDeviceForActivationsRequest request2 = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN_2)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request2.getActivationIds().addAll(activationIds);
        boolean actual2 = pushServerClient.createDeviceForActivations(request2);
        assertTrue(actual2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN_2);
        assertEquals(2, devices2.size());
        Set<Long> rowIds2 = new HashSet<>();
        devices2.forEach(device -> rowIds2.add(device.getId()));
        assertEquals(rowIds, rowIds2);
        pushDeviceRepository.deleteAll(pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN_2));
    }

    @Test
    public void createDeviceDifferentTwoActivationsSamePushTokenUpdatesTest() throws PushServerClientException {
        List<String> activationIds = new ArrayList<>();
        activationIds.add(powerAuthTestClient.getActivationId());
        activationIds.add(powerAuthTestClient.getActivationId2());
        // This test tests refresh of a device registration
        CreateDeviceForActivationsRequest request = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request.getActivationIds().addAll(activationIds);
        boolean actual = pushServerClient.createDeviceForActivations(request);
        assertTrue(actual);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(2, devices.size());
        Set<Long> rowIds = new HashSet<>();
        devices.forEach(device -> rowIds.add(device.getId()));
        List<String> activationIds2 = new ArrayList<>();
        activationIds2.add(powerAuthTestClient.getActivationId3());
        activationIds2.add(powerAuthTestClient.getActivationId4());
        CreateDeviceForActivationsRequest request2 = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request2.getActivationIds().addAll(activationIds2);
        boolean actual2 = pushServerClient.createDeviceForActivations(request2);
        assertTrue(actual2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(2, devices2.size());
        Set<Long> rowIds2 = new HashSet<>();
        devices2.forEach(device -> rowIds2.add(device.getId()));
        // Row IDs do not match, because the activations are different
        assertNotEquals(rowIds, rowIds2);
        pushDeviceRepository.deleteAll(pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN));
    }

    @Test
    public void createDeviceDifferentActivationSamePushTokenUpdatesTest() throws PushServerClientException {
        List<String> activationIds = new ArrayList<>();
        activationIds.add(powerAuthTestClient.getActivationId());
        activationIds.add(powerAuthTestClient.getActivationId2());
        // This test tests refresh of a device registration
        CreateDeviceForActivationsRequest request = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request.getActivationIds().addAll(activationIds);
        boolean actual = pushServerClient.createDeviceForActivations(request);
        assertTrue(actual);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(2, devices.size());
        Set<Long> rowIds = new HashSet<>();
        devices.forEach(device -> rowIds.add(device.getId()));
        List<String> activationIds2 = new ArrayList<>();
        activationIds2.add(powerAuthTestClient.getActivationId());
        activationIds2.add(powerAuthTestClient.getActivationId4());
        CreateDeviceForActivationsRequest request2 = CreateDeviceForActivationsRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        request2.getActivationIds().addAll(activationIds2);
        boolean actual2 = pushServerClient.createDeviceForActivations(request2);
        assertTrue(actual2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(2, devices2.size());
        Set<Long> rowIds2 = new HashSet<>();
        devices2.forEach(device -> rowIds2.add(device.getId()));
        // Row IDs do not match, because the one of activations is different
        assertNotEquals(rowIds, rowIds2);
        pushDeviceRepository.deleteAll(pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN));
    }

    @Test
    public void createDeviceMixedRegistrationEndpointsTest() {
        assertThrows(PushServerClientException.class, () -> {
            List<String> activationIds = new ArrayList<>();
            activationIds.add(powerAuthTestClient.getActivationId());
            activationIds.add(powerAuthTestClient.getActivationId2());
            // This test tests refresh of a device registration
            CreateDeviceForActivationsRequest request = CreateDeviceForActivationsRequest.builder()
                    .appId(powerAuthTestClient.getApplicationId())
                    .token(MOCK_PUSH_TOKEN)
                    .platform(MobilePlatform.APNS)
                    .environment(ApnsEnvironment.DEVELOPMENT)
                    .build();
            request.getActivationIds().addAll(activationIds);
            boolean actual = pushServerClient.createDeviceForActivations(request);
            assertTrue(actual);
            List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
            assertEquals(2, devices.size());
            CreateDeviceRequest request2 = CreateDeviceRequest.builder()
                    .appId(powerAuthTestClient.getApplicationId())
                    .token(MOCK_PUSH_TOKEN)
                    .platform(MobilePlatform.APNS)
                    .environment(ApnsEnvironment.DEVELOPMENT)
                    .activationId(powerAuthTestClient.getActivationId3())
                    .build();
            pushServerClient.createDevice(request2);
        });
    }

}

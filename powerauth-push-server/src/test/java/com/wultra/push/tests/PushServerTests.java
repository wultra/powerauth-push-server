/*
 * Copyright 2016 Wultra s.r.o.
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
import com.wultra.core.rest.model.base.response.ObjectResponse;
import com.wultra.push.api.PowerAuthTestClient;
import com.wultra.push.client.PushServerClient;
import com.wultra.push.client.PushServerClientException;
import com.wultra.push.client.PushServerTestClientFactory;
import com.wultra.push.configuration.PushServerAppCredentialConfiguration;
import com.wultra.push.model.base.PagedResponse;
import com.wultra.push.model.entity.*;
import com.wultra.push.model.enumeration.ApnsEnvironment;
import com.wultra.push.model.enumeration.FcmRegistrationType;
import com.wultra.push.model.enumeration.MobilePlatform;
import com.wultra.push.model.enumeration.Mode;
import com.wultra.push.model.request.CreateDeviceForActivationsRequest;
import com.wultra.push.model.request.CreateDeviceRequest;
import com.wultra.push.model.request.GetApplicationDetailRequest;
import com.wultra.push.model.request.UpdateFcmRequest;
import com.wultra.push.model.response.*;
import com.wultra.push.repository.AppCredentialsRepository;
import com.wultra.push.repository.PushDeviceRepository;
import com.wultra.push.repository.model.AppCredentialsEntity;
import com.wultra.push.repository.model.PushDeviceRegistrationEntity;
import com.wultra.push.service.AppRelatedPushClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Class used for testing client-server methods
 * All tests cover each method from {@link PushServerClient}.
 * Methods are named with suffix "Test" and are just compared with expected server responses.
 * Using in memory H2 create/drop database.
 *
 * @author Martin Tupy, martin.tupy.work@gmail.com
 * @author Roman Strobl, roman.strobl@wultra.com
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@TestPropertySource(locations = "classpath:application-test.properties")
@ActiveProfiles("test")
@Sql(scripts = "classpath:/sql/batch-init-h2.sql")
@AutoConfigureTestRestTemplate
class PushServerTests {

    private static final String MOCK_PUSH_TOKEN = "1234567890987654321234567890";
    private static final String MOCK_PUSH_TOKEN_2 = "9876543212345678901234567890";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private PushDeviceRepository pushDeviceRepository;

    @Autowired
    private PushServerTestClientFactory testClientFactory;

    @Autowired
    private PushServerAppCredentialConfiguration appCredentialConfig;

    @Autowired
    private AppCredentialsRepository appCredentialsRepository;

    @Autowired
    private LoadingCache<String, AppRelatedPushClient> appRelatedPushClientCache;

    private PushServerClient pushServerClient;

    private PowerAuthTestClient powerAuthTestClient;

    @LocalServerPort
    private int port;

    @Value("${powerauth.push.service.fcm.sendMessageUrl}")
    private String fcmUrlForTests;

    @BeforeEach
    void setUp() throws Exception {
        pushServerClient = testClientFactory.createPushServerClient("http://localhost:" + port);
        powerAuthTestClient = testClientFactory.createPowerAuthTestClient();
        appCredentialConfig.configure(powerAuthTestClient.getApplicationId());
    }

    @Test
    void getServiceStatusTest() throws Exception {
        ObjectResponse<ServiceStatusResponse> actual = pushServerClient.getServiceStatus();
        String body = restTemplate.getForEntity("http://localhost:" + port + "/push/service/status", String.class).getBody();
        assertNotNull(body);
        final ObjectResponse<ServiceStatusResponse> expected = mapper.readValue(body, new TypeReference<>() {});
        assertEquals(expected.getStatus(), actual.getStatus());
        assertEquals(expected.getResponseObject().getApplicationDisplayName(), actual.getResponseObject().getApplicationDisplayName());
        assertEquals(expected.getResponseObject().getApplicationEnvironment(), actual.getResponseObject().getApplicationEnvironment());
        assertEquals(expected.getResponseObject().getApplicationName(), actual.getResponseObject().getApplicationName());
    }

    @Test
    void createDeviceWithoutActivationIDTest() {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getActivationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .build();
        assertThrows(PushServerClientException.class, () ->
            pushServerClient.createDevice(request));
    }

    @Test
    void createDeviceWithActivationIDTest() throws Exception {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean result = pushServerClient.createDevice(request);
        assertTrue(result);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices.size());
        pushDeviceRepository.deleteAll(devices);
    }

    @Test
    void deleteDeviceTest() throws Exception {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean result = pushServerClient.createDevice(request);
        assertTrue(result);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices.size());
        boolean result2 = pushServerClient.deleteDevice(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertTrue(result2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(0, devices2.size());
    }

    @Test
    void testFcmUrlConfiguredForTests() {
        assertEquals("http://localhost:" + port + "/mockfcm/message:send", fcmUrlForTests);
    }

    @Test
    void updateDeviceStatusTest() throws Exception {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.APNS)
                .environment(ApnsEnvironment.DEVELOPMENT)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean result = pushServerClient.createDevice(request);
        assertTrue(result);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices.size());
        powerAuthTestClient.blockActivation(powerAuthTestClient.getActivationId());
        boolean result2 = pushServerClient.updateDeviceStatus(powerAuthTestClient.getActivationId());
        assertTrue(result2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices2.size());
        assertFalse(devices2.get(0).getActive());
        powerAuthTestClient.unblockActivation(powerAuthTestClient.getActivationId());
        boolean result3 = pushServerClient.updateDeviceStatus(powerAuthTestClient.getActivationId());
        assertTrue(result3);
        List<PushDeviceRegistrationEntity> devices3 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices3.size());
        assertTrue(devices3.get(0).getActive());
        boolean result4 = pushServerClient.deleteDevice(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertTrue(result4);
    }

    @Test
    void sendPushMessageTest() throws Exception {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        final boolean result = pushServerClient.createDevice(request);
        assertTrue(result);

        final PushMessageAttributes attributes = new PushMessageAttributes();
        attributes.setSilent(false);
        attributes.setPersonal(true);

        final PushMessageBody pushMessageBody = new PushMessageBody();
        pushMessageBody.setTitle("Balance update");
        pushMessageBody.setBody("Your balance is now $745.00");
        pushMessageBody.setBadge(3);
        pushMessageBody.setSound("riff.wav");
        pushMessageBody.setCategory("balance-update");
        pushMessageBody.setCollapseKey("balance-update");
        pushMessageBody.setValidUntil(Instant.now());
        pushMessageBody.setExtras(Map.of("_comment", "Any custom data."));

        final PushMessage pushMessage = new PushMessage();
        pushMessage.setUserId(PushServerTestClientFactory.TEST_USER_ID);
        pushMessage.setActivationId(powerAuthTestClient.getActivationId());
        pushMessage.setAttributes(attributes);
        pushMessage.setBody(pushMessageBody);

        final ObjectResponse<PushMessageSendResult> actual = pushServerClient.sendPushMessage(powerAuthTestClient.getApplicationId(), Mode.SYNCHRONOUS, pushMessage);
        assertEquals("OK", actual.getStatus());

        final List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        pushDeviceRepository.deleteAll(devices);
    }


    @Test
    void sendPushMessageBatchTest() throws Exception {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean result = pushServerClient.createDevice(request);
        assertTrue(result);

        final PushMessageBody pushMessageBody = new PushMessageBody();
        pushMessageBody.setTitle("Balance update");
        pushMessageBody.setBody("Your balance is now $745.00");
        pushMessageBody.setBadge(3);
        pushMessageBody.setSound("riff.wav");
        pushMessageBody.setCategory("balance-update");
        pushMessageBody.setCollapseKey("balance-update");
        pushMessageBody.setValidUntil(Instant.now());
        pushMessageBody.setExtras(Map.of("_comment", "Any custom data."));

        final PushMessageAttributes attributes = new PushMessageAttributes();
        attributes.setSilent(false);
        attributes.setPersonal(true);

        final PushMessage pushMessage = new PushMessage();
        pushMessage.setUserId(PushServerTestClientFactory.TEST_USER_ID);
        pushMessage.setActivationId(powerAuthTestClient.getActivationId());
        pushMessage.setAttributes(attributes);
        pushMessage.setBody(pushMessageBody);

        final List<PushMessage> batch = List.of(pushMessage);

        final ObjectResponse<PushMessageSendResult> actual = pushServerClient.sendPushMessageBatch(powerAuthTestClient.getApplicationId(), Mode.SYNCHRONOUS, batch);
        assertEquals("OK", actual.getStatus());

        final List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        pushDeviceRepository.deleteAll(devices);
    }

    @Test
    void createCampaignTest() throws Exception {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean result = pushServerClient.createDevice(request);
        assertTrue(result);
        final ObjectResponse<CreateCampaignResponse> actual = createCampaign();
        assertEquals("OK", actual.getStatus());
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        pushDeviceRepository.deleteAll(devices);
    }

    @Test
    void deleteCampaignTest() throws Exception {
        boolean actual = pushServerClient.deleteCampaign(2L);
        assertTrue(actual);
    }

    @Test
    void getListOfCampaignsTest() throws Exception{
        ObjectResponse<ListOfCampaignsResponse> actual = pushServerClient.getListOfCampaigns(true);
        String body = restTemplate.getForEntity("http://localhost:" + port + "/push/campaign/list?all=true", String.class).getBody();
        assertNotNull(body);
        final ObjectResponse<ListOfCampaignsResponse> expected = mapper.readValue(body, new TypeReference<>() {});
        assertEquals(expected.getStatus(), actual.getStatus());
        assertTrue(actual.getResponseObject().containsAll(expected.getResponseObject()));
    }

    @Test
    void getCampaignTest() throws Exception{
        ObjectResponse<CampaignResponse> actual = pushServerClient.getCampaign(1L);
        String body = restTemplate.getForEntity("http://localhost:" + port + "/push/campaign/1/detail", String.class).getBody();
        assertNotNull(body);
        final ObjectResponse<CampaignResponse> expected = mapper.readValue(body, new TypeReference<>() {});
        assertEquals(expected.getStatus(), actual.getStatus());
        assertEquals(expected.getResponseObject(), actual.getResponseObject());
    }

    @Test
    void addUsersToCampaignTest() throws Exception {
        ListOfUsers listOfUsers = new ListOfUsers();
        listOfUsers.addAll(Arrays.asList("1234567890", "1234567891", "1234567893"));
        boolean actual = pushServerClient.addUsersToCampaign(1L, listOfUsers);
        assertTrue(actual);
    }

    @Test
    void getListOfUsersFromCampaignTest() throws Exception {
        PagedResponse<ListOfUsersFromCampaignResponse> actual = pushServerClient.getListOfUsersFromCampaign(10L, 0, 3);
        String body = restTemplate.getForEntity("http://localhost:" + port + "/push/campaign/10/user/list?page=0&size=3", String.class).getBody();
        assertNotNull(body);
        final PagedResponse<ListOfUsersFromCampaignResponse> expected = mapper.readValue(body, new TypeReference<>() {});
        assertEquals(expected.getResponseObject(), actual.getResponseObject());
        assertEquals(expected.getStatus(), actual.getStatus());
        assertEquals(expected.getPage(), actual.getPage());
    }

    @Test
    void deleteUsersFromCampaignTest() throws Exception {
        ListOfUsers listOfUsers = new ListOfUsers();
        listOfUsers.addAll(Arrays.asList("1234567890", "1234567891", "1234567893"));
        boolean actual = pushServerClient.deleteUsersFromCampaign(3L, listOfUsers);
        assertTrue(actual);
    }

    @Test
    void sendTestingCampaignTest() throws Exception {
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean result = pushServerClient.createDevice(request);
        assertTrue(result);

        final Long campaignId = createCampaign().getResponseObject().getId();
        boolean actual = pushServerClient.sendTestCampaign(campaignId, PushServerTestClientFactory.TEST_USER_ID);
        assertTrue(actual);
    }

    @Test
    void sendCampaignTest() throws Exception {
        final Long campaignId = createCampaign().getResponseObject().getId();
        boolean result = pushServerClient.sendCampaign(campaignId);
        assertTrue(result);
    }

    @Test
    void createDeviceWithMultipleActivationsTest() {
        assertThrows(PushServerClientException.class, () -> {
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
            pushServerClient.createDeviceForActivations(request);
        });
    }

    @Test
    void createDeviceSameActivationSamePushTokenUpdatesTest() throws PushServerClientException {
        // This test tests refresh of a device registration
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean actual = pushServerClient.createDevice(request);
        assertTrue(actual);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices.size());
        Long rowId = devices.get(0).getId();
        boolean actual2 = pushServerClient.createDevice(request);
        assertTrue(actual2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices2.size());
        assertEquals(rowId, devices2.get(0).getId());
        pushDeviceRepository.deleteAll(devices2);
    }

    @Test
    void createDeviceSameActivationDifferentPushTokenTest() throws PushServerClientException {
        // This test tests change of Push Token - new token has been issued by Google or Apple and the device registers for same activation
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean actual = pushServerClient.createDevice(request);
        assertTrue(actual);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        Long rowId = devices.get(0).getId();
        request.setToken(MOCK_PUSH_TOKEN_2);
        boolean actual2 = pushServerClient.createDevice(request);
        assertTrue(actual2);
        // The push token must change, however row ID stays the same
        List<PushDeviceRegistrationEntity> devices1 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN_2);
        assertEquals(0, devices1.size());
        assertEquals(1, devices2.size());
        assertEquals(rowId, devices2.get(0).getId());
        pushDeviceRepository.deleteAll(devices2);
    }

    @Test
    void createDeviceDifferentActivationSamePushTokenTest() throws PushServerClientException {
        // This test tests change of activation - user deleted the activation and created a new one, the push token is the same
        CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(powerAuthTestClient.getApplicationId())
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        boolean actual = pushServerClient.createDevice(request);
        assertTrue(actual);
        List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        Long rowId = devices.get(0).getId();
        request.setActivationId(powerAuthTestClient.getActivationId2());
        boolean actual2 = pushServerClient.createDevice(request);
        assertTrue(actual2);
        List<PushDeviceRegistrationEntity> devices2 = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(powerAuthTestClient.getApplicationId(), MOCK_PUSH_TOKEN);
        assertEquals(1, devices2.size());
        assertEquals(rowId, devices2.get(0).getId());
        pushDeviceRepository.deleteAll(devices2);
    }

    @Test
    void removeApnsTest() throws Exception {
        final String appId = "remove-apns-test-app";
        saveAllPushCredentials(appId);

        assertEquals("OK", pushServerClient.removeApns(appId).getStatus());

        final AppCredentialsEntity actual = appCredentialsRepository.findFirstByAppId(appId).orElseThrow();
        assertApnsRemoved(actual);
        assertFcmPresent(actual);
        assertHmsPresent(actual);
    }

    @Test
    void removeFcmTest() throws Exception {
        final String appId = "remove-fcm-test-app";
        saveAllPushCredentials(appId);

        assertEquals("OK", pushServerClient.removeFcm(appId).getStatus());

        final AppCredentialsEntity actual = appCredentialsRepository.findFirstByAppId(appId).orElseThrow();
        assertApnsPresent(actual);
        assertFcmRemoved(actual);
        assertHmsPresent(actual);
    }

    @Test
    void removeHmsTest() throws Exception {
        final String appId = "remove-hms-test-app";
        saveAllPushCredentials(appId);

        assertEquals("OK", pushServerClient.removeHms(appId).getStatus());

        final AppCredentialsEntity actual = appCredentialsRepository.findFirstByAppId(appId).orElseThrow();
        assertApnsPresent(actual);
        assertFcmPresent(actual);
        assertHmsRemoved(actual);
    }

    @Test
    void fcmRegistrationTypeConfigurationTest() throws Exception {
        final String appId = "fcm-registration-type-test-app";
        final AppCredentialsEntity credentials = appCredentialsRepository.findFirstByAppId(appId).orElseGet(AppCredentialsEntity::new);
        credentials.setAppId(appId);
        credentials.setFcmProjectId("test-project");
        credentials.setFcmPrivateKey(new byte[128]);
        appCredentialsRepository.save(credentials);

        assertEquals(FcmRegistrationType.REGISTRATION_TOKEN, fetchFcmRegistrationType(appId));
        assertEquals(FcmRegistrationType.REGISTRATION_TOKEN, appRelatedPushClientCache.get(appId).getFcmClient().getRegistrationType());

        assertEquals("OK", pushServerClient.updateFcm(createUpdateFcmRequest(appId, FcmRegistrationType.FID)).getStatus());
        assertEquals(FcmRegistrationType.FID, fetchFcmRegistrationType(appId));
        appRelatedPushClientCache.refresh(appId).get();
        assertEquals(FcmRegistrationType.FID, appRelatedPushClientCache.get(appId).getFcmClient().getRegistrationType());

        assertEquals("OK", pushServerClient.updateFcm(createUpdateFcmRequest(appId, null)).getStatus());
        assertEquals(FcmRegistrationType.REGISTRATION_TOKEN, fetchFcmRegistrationType(appId), "Missing registration type must mean REGISTRATION_TOKEN");

        assertEquals("OK", pushServerClient.updateFcm(createUpdateFcmRequest(appId, FcmRegistrationType.FID)).getStatus());
        assertEquals("OK", pushServerClient.updateAndroid(appId, "test-project", new byte[128]).getStatus());
        assertEquals(FcmRegistrationType.REGISTRATION_TOKEN, fetchFcmRegistrationType(appId), "Deprecated endpoint must set REGISTRATION_TOKEN");

        assertEquals("OK", pushServerClient.updateFcm(createUpdateFcmRequest(appId, FcmRegistrationType.FID)).getStatus());
        assertEquals("OK", pushServerClient.removeFcm(appId).getStatus());
        assertEquals(FcmRegistrationType.REGISTRATION_TOKEN, appCredentialsRepository.findFirstByAppId(appId).orElseThrow().getFcmRegistrationType(), "Removing credentials must reset the registration type to REGISTRATION_TOKEN");
    }

    @Test
    void deleteByIdAndPushTokenKeepsUpdatedRegistrationTest() throws Exception {
        final String appId = powerAuthTestClient.getApplicationId();
        final CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(appId)
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        assertTrue(pushServerClient.createDevice(request));
        final PushDeviceRegistrationEntity device = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(appId, MOCK_PUSH_TOKEN).get(0);

        pushDeviceRepository.deleteByIdAndPushToken(device.getId(), "old-token");
        assertTrue(pushDeviceRepository.findById(device.getId()).isPresent(), "Registration with a different token must be kept");

        pushDeviceRepository.deleteByIdAndPushToken(device.getId(), MOCK_PUSH_TOKEN);
        assertFalse(pushDeviceRepository.findById(device.getId()).isPresent());
    }

    @Test
    void updateFcmUnknownRegistrationTypeTest() {
        final String appId = powerAuthTestClient.getApplicationId();
        final String body = """
                {"requestObject": {"appId": "%s", "projectId": "test-project", "privateKeyBase64": "%s", "registrationType": "UNKNOWN"}}
                """.formatted(appId, Base64.getEncoder().encodeToString(new byte[128]));
        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        final ResponseEntity<String> response = restTemplate.exchange("http://localhost:" + port + "/admin/app/fcm", HttpMethod.PUT, new HttpEntity<>(body, headers), String.class);

        assertFalse(response.getStatusCode().is2xxSuccessful());
        assertEquals(FcmRegistrationType.REGISTRATION_TOKEN, appCredentialsRepository.findFirstByAppId(appId).orElseThrow().getFcmRegistrationType());
    }

    @Test
    void switchFcmRegistrationTypeKeepsDevicesTest() throws Exception {
        final String appId = powerAuthTestClient.getApplicationId();
        final CreateDeviceRequest request = CreateDeviceRequest.builder()
                .appId(appId)
                .token(MOCK_PUSH_TOKEN)
                .platform(MobilePlatform.FCM)
                .activationId(powerAuthTestClient.getActivationId())
                .build();
        assertTrue(pushServerClient.createDevice(request));

        try {
            assertEquals("OK", pushServerClient.updateFcm(createUpdateFcmRequest(appId, FcmRegistrationType.FID)).getStatus());

            final List<PushDeviceRegistrationEntity> devices = pushDeviceRepository.findByAppCredentialsAppIdAndPushToken(appId, MOCK_PUSH_TOKEN);
            assertEquals(1, devices.size());
            pushDeviceRepository.deleteAll(devices);
        } finally {
            pushServerClient.updateFcm(createUpdateFcmRequest(appId, FcmRegistrationType.REGISTRATION_TOKEN));
        }
    }

    private FcmRegistrationType fetchFcmRegistrationType(final String appId) throws PushServerClientException {
        final GetApplicationDetailRequest request = new GetApplicationDetailRequest(appId);
        request.setIncludeFcm(true);
        return pushServerClient.getApplicationDetail(request).getResponseObject().getFcmRegistrationType();
    }

    private static UpdateFcmRequest createUpdateFcmRequest(final String appId, final FcmRegistrationType registrationType) {
        return UpdateFcmRequest.builder()
                .appId(appId)
                .projectId("test-project")
                .privateKeyBase64(Base64.getEncoder().encodeToString(new byte[128]))
                .registrationType(registrationType)
                .build();
    }

    private void saveAllPushCredentials(final String appId) {
        final AppCredentialsEntity credentials = appCredentialsRepository.findFirstByAppId(appId).orElseGet(AppCredentialsEntity::new);
        credentials.setAppId(appId);
        credentials.setApnsBundle("test-bundle");
        credentials.setApnsPrivateKey(new byte[32]);
        credentials.setApnsKeyId("test-key");
        credentials.setApnsTeamId("test-team-id");
        credentials.setApnsEnvironment("development");
        credentials.setFcmProjectId("test-project");
        credentials.setFcmPrivateKey(new byte[128]);
        credentials.setHmsProjectId("test-hms-project");
        credentials.setHmsClientId("test-hms-client");
        credentials.setHmsClientSecret("test-hms-secret");
        appCredentialsRepository.save(credentials);
    }

    private static void assertApnsPresent(final AppCredentialsEntity actual) {
        assertEquals("test-bundle", actual.getApnsBundle());
        assertArrayEquals(new byte[32], actual.getApnsPrivateKey());
        assertEquals("test-key", actual.getApnsKeyId());
        assertEquals("test-team-id", actual.getApnsTeamId());
        assertEquals("development", actual.getApnsEnvironment());
    }

    private static void assertApnsRemoved(final AppCredentialsEntity actual) {
        assertNull(actual.getApnsBundle());
        assertNull(actual.getApnsPrivateKey());
        assertNull(actual.getApnsKeyId());
        assertNull(actual.getApnsTeamId());
        assertNull(actual.getApnsEnvironment());
    }

    private static void assertFcmPresent(final AppCredentialsEntity actual) {
        assertEquals("test-project", actual.getFcmProjectId());
        assertArrayEquals(new byte[128], actual.getFcmPrivateKey());
    }

    private static void assertFcmRemoved(final AppCredentialsEntity actual) {
        assertNull(actual.getFcmProjectId());
        assertNull(actual.getFcmPrivateKey());
    }

    private static void assertHmsPresent(final AppCredentialsEntity actual) {
        assertEquals("test-hms-project", actual.getHmsProjectId());
        assertEquals("test-hms-client", actual.getHmsClientId());
        assertEquals("test-hms-secret", actual.getHmsClientSecret());
    }

    private static void assertHmsRemoved(final AppCredentialsEntity actual) {
        assertNull(actual.getHmsProjectId());
        assertNull(actual.getHmsClientId());
        assertNull(actual.getHmsClientSecret());
    }

    private ObjectResponse<CreateCampaignResponse> createCampaign() throws Exception {
        final Map<String, Object> extras = new HashMap<>();
        extras.put("_comment", "Any custom data.");

        final PushMessageBody pushMessageBody = new PushMessageBody();
        pushMessageBody.setTitle("Balance update");
        pushMessageBody.setBody("Your balance is now $745.00");
        pushMessageBody.setBadge(3);
        pushMessageBody.setSound("riff.wav");
        pushMessageBody.setCategory("balance-update");
        pushMessageBody.setCollapseKey("balance-update");
        pushMessageBody.setValidUntil(Instant.now());
        pushMessageBody.setExtras(extras);
        return pushServerClient.createCampaign(powerAuthTestClient.getApplicationId(), pushMessageBody);
    }

}

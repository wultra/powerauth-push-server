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

import com.wultra.push.configuration.PushServiceConfiguration;
import com.wultra.push.errorhandling.exceptions.PushServerException;
import com.wultra.push.model.enumeration.ApnsEnvironment;
import com.wultra.push.repository.AppCredentialsRepository;
import com.wultra.push.repository.model.AppCredentialsEntity;
import com.wultra.push.service.fcm.FcmClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Test for {@link AppRelatedPushClientCacheLoader}.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@ExtendWith(MockitoExtension.class)
class AppRelatedPushClientCacheLoaderTest {

    private static final String APP_ID = "mobile-app";

    @Mock
    private AppCredentialsRepository appCredentialsRepository;

    @Mock
    private PushSendingWorker pushSendingWorker;

    @Mock
    private PushServiceConfiguration configuration;

    @Mock
    private FcmClient fcmClient;

    @InjectMocks
    private AppRelatedPushClientCacheLoader tested;

    @Test
    void testLoad_invalidApnsCredentials_fcmClientCreated() throws Exception {
        final AppCredentialsEntity credentials = new AppCredentialsEntity();
        credentials.setAppId(APP_ID);
        credentials.setApnsPrivateKey("invalid".getBytes());
        credentials.setFcmPrivateKey("key".getBytes());
        when(appCredentialsRepository.findFirstByAppId(APP_ID)).thenReturn(Optional.of(credentials));
        when(pushSendingWorker.prepareApnsClient(any(), any(ApnsEnvironment.class))).thenThrow(new PushServerException("Invalid APNs key"));
        when(pushSendingWorker.prepareFcmClient(credentials)).thenReturn(fcmClient);

        final AppRelatedPushClient result = tested.load(APP_ID);

        assertNotNull(result);
        assertNull(result.getApnsClientProduction());
        assertNull(result.getApnsClientDevelopment());
        assertNotNull(result.getFcmClient());
    }

    @Test
    void testReload_fcmClientMissingAndCredentialsUnchanged_fcmClientCreated() throws Exception {
        final AppCredentialsEntity credentials = new AppCredentialsEntity();
        credentials.setAppId(APP_ID);
        credentials.setFcmPrivateKey("key".getBytes());
        credentials.setTimestampLastUpdated(LocalDateTime.now());
        final AppRelatedPushClient cached = new AppRelatedPushClient();
        cached.setAppCredentials(credentials);
        when(appCredentialsRepository.findFirstByAppId(APP_ID)).thenReturn(Optional.of(credentials));
        when(pushSendingWorker.prepareFcmClient(credentials)).thenReturn(fcmClient);

        final AppRelatedPushClient result = tested.reload(APP_ID, cached);

        assertNotNull(result.getFcmClient());
    }

    @Test
    void testReload_allClientsPresentAndCredentialsUnchanged_cachedClientKept() throws Exception {
        final AppCredentialsEntity credentials = new AppCredentialsEntity();
        credentials.setAppId(APP_ID);
        credentials.setFcmPrivateKey("key".getBytes());
        credentials.setTimestampLastUpdated(LocalDateTime.now());
        final AppRelatedPushClient cached = new AppRelatedPushClient();
        cached.setAppCredentials(credentials);
        cached.setFcmClient(fcmClient);
        when(appCredentialsRepository.findFirstByAppId(APP_ID)).thenReturn(Optional.of(credentials));

        final AppRelatedPushClient result = tested.reload(APP_ID, cached);

        assertSame(cached, result);
    }

}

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

import com.github.benmanes.caffeine.cache.CacheLoader;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.wultra.push.model.request.UpdateFcmRequest;
import com.wultra.push.repository.AppCredentialsRepository;
import com.wultra.push.repository.model.AppCredentialsEntity;
import com.wultra.push.service.http.HttpCustomizationService;
import com.wultra.security.powerauth.client.v4.PowerAuthClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Test for {@link AdministrationService}.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@ExtendWith(MockitoExtension.class)
class AdministrationServiceTest {

    private static final String APP_ID = "mobile-app";

    @Mock
    private PowerAuthClient powerAuthClient;

    @Mock
    private AppCredentialsRepository appCredentialsRepository;

    @Mock
    private LoadingCache<String, AppRelatedPushClient> appRelatedPushClientCache;

    @Mock
    private HttpCustomizationService httpCustomizationService;

    @InjectMocks
    private AdministrationService tested;

    @BeforeEach
    void setUp() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    /**
     * The cache must be evicted, not refreshed. A refresh requested while another one is in progress
     * joins it and keeps its result, which may reflect an intermediate state of the credentials.
     */
    @Test
    void testUpdateFcmAppCredentials_cacheEvictedAfterCommit() throws Exception {
        mockFcmUpdate();

        tested.updateFcmAppCredentials(fcmRequest());

        verifyNoInteractions(appRelatedPushClientCache);
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(appRelatedPushClientCache).invalidate(APP_ID);
    }

    /**
     * Reproduces the update of another provider while the refresh caused by a previous update is still running.
     * The refresh would join the running one and keep the intermediate state of the credentials.
     */
    @Test
    void testUpdateFcmAppCredentials_refreshInProgress_cacheReflectsFinalState() throws Exception {
        final AtomicReference<String> storedState = new AtomicReference<>("apns");
        final CountDownLatch reloadStarted = new CountDownLatch(1);
        final CountDownLatch reloadMayFinish = new CountDownLatch(1);
        final LoadingCache<String, AppRelatedPushClient> cache = Caffeine.newBuilder()
                .refreshAfterWrite(Duration.ofMinutes(5))
                .build(new CacheLoader<>() {

                    @Override
                    public AppRelatedPushClient load(final String appId) {
                        return clientWithFcmProject(storedState.get());
                    }

                    @Override
                    public AppRelatedPushClient reload(final String appId, final AppRelatedPushClient oldValue) throws Exception {
                        final String state = storedState.get();
                        reloadStarted.countDown();
                        assertTrue(reloadMayFinish.await(5, TimeUnit.SECONDS));
                        return clientWithFcmProject(state);
                    }
                });
        final AdministrationService service = new AdministrationService(powerAuthClient, appCredentialsRepository, cache, httpCustomizationService);
        cache.get(APP_ID);

        // the refresh triggered by the first update reads the intermediate state and is still running
        final CompletableFuture<AppRelatedPushClient> refresh = cache.refresh(APP_ID);
        assertTrue(reloadStarted.await(5, TimeUnit.SECONDS));

        storedState.set("apns+fcm");
        mockFcmUpdate();
        service.updateFcmAppCredentials(fcmRequest());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        reloadMayFinish.countDown();
        refresh.get(5, TimeUnit.SECONDS);

        assertEquals("apns+fcm", cache.get(APP_ID).getAppCredentials().getFcmProjectId());
    }

    private void mockFcmUpdate() {
        final AppCredentialsEntity entity = new AppCredentialsEntity();
        entity.setAppId(APP_ID);
        when(appCredentialsRepository.findFirstByAppId(APP_ID)).thenReturn(Optional.of(entity));
    }

    private static UpdateFcmRequest fcmRequest() {
        final UpdateFcmRequest request = new UpdateFcmRequest();
        request.setAppId(APP_ID);
        request.setProjectId("projectId");
        request.setPrivateKeyBase64(Base64.getEncoder().encodeToString("key".getBytes()));
        return request;
    }

    private static AppRelatedPushClient clientWithFcmProject(final String projectId) {
        final AppCredentialsEntity credentials = new AppCredentialsEntity();
        credentials.setFcmProjectId(projectId);
        final AppRelatedPushClient client = new AppRelatedPushClient();
        client.setAppCredentials(credentials);
        return client;
    }

}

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

package com.wultra.push.service;

import com.eatthepath.pushy.apns.ApnsClient;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.wultra.push.configuration.PushServiceConfiguration;
import com.wultra.push.errorhandling.exceptions.PushServerException;
import com.wultra.push.model.entity.*;
import com.wultra.push.model.enumeration.ApnsEnvironment;
import com.wultra.push.model.enumeration.MessageErrorSource;
import com.wultra.push.model.enumeration.MessageStatus;
import com.wultra.push.model.enumeration.MobilePlatform;
import com.wultra.push.model.enumeration.Mode;
import com.wultra.push.model.enumeration.Priority;
import com.wultra.push.model.validator.PushMessageValidator;
import com.wultra.push.repository.PushDeviceRepository;
import com.wultra.push.repository.dao.PushMessageDAO;
import com.wultra.push.repository.model.AppCredentialsEntity;
import com.wultra.push.repository.model.Platform;
import com.wultra.push.repository.model.PushDeviceRegistrationEntity;
import com.wultra.push.repository.model.PushMessageEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Phaser;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Class responsible for sending push notifications to devices based on platform.
 *
 * @author Petr Dvorak, petr@wultra.com
 */
@Slf4j
@AllArgsConstructor
@Service
public class PushMessageSenderService {

    private final PushSendingWorker pushSendingWorker;
    private final PushDeviceRepository pushDeviceRepository;
    private final PushMessageDAO pushMessageDAO;
    private final LoadingCache<String, AppRelatedPushClient> appRelatedPushClientCache;
    private final PushServiceConfiguration configuration;

    private static final String ERROR_NO_DEVICE = "NO_DEVICE";
    private static final String ERROR_DEVICE_INACTIVE = "DEVICE_INACTIVE";
    private static final String ERROR_APNS_NOT_CONFIGURED = "APNS_NOT_CONFIGURED";
    private static final String ERROR_FCM_NOT_CONFIGURED = "FCM_NOT_CONFIGURED";
    private static final String ERROR_HMS_NOT_CONFIGURED = "HMS_NOT_CONFIGURED";
    private static final String ERROR_APNS_ENVIRONMENT_MISMATCH = "APNS_ENVIRONMENT_MISMATCH";
    private static final String ERROR_MESSAGE_PREPARATION = "MESSAGE_PREPARATION_FAILED";
    private static final String ERROR_UNKNOWN = "UNKNOWN";

    /**
     * Send push notifications to given application.
     *
     * @param appId App ID used for addressing push messages. Required so that appropriate APNs/FCM credentials can be obtained.
     * @param mode Specifies if the message sending should be synchronous or asynchronous.
     * @param pushMessageList List with push message objects.
     * @return Result of this batch sending. In {@link Mode#SYNCHRONOUS} mode a {@link PushMessageSendResult}
     *         that includes per-message results; in asynchronous mode only the base result without per-message results.
     * @throws PushServerException In case push message sending fails.
     */
    public BasePushMessageSendResult sendPushMessage(final String appId, final Mode mode, List<PushMessage> pushMessageList) throws PushServerException {
        final AppRelatedPushClient pushClient = prepareClients(appId);

        // Prepare synchronization primitive for parallel push message sending
        final Phaser phaser = new Phaser(1);

        // Prepare result object
        final PushMessageSendResult sendResult = new PushMessageSendResult(mode);
        final PlatformCounters apnsCounters = new PlatformCounters();
        final PlatformCounters fcmCounters = new PlatformCounters();
        final PlatformCounters hmsCounters = new PlatformCounters();
        final List<MessageDelivery> deliveries = new ArrayList<>(pushMessageList.size());

        // Send push message batch
        for (PushMessage pushMessage : pushMessageList) {

            // Validate push message before sending
            validatePushMessage(pushMessage);

            final MessageDelivery delivery = new MessageDelivery(pushMessage.getExternalMessageId(), new ConcurrentLinkedQueue<>());
            deliveries.add(delivery);

            // Fetch connected devices
            final AppCredentialsEntity appCredentials = pushClient.getAppCredentials();
            final List<PushDeviceRegistrationEntity> devices = getPushDevices(appCredentials.getId(), pushMessage.getUserId(), pushMessage.getActivationId());
            if (devices.isEmpty()) {
                delivery.addNoDevice();
            }

            // Iterate over all devices for given user
            for (final PushDeviceRegistrationEntity device : devices) {
                // Store push message, in case storing of messages is disabled null value is returned
                final PushMessageEntity pushMessageObject = storePushMessage(pushMessage, device);

                // Check if given push is not personal, or if it is, that device is in active state.
                // This avoids sending personal notifications to devices that are blocked or removed.
                final boolean isMessagePersonal = pushMessage.getAttributes() != null && pushMessage.getAttributes().getPersonal();
                final boolean isDeviceActive = device.getActive();
                if (isMessagePersonal && !isDeviceActive) {
                    failInternally(delivery, device, pushMessageObject, ERROR_DEVICE_INACTIVE);
                } else {

                    // Register phaser for synchronization
                    registerPhaserForMode(phaser, mode);

                    final SendingContext sendingContext = SendingContext.builder()
                            .mode(mode)
                            .phaser(phaser)
                            .device(device)
                            .pushMessageObject(pushMessageObject)
                            .attemptRecorder(delivery.attempts()::add)
                            .build();

                    final Platform platform = device.getPlatform();
                    try {
                        if (platform == Platform.IOS || platform == Platform.APNS) {
                            final String apnsEnvironment = resolveApnsEnvironment(device.getEnvironment(), appCredentials.getApnsEnvironment());
                            if (apnsEnvironment == null) {
                                final PushSendingCallback callback = createPushSendingCallback(sendingContext, apnsCounters, MessageErrorSource.INTERNAL);
                                logger.error("Push message cannot be sent because APNs development host is requested, however the server is in production mode. Check configuration of application property 'powerauth.push.service.apns.useDevelopment'.");
                                callback.didFinishSendingMessage(PushSendingCallback.Result.FAILED, ERROR_APNS_ENVIRONMENT_MISMATCH);
                                continue;
                            }
                            final ApnsClient apnsClient = ApnsEnvironment.PRODUCTION.getKey().equals(apnsEnvironment) ? pushClient.getApnsClientProduction() : pushClient.getApnsClientDevelopment();
                            if (apnsClient == null) {
                                logger.error("Push message cannot be sent to APNs because APNs is not configured in push server.");
                                failInternally(delivery, device, pushMessageObject, ERROR_APNS_NOT_CONFIGURED);
                                arriveAndDeregisterPhaserForMode(phaser, mode);
                                continue;
                            }
                            final PushSendingCallback callback = createPushSendingCallback(sendingContext, apnsCounters, MessageErrorSource.APNS);
                            pushSendingWorker.sendMessageToApns(apnsClient, pushMessage.getBody(), pushMessage.getAttributes(), pushMessage.getPriority(), device.getPushToken(), pushClient.getAppCredentials().getApnsBundle(), callback);
                        } else if (platform == Platform.ANDROID || platform == Platform.FCM) {
                            if (pushClient.getFcmClient() == null) {
                                logger.error("Push message cannot be sent to FCM because FCM is not configured in push server.");
                                failInternally(delivery, device, pushMessageObject, ERROR_FCM_NOT_CONFIGURED);
                                arriveAndDeregisterPhaserForMode(phaser, mode);
                                continue;
                            }
                            final String token = device.getPushToken();
                            final PushSendingCallback callback = createPushSendingCallback(sendingContext, fcmCounters, MessageErrorSource.FCM);
                            pushSendingWorker.sendMessageToFcm(pushClient.getFcmClient(), pushMessage.getBody(), pushMessage.getAttributes(), pushMessage.getPriority(), token, callback);
                        } else if (platform == Platform.HUAWEI || platform == Platform.HMS) {
                            if (pushClient.getHmsClient() == null) {
                                logger.error("Push message cannot be sent to HMS because HMS is not configured in push server.");
                                failInternally(delivery, device, pushMessageObject, ERROR_HMS_NOT_CONFIGURED);
                                arriveAndDeregisterPhaserForMode(phaser, mode);
                                continue;
                            }
                            final String token = device.getPushToken();
                            final PushSendingCallback callback = createPushSendingCallback(sendingContext, hmsCounters, MessageErrorSource.HMS);
                            pushSendingWorker.sendMessageToHms(pushClient.getHmsClient(), pushMessage.getBody(), pushMessage.getAttributes(), pushMessage.getPriority(), token, callback);
                        }
                    } catch (RuntimeException | PushServerException e) {
                        logger.error("Push message cannot be prepared for sending: {}", e.getMessage(), e);
                        failInternally(delivery, device, pushMessageObject, ERROR_MESSAGE_PREPARATION);
                        arriveAndDeregisterPhaserForMode(phaser, mode);
                    }
                }
            }
        }
        phaser.arriveAndAwaitAdvance();
        if (mode != Mode.SYNCHRONOUS) {
            return new BasePushMessageSendResult(mode);
        }
        apnsCounters.copyTo(sendResult.getApns());
        fcmCounters.copyTo(sendResult.getFcm());
        hmsCounters.copyTo(sendResult.getHms());
        for (final MessageDelivery delivery : deliveries) {
            sendResult.getMessages().add(delivery.toResult());
        }
        return sendResult;
    }

    private PushSendingCallback createPushSendingCallback(
            final SendingContext context,
            final PlatformCounters platformCounters,
            final MessageErrorSource errorSource) {

        final PushMessageEntity pushMessageObject = context.pushMessageObject();
        final Long deviceId = context.device().getId();
        final String pushToken = context.device().getPushToken();
        return (sendingResult, errorCode, providerMessageId) -> {
            try {
                // Missing OAuth token is a local failure, FCM was never contacted
                final MessageErrorSource source = PushSendingWorker.ERROR_MISSING_TOKEN.equals(errorCode) ? MessageErrorSource.INTERNAL : errorSource;
                context.attemptRecorder().accept(new DeliveryAttempt(context.device(), sendingResult, source, errorCode, providerMessageId));
                switch (sendingResult) {
                    case OK -> {
                        platformCounters.sent().incrementAndGet();
                        updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.SENT);
                    }
                    case PENDING -> {
                        platformCounters.pending().incrementAndGet();
                        updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.PENDING);
                    }
                    case FAILED -> {
                        platformCounters.failed().incrementAndGet();
                        updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.FAILED);
                    }
                    case FAILED_DELETE -> {
                        platformCounters.failed().incrementAndGet();
                        updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.FAILED);
                        // The registration may have been updated with a new token while the message was being sent
                        pushDeviceRepository.deleteByIdAndPushToken(deviceId, pushToken);
                    }
                }
                platformCounters.total().incrementAndGet();
            } catch (Exception e) {
                logger.error("System error when sending notification: {}", e.getMessage(), e);
            } finally {
                arriveAndDeregisterPhaserForMode(context.phaser(), context.mode());
            }
        };
    }

    /**
     * Send push message content with related message attributes to provided device (platform and token) using
     * credentials for given application. Return the result in the callback.
     *
     * @param appId App ID.
     * @param platform Mobile platform (iOS, Android).
     * @param token Push message token.
     * @param pushMessageBody Push message body.
     * @param userId User to be notified by the campaign message (used for logging purpose).
     * @param deviceId Device owned by the user to be notified about the campaign message (used for logging purpose).
     * @param activationId Activation ID associated with the device (used for logging purpose).
     * @throws PushServerException In case any issue happens while sending the push message. Detailed information about
     *                             the error can be found in exception message.
     */
    public void sendCampaignMessage(String appId, Platform platform, String environment, String token, PushMessageBody pushMessageBody, String userId, Long deviceId, String activationId) throws PushServerException {
        sendCampaignMessage(appId, platform, environment, token, pushMessageBody, null, Priority.HIGH, userId, deviceId, activationId);
    }

    /**
     * Send push message content with related message attributes to provided device (platform and token) using
     * credentials for given application. Return the result in the callback.
     *
     * @param appId App ID.
     * @param platform Mobile platform (APNs, FCM, HMS).
     * @param environment APNs environment (optional).
     * @param token Push message token.
     * @param pushMessageBody Push message body.
     * @param attributes Push message attributes.
     * @param priority Push message priority.
     * @param userId User to be notified by the campaign message (used for logging purpose).
     * @param deviceId Device owned by the user to be notified about the campaign message (used for logging purpose).
     * @param activationId Activation ID associated with the device (used for logging purpose).
     * @throws PushServerException In case any issue happens while sending the push message. Detailed information about
     * the error can be found in exception message.
     */
    public void sendCampaignMessage(final String appId, final Platform platform, final String environment, final String token, final PushMessageBody pushMessageBody, final PushMessageAttributes attributes, final Priority priority, final String userId, final Long deviceId, final String activationId) throws PushServerException {
        final AppRelatedPushClient pushClient = prepareClients(appId);

        final PushMessage pushMessage = new PushMessage();
        pushMessage.setUserId(userId);
        pushMessage.setActivationId(activationId);
        pushMessage.setAttributes(attributes);
        pushMessage.setBody(pushMessageBody);

        final PushMessageEntity pushMessageObject = pushMessageDAO.storePushMessageObject(pushMessage, deviceId);

        switch (platform) {
            case IOS, APNS -> {
                final String environmentAppConfig = pushClient.getAppCredentials().getApnsEnvironment();
                final String apnsEnvironment = resolveApnsEnvironment(environment, environmentAppConfig);
                if (apnsEnvironment == null) {
                    logger.error("Push message cannot be sent because APNs development host is requested, however the server is in production mode. Check configuration of application property 'powerauth.push.service.apns.useDevelopment'.");
                    return;
                }
                final ApnsClient apnsClient = ApnsEnvironment.PRODUCTION.getKey().equals(apnsEnvironment) ? pushClient.getApnsClientProduction() : pushClient.getApnsClientDevelopment();
                pushSendingWorker.sendMessageToApns(apnsClient, pushMessageBody, attributes, priority, token, pushClient.getAppCredentials().getApnsBundle(), createPushSendingCallback(token, pushMessageObject, pushClient));
            }
            case ANDROID, FCM ->
                    pushSendingWorker.sendMessageToFcm(pushClient.getFcmClient(), pushMessageBody, attributes, priority, token, createPushSendingCallback(token, pushMessageObject, pushClient));
            case HUAWEI, HMS ->
                    pushSendingWorker.sendMessageToHms(pushClient.getHmsClient(), pushMessageBody, attributes, priority, token, createPushSendingCallback(token, pushMessageObject, pushClient));
        }
    }

    private PushSendingCallback createPushSendingCallback(final String token, final PushMessageEntity pushMessageObject, final AppRelatedPushClient pushClient) {
        return (result, errorCode, providerMessageId) -> {
            switch (result) {
                case OK -> updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.SENT);
                case PENDING -> updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.PENDING);
                case FAILED -> updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.FAILED);
                case FAILED_DELETE -> {
                    updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.FAILED);
                    pushDeviceRepository.deleteAllByAppCredentialsIdAndPushToken(pushClient.getAppCredentials().getId(), token);
                }
            }
        };
    }

    // Return list of devices related to given user or activation ID (if present). List of devices is related to particular application as well.
    private List<PushDeviceRegistrationEntity> getPushDevices(Long appCredentialsId, String userId, String activationId) throws PushServerException {
        if (userId == null || userId.isEmpty()) {
            logger.error("No userId was specified");
            throw new PushServerException("No userId was specified");
        }

        final List<PushDeviceRegistrationEntity> devices;
        if (activationId != null) { // in case the message should go to the specific device
            devices = pushDeviceRepository.findByUserIdAndAppCredentialsIdAndActivationId(userId, appCredentialsId, activationId);
        } else {
            devices = pushDeviceRepository.findByUserIdAndAppCredentialsId(userId, appCredentialsId);
        }

        if (devices.isEmpty()) {
            logger.warn("No device found for userId={}, appCredentialsId={}, activationId={}", userId, appCredentialsId, activationId);
        }

        return devices;
    }

    private AppRelatedPushClient prepareClients(String appId) throws PushServerException {
        final AppRelatedPushClient pushClient = appRelatedPushClientCache.get(appId);
        if (pushClient == null) {
            throw new PushServerException("AppCredentials not found: " + appId);
        }
        return pushClient;
    }


    // Use validator to check there are no errors in push message
    private void validatePushMessage(PushMessage pushMessage) throws PushServerException {
        final String error = PushMessageValidator.validatePushMessage(pushMessage);
        if (error != null) {
            logger.warn(error);
            throw new PushServerException(error);
        }
    }

    // Store push message in case storing of push messages is enabled
    private PushMessageEntity storePushMessage(PushMessage pushMessage, PushDeviceRegistrationEntity device) throws PushServerException {
        if (configuration.isMessageStorageEnabled()) {
            return pushMessageDAO.storePushMessageObject(pushMessage, device.getId());
        }
        return null;
    }

    /**
     * Record a failure that happened before the provider was contacted, the stored message must not stay pending.
     * A failure to persist the status is logged and not propagated, so that the failure is always recorded in the
     * delivery and the remaining batch continues.
     */
    private void failInternally(
            final MessageDelivery delivery,
            final PushDeviceRegistrationEntity device,
            final PushMessageEntity pushMessageObject,
            final String errorCode) {

        delivery.addInternalFailure(device, errorCode);
        try {
            updateStatusAndPersist(pushMessageObject, PushMessageEntity.Status.FAILED);
        } catch (Exception e) {
            logger.error("Unable to persist failed status of the push message: {}", e.getMessage(), e);
        }
    }

    /**
     * Update push message status and persist it in case entity is not null.
     */
    private void updateStatusAndPersist(final PushMessageEntity pushMessageObject, final PushMessageEntity.Status status) {
        if (pushMessageObject != null) {
            pushMessageObject.setStatus(status);
            pushMessageDAO.save(pushMessageObject);
        }
    }

    private String resolveApnsEnvironment(final String environmentDevice, final String environmentAppConfig) {
        String environment = environmentAppConfig;
        if (environment == null) {
            environment = configuration.isApnsUseDevelopment() ? ApnsEnvironment.DEVELOPMENT.getKey() : ApnsEnvironment.PRODUCTION.getKey();
        }
        if (environmentDevice != null) {
            if (environmentDevice.equals(ApnsEnvironment.PRODUCTION.getKey()) || environment.equals(ApnsEnvironment.DEVELOPMENT.getKey())) {
                environment = environmentDevice;
            } else {
                // The case when configuration is in production mode and device is in development mode is not allowed
                environment = null;
            }
        }
        return environment;
    }

    /**
     * Arrive and deregister phaser based on the mode. For {@link Mode#SYNCHRONOUS}, the method provides deregistration. Otherwise,
     * for {@link Mode#ASYNCHRONOUS}, it is a noop method.
     *
     * @param phaser Phaser.
     * @param mode Mode.
     */
    private static void arriveAndDeregisterPhaserForMode(Phaser phaser, Mode mode) {
        if (mode == Mode.SYNCHRONOUS && phaser != null) {
            phaser.arriveAndDeregister();
        }
    }

    /**
     * Register phaser based on the mode. For {@link Mode#SYNCHRONOUS}, the method provides registration. Otherwise,
     * for {@link Mode#ASYNCHRONOUS}, it is a noop method.
     *
     * @param phaser Phaser.
     * @param mode Mode.
     */
    private static void registerPhaserForMode(Phaser phaser, Mode mode) {
        if (mode == Mode.SYNCHRONOUS && phaser != null) {
            phaser.register();
        }
    }


    /**
     * Context of sending a push message to a single device.
     *
     * @param mode Mode of sending.
     * @param phaser Phaser used to wait for all sending callbacks.
     * @param device Target device.
     * @param pushMessageObject Stored push message, {@code null} when storing of messages is disabled.
     * @param attemptRecorder Recorder of the delivery attempt result.
     */
    @Builder
    private record SendingContext(
            Mode mode,
            Phaser phaser,
            PushDeviceRegistrationEntity device,
            PushMessageEntity pushMessageObject,
            Consumer<DeliveryAttempt> attemptRecorder) {

    }

    /**
     * Thread-safe counters of a platform, updated concurrently from sending callbacks.
     *
     * @param sent Number of messages sent successfully.
     * @param failed Number of messages that failed.
     * @param pending Number of messages that remain pending.
     * @param total Number of attempted messages.
     */
    private record PlatformCounters(AtomicInteger sent, AtomicInteger failed, AtomicInteger pending, AtomicInteger total) {

        private PlatformCounters() {
            this(new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), new AtomicInteger());
        }

        private void copyTo(final PushMessageSendResult.PlatformResult result) {
            result.setSent(sent.get());
            result.setFailed(failed.get());
            result.setPending(pending.get());
            result.setTotal(total.get());
        }
    }

    /**
     * Outcome of delivering a push message to a single device, or a failure of the message without any device.
     *
     * @param deviceId Device registration ID, {@code null} when no device was found.
     * @param platform Platform of the device, {@code null} when no device was found.
     * @param result Result reported by the sending worker.
     * @param source Source of the result.
     * @param errorCode Error code, may be {@code null}.
     * @param providerMessageId Message ID assigned by the push provider, may be {@code null}.
     */
    private record DeliveryAttempt(
            Long deviceId,
            MobilePlatform platform,
            PushSendingCallback.Result result,
            MessageErrorSource source,
            String errorCode,
            String providerMessageId) {

        private DeliveryAttempt(
                final PushDeviceRegistrationEntity device,
                final PushSendingCallback.Result result,
                final MessageErrorSource source,
                final String errorCode,
                final String providerMessageId) {

            this(device.getId(), toMobilePlatform(device.getPlatform()), result, source, errorCode, providerMessageId);
        }

        private static MobilePlatform toMobilePlatform(final Platform platform) {
            return switch (platform) {
                case IOS, APNS -> MobilePlatform.APNS;
                case ANDROID, FCM -> MobilePlatform.FCM;
                case HUAWEI, HMS -> MobilePlatform.HMS;
            };
        }

        private PushMessageError toError() {
            return PushMessageError.builder()
                    .source(source)
                    .code(Objects.requireNonNullElse(errorCode, ERROR_UNKNOWN))
                    .build();
        }

        private DeviceResult toDeviceResult() {
            final DeviceResult.DeviceResultBuilder builder = DeviceResult.builder()
                    .platform(platform)
                    .providerMessageId(providerMessageId);
            if (result == PushSendingCallback.Result.OK) {
                return builder.status(MessageStatus.SENT).build();
            }
            return builder.status(MessageStatus.FAILED).error(toError()).build();
        }
    }

    /**
     * Delivery attempts of a single push message to all its devices. The queue is filled concurrently from
     * sending callbacks and evaluated after all callbacks have finished.
     *
     * @param externalMessageId External message ID.
     * @param attempts Delivery attempts, one per device, or a single attempt without a device when none was found.
     */
    private record MessageDelivery(String externalMessageId, Queue<DeliveryAttempt> attempts) {

        private void addNoDevice() {
            attempts.add(new DeliveryAttempt(null, null, PushSendingCallback.Result.FAILED, MessageErrorSource.INTERNAL, ERROR_NO_DEVICE, null));
        }

        private void addInternalFailure(final PushDeviceRegistrationEntity device, final String errorCode) {
            attempts.add(new DeliveryAttempt(device, PushSendingCallback.Result.FAILED, MessageErrorSource.INTERNAL, errorCode, null));
        }

        // The message is sent if at least one device accepted it, failed otherwise with the error of the first device.
        private PushMessageResult toResult() {
            final List<DeliveryAttempt> deviceAttempts = attempts.stream()
                    .filter(attempt -> attempt.platform() != null)
                    .sorted(Comparator.comparing(DeliveryAttempt::deviceId, Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
            final PushMessageResult.PushMessageResultBuilder builder = PushMessageResult.builder()
                    .externalMessageId(externalMessageId)
                    .devices(deviceAttempts.stream().map(DeliveryAttempt::toDeviceResult).toList());
            if (deviceAttempts.stream().anyMatch(attempt -> attempt.result() == PushSendingCallback.Result.OK)) {
                return builder.status(MessageStatus.SENT).build();
            }
            final PushMessageError error = Stream.concat(deviceAttempts.stream(), attempts.stream())
                    .findFirst()
                    .map(DeliveryAttempt::toError)
                    .orElseGet(() -> PushMessageError.builder().source(MessageErrorSource.INTERNAL).code(ERROR_UNKNOWN).build());
            return builder.status(MessageStatus.FAILED)
                    .error(error)
                    .build();
        }
    }
}

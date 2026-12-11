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

import com.wultra.push.model.entity.PushMessageError;
import com.wultra.push.model.entity.PushMessageResult;
import com.wultra.push.model.enumeration.MessageErrorSource;
import com.wultra.push.model.enumeration.MessageStatus;
import com.wultra.push.repository.model.PushDeviceRegistrationEntity;

import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.stream.Stream;

/**
 * Delivery attempts of a single push message to all its devices. The queue is filled concurrently from
 * sending callbacks and evaluated after all callbacks have finished.
 *
 * @param externalMessageId External message ID.
 * @param attempts Delivery attempts, one per device, or a single attempt without a device when none was found.
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
record MessageDelivery(String externalMessageId, Queue<DeliveryAttempt> attempts) {

    private static final String ERROR_NO_DEVICE = "NO_DEVICE";

    void addNoDevice() {
        attempts.add(DeliveryAttempt.builder()
                .result(PushSendingCallback.Result.FAILED)
                .source(MessageErrorSource.INTERNAL)
                .errorCode(ERROR_NO_DEVICE)
                .build());
    }

    void addInternalFailure(final PushDeviceRegistrationEntity device, final String errorCode) {
        attempts.add(DeliveryAttempt.builder()
                .deviceId(device.getId())
                .platform(device.getPlatform().toMobilePlatform())
                .result(PushSendingCallback.Result.FAILED)
                .source(MessageErrorSource.INTERNAL)
                .errorCode(errorCode)
                .build());
    }

    // The message is sent if at least one device accepted it, failed otherwise with the error of the first device.
    PushMessageResult toResult() {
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
                .orElseGet(() -> PushMessageError.builder().source(MessageErrorSource.INTERNAL).code(DeliveryAttempt.ERROR_UNKNOWN).build());
        return builder.status(MessageStatus.FAILED)
                .error(error)
                .build();
    }
}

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

import com.wultra.push.model.entity.DeviceResult;
import com.wultra.push.model.entity.PushMessageError;
import com.wultra.push.model.enumeration.MessageErrorSource;
import com.wultra.push.model.enumeration.MessageStatus;
import com.wultra.push.model.enumeration.MobilePlatform;
import lombok.Builder;

import java.util.Objects;

/**
 * Outcome of delivering a push message to a single device, or a failure of the message without any device.
 *
 * @param deviceId Device registration ID, {@code null} when no device was found.
 * @param platform Platform of the device, {@code null} when no device was found.
 * @param result Result reported by the sending worker.
 * @param source Source of the result.
 * @param errorCode Error code, may be {@code null}.
 * @param providerMessageId Message ID assigned by the push provider, may be {@code null}.
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@Builder
record DeliveryAttempt(
        Long deviceId,
        MobilePlatform platform,
        PushSendingCallback.Result result,
        MessageErrorSource source,
        String errorCode,
        String providerMessageId) {

    static final String ERROR_UNKNOWN = "UNKNOWN";

    PushMessageError toError() {
        return PushMessageError.builder()
                .source(source)
                .code(Objects.requireNonNullElse(errorCode, ERROR_UNKNOWN))
                .build();
    }

    DeviceResult toDeviceResult() {
        final DeviceResult.DeviceResultBuilder builder = DeviceResult.builder()
                .platform(platform)
                .providerMessageId(providerMessageId);
        if (result == PushSendingCallback.Result.OK) {
            return builder.status(MessageStatus.SENT).build();
        }
        return builder.status(MessageStatus.FAILED).error(toError()).build();
    }
}

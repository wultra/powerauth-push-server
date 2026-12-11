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
package com.wultra.push.model.entity;

import com.wultra.push.model.enumeration.MessageStatus;
import com.wultra.push.model.enumeration.MobilePlatform;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * Result of sending a push message to a single device.
 *
 * @param platform Platform of the device, one of {@link MobilePlatform#APNS}, {@link MobilePlatform#FCM} or {@link MobilePlatform#HMS}.
 * @param status Status of the delivery to the device.
 * @param providerMessageId Message ID assigned by the push provider, present only when the provider reported it.
 * @param error Error, present only when the status is {@link MessageStatus#FAILED}.
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@Builder
public record DeviceResult(
        @Schema(description = "Platform of the device.")
        MobilePlatform platform,
        @Schema(description = "Status of the delivery to the device.")
        MessageStatus status,
        @Schema(description = "Message ID assigned by the push provider (APNs ID, FCM message name, HMS request ID), omitted when not reported.", example = "projects/my-project/messages/0:1700000000000000%31bd1c9631bd1c96")
        String providerMessageId,
        @Schema(description = "Error, present only for the failed status.")
        PushMessageError error
) {
}

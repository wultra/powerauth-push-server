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
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.util.List;

/**
 * Result of sending a single push message.
 *
 * @param externalMessageId External message ID provided by the caller in {@link PushMessage#getExternalMessageId()}.
 * @param status Status of the message.
 * @param error Error, present only when the status is {@link MessageStatus#FAILED}. It summarizes the failure: the error of the
 *              first device in {@code devices}, or {@code NO_DEVICE} when no device was found.
 * @param devices Results of the individual devices ordered by the device registration ID, empty when no device was found.
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@Builder
public record PushMessageResult(
        @Schema(description = "External message ID provided in the request, omitted when it was not provided.", example = "msg-001")
        String externalMessageId,
        @Schema(description = "Status of the message.")
        MessageStatus status,
        @Schema(description = "Error, present only for the failed status.")
        PushMessageError error,
        @Schema(description = "Results of the individual devices, empty when no device was found for the user.")
        List<DeviceResult> devices
) {
}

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

import com.fasterxml.jackson.annotation.JsonInclude;
import com.wultra.push.model.enumeration.MessageStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * Result of sending a single push message.
 *
 * @param externalMessageId External message ID provided by the caller in {@link PushMessage#getExternalMessageId()}.
 * @param status Status of the message.
 * @param error Error, present only when the status is {@link MessageStatus#FAILED}.
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PushMessageResult(
        @Schema(description = "External message ID provided in the request, omitted when it was not provided.", example = "msg-001")
        String externalMessageId,
        @Schema(description = "Status of the message.")
        MessageStatus status,
        @Schema(description = "Error, present only for the failed status.")
        PushMessageError error
) {
}

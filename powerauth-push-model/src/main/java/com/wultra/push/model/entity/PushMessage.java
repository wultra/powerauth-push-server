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

package com.wultra.push.model.entity;

import com.wultra.push.model.enumeration.Priority;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/**
 * Class representing a single push message payload.
 *
 * @author Petr Dvorak, petr@wultra.com
 */
@Getter
@Setter
public class PushMessage {

    /**
     * External message ID, optional. Returned in the send result to identify the message.
     */
    @Schema(description = "External message ID, optional. Returned in the send result to identify the message.", maxLength = 256, example = "msg-001")
    private String externalMessageId;

    /**
     * User ID.
     */
    @Schema(description = "User ID.", example = "123")
    private String userId;

    /**
     * PowerAuth activation ID.
     */
    @Schema(description = "PowerAuth activation ID. When set, the message is sent only to the device of this activation.", format = "UUID (level 4)", maxLength = 37, example = "099e5e30-47b1-41c7-b49b-3bf28e811fca")
    private String activationId;

    /**
     * Push message priority.
     */
    @NotNull
    @Schema(description = "Push message priority.", defaultValue = "HIGH")
    private Priority priority = Priority.HIGH;

    /**
     * Push message attributes.
     */
    @Schema(description = "Push message attributes.")
    private PushMessageAttributes attributes = new PushMessageAttributes();

    /**
     * Push message body contents.
     */
    @Schema(description = "Push message body contents.")
    private PushMessageBody body;

}

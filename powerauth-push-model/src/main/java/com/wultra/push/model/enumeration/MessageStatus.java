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
package com.wultra.push.model.enumeration;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Status of a single push message in the send result.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
public enum MessageStatus {

    /**
     * The message was sent and accepted by APNs, FCM or HMS.
     */
    @JsonProperty("sent")
    SENT,

    /**
     * The message was not sent yet and remains pending.
     */
    @JsonProperty("pending")
    PENDING,

    /**
     * The message was not sent for any reason, including the case when no device was found for the user.
     */
    @JsonProperty("failed")
    FAILED

}

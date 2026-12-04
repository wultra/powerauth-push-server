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
 * Source of an error that caused a push message to fail.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
public enum MessageErrorSource {

    /**
     * Error reported by APNs.
     */
    @JsonProperty("apns")
    APNS,

    /**
     * Error reported by FCM.
     */
    @JsonProperty("fcm")
    FCM,

    /**
     * Error reported by HMS.
     */
    @JsonProperty("hms")
    HMS,

    /**
     * Error detected by the push server itself.
     */
    @JsonProperty("internal")
    INTERNAL

}

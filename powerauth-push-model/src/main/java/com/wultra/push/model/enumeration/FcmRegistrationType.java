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

/**
 * Type of FCM device identifier used by all devices of an application.
 * <p>
 * The type is configured per application and determines the target field of FCM messages.
 * Mixing both types within a single application is not supported.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
public enum FcmRegistrationType {

    /**
     * Classic FCM registration token, sent in the {@code token} field of the FCM message.
     */
    REGISTRATION_TOKEN,

    /**
     * Firebase Installation ID (FID), sent in the {@code fid} field of the FCM message.
     */
    FID

}

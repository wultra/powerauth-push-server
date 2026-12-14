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
 * Strategy for selecting the target field of FCM messages, configured per application.
 * <p>
 * Device registrations store an opaque FCM identifier, either a classic registration token or a Firebase Installation ID (FID).
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
public enum FcmRegistrationType {

    /**
     * Detect the identifier type by its format. Identifiers looking like a FID are sent in the {@code fid} field,
     * other identifiers in the {@code token} field. Allows old (registration token) and new (FID) mobile application
     * versions to run side by side.
     */
    AUTO,

    /**
     * Send all identifiers as Firebase Installation ID (FID) in the {@code fid} field of the FCM message.
     * Classic registration tokens are rejected by FCM and their registrations are deleted.
     */
    FID

}

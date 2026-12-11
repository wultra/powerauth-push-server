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

import com.wultra.push.model.enumeration.Mode;
import com.wultra.push.repository.model.PushDeviceRegistrationEntity;
import com.wultra.push.repository.model.PushMessageEntity;
import lombok.Builder;

import java.util.concurrent.Phaser;
import java.util.function.Consumer;

/**
 * Context of sending a push message to a single device.
 *
 * @param mode Mode of sending.
 * @param phaser Phaser used to wait for all sending callbacks.
 * @param device Target device.
 * @param pushMessageObject Stored push message, {@code null} when storing of messages is disabled.
 * @param attemptRecorder Recorder of the delivery attempt result.
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@Builder
record SendingContext(
        Mode mode,
        Phaser phaser,
        PushDeviceRegistrationEntity device,
        PushMessageEntity pushMessageObject,
        Consumer<DeliveryAttempt> attemptRecorder) {

}

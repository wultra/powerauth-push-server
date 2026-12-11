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

import com.wultra.push.model.entity.PushMessageSendResult;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe counters of a platform, updated concurrently from sending callbacks.
 *
 * @param sent Number of messages sent successfully.
 * @param failed Number of messages that failed.
 * @param pending Number of messages that remain pending.
 * @param total Number of attempted messages.
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
record PlatformCounters(AtomicInteger sent, AtomicInteger failed, AtomicInteger pending, AtomicInteger total) {

    PlatformCounters() {
        this(new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), new AtomicInteger());
    }

    void copyTo(final PushMessageSendResult.PlatformResult result) {
        result.setSent(sent.get());
        result.setFailed(failed.get());
        result.setPending(pending.get());
        result.setTotal(total.get());
    }
}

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
package com.wultra.push.model.validator;

import com.wultra.push.model.entity.PushMessage;
import com.wultra.push.model.entity.PushMessageBody;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Test for {@link PushMessageValidator}.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
class PushMessageValidatorTest {

    @Test
    void testExternalMessageIdIsOptional() {
        assertNull(PushMessageValidator.validatePushMessage(message(null)));
    }

    @Test
    void testExternalMessageIdAtMaxLength() {
        assertNull(PushMessageValidator.validatePushMessage(message("a".repeat(PushMessageValidator.EXTERNAL_MESSAGE_ID_MAX_LENGTH))));
    }

    @Test
    void testExternalMessageIdTooLong() {
        final String error = PushMessageValidator.validatePushMessage(message("a".repeat(PushMessageValidator.EXTERNAL_MESSAGE_ID_MAX_LENGTH + 1)));

        assertEquals("External message ID must not be longer than 256 characters.", error);
    }

    private static PushMessage message(final String externalMessageId) {
        final PushMessage message = new PushMessage();
        message.setUserId("user");
        message.setBody(new PushMessageBody());
        message.setExternalMessageId(externalMessageId);
        return message;
    }
}

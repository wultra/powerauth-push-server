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
import com.wultra.push.model.enumeration.MessageErrorSource;
import com.wultra.push.model.enumeration.MessageStatus;
import com.wultra.push.model.enumeration.MobilePlatform;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test for {@link PushMessageSendResult}.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
class PushMessageSendResultTest {

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .changeDefaultPropertyInclusion(value -> JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.USE_DEFAULTS))
            .build();

    @Test
    void testMessagesSerialization() {
        final PushMessageSendResult result = new PushMessageSendResult();
        result.getMessages().add(PushMessageResult.builder().externalMessageId("a").status(MessageStatus.SENT).build());
        result.getMessages().add(PushMessageResult.builder().externalMessageId("b").status(MessageStatus.FAILED).error(PushMessageError.builder().source(MessageErrorSource.APNS).code("BadDeviceToken").build()).build());

        final JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(result));

        assertEquals(0, json.get("apns").get("sent").asInt());
        final JsonNode messages = json.get("messages");
        assertEquals("sent", messages.get(0).get("status").asString());
        assertFalse(messages.get(0).has("error"));
        assertEquals("failed", messages.get(1).get("status").asString());
        assertEquals("apns", messages.get(1).get("error").get("source").asString());
        assertEquals("BadDeviceToken", messages.get(1).get("error").get("code").asString());
    }

    @Test
    void testDevicesSerialization() {
        final PushMessageError error = PushMessageError.builder().source(MessageErrorSource.APNS).code("BadDeviceToken").build();
        final PushMessageSendResult result = new PushMessageSendResult();
        result.getMessages().add(PushMessageResult.builder()
                .externalMessageId("a")
                .status(MessageStatus.SENT)
                .devices(List.of(DeviceResult.builder().platform(MobilePlatform.FCM).status(MessageStatus.SENT).providerMessageId("fcm-id").build()))
                .build());
        result.getMessages().add(PushMessageResult.builder()
                .externalMessageId("b")
                .status(MessageStatus.FAILED)
                .error(error)
                .devices(List.of(DeviceResult.builder().platform(MobilePlatform.APNS).status(MessageStatus.FAILED).error(error).build()))
                .build());

        final JsonNode messages = objectMapper.readTree(objectMapper.writeValueAsString(result)).get("messages");

        final JsonNode sentDevice = messages.get(0).get("devices").get(0);
        assertEquals("fcm", sentDevice.get("platform").asString());
        assertEquals("sent", sentDevice.get("status").asString());
        assertEquals("fcm-id", sentDevice.get("providerMessageId").asString());
        assertFalse(sentDevice.has("error"));

        final JsonNode failedDevice = messages.get(1).get("devices").get(0);
        assertEquals("apns", failedDevice.get("platform").asString());
        assertEquals("failed", failedDevice.get("status").asString());
        assertFalse(failedDevice.has("providerMessageId"));
        assertEquals("apns", failedDevice.get("error").get("source").asString());
        assertEquals("BadDeviceToken", failedDevice.get("error").get("code").asString());
    }

    @Test
    void testExternalMessageIdDeserialization() {
        final PushMessage message = objectMapper.readValue("""
                {"externalMessageId":"x","userId":"u"}
                """, PushMessage.class);

        assertEquals("x", message.getExternalMessageId());
    }
}

/*
 * Copyright 2019 Wultra s.r.o.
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
package com.wultra.push.controller;

import com.wultra.push.service.fcm.model.FcmSuccessResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.security.SecureRandom;

/**
 * Push message controller for testing push message delivery.
 *
 * @author Roman Strobl, roman.strobl@wultra.com
 */
@RestController
@Profile("test")
public class MockFcmPushMessageController {

    /**
     * Accepts an FCM send request and returns a simulated success.
     * @param request FCM request JSON, available for test assertions.
     * @return Simulated FCM message resource name.
     */
    @PostMapping("/mockfcm/message:send")
    public FcmSuccessResponse testSendMessage(@RequestBody final JsonNode request) {
        FcmSuccessResponse response = new FcmSuccessResponse();
        response.setName("projects/test-project/messages/" + new SecureRandom().nextInt(1000000));
        return response;
    }
}

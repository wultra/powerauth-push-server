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
package com.wultra.push.service.fcm;

import com.google.firebase.messaging.MessagingErrorCode;
import com.wultra.core.rest.client.base.RestClientException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests of {@link FcmModelConverter}.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
class FcmModelConverterTest {

    private final FcmModelConverter tested = new FcmModelConverter();

    @Test
    void testErrorNameFromFcmDetails() {
        final RestClientException exception = exception("""
                {"error": {"status": "INVALID_ARGUMENT", "details": [
                  {"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": "UNREGISTERED"}]}}""");

        assertEquals("UNREGISTERED", tested.convertExceptionToErrorName(exception));
        assertEquals(MessagingErrorCode.UNREGISTERED, tested.convertExceptionToErrorCode(exception));
    }

    @Test
    void testErrorNamePreservesUnmappedFcmCode() {
        final RestClientException exception = exception("""
                {"error": {"status": "INVALID_ARGUMENT", "details": [
                  {"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": "APNS_AUTH_ERROR"}]}}""");

        assertEquals("APNS_AUTH_ERROR", tested.convertExceptionToErrorName(exception));
        assertEquals(MessagingErrorCode.THIRD_PARTY_AUTH_ERROR, tested.convertExceptionToErrorCode(exception));
    }

    @Test
    void testErrorNameFromTopLevelStatus() {
        final RestClientException exception = exception("""
                {"error": {"status": "PERMISSION_DENIED", "message": "denied"}}""");

        assertEquals("PERMISSION_DENIED", tested.convertExceptionToErrorName(exception));
        assertEquals(MessagingErrorCode.INTERNAL, tested.convertExceptionToErrorCode(exception));
    }

    @Test
    void testErrorNameWithoutErrorInformation() {
        final RestClientException exception = exception("{}");

        assertEquals("INTERNAL", tested.convertExceptionToErrorName(exception));
    }

    private static RestClientException exception(final String response) {
        return new RestClientException("FCM error", HttpStatus.FORBIDDEN, response, null);
    }
}

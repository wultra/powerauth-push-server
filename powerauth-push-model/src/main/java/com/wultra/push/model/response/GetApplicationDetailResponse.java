/*
 * Copyright 2018 Wultra s.r.o.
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
package com.wultra.push.model.response;

import com.wultra.push.model.entity.PushServerApplication;
import com.wultra.push.model.enumeration.ApnsEnvironment;
import com.wultra.push.model.enumeration.FcmRegistrationType;
import lombok.Data;

/**
 * Get application credentials entity detail response.
 *
 * @author Roman Strobl, roman.strobl@wultra.com
 */
@Data
public class GetApplicationDetailResponse {

    /**
     * Push server application.
     */
    private PushServerApplication application;

    /**
     * iOS bundle.
     */
    private String apnsBundle;

    /**
     * APNs key ID.
     */
    private String apnsKeyId;

    /**
     * Team ID.
     */
    private String apnsTeamId;

    /**
     * APNs environment.
     */
    private ApnsEnvironment apnsEnvironment;

    /**
     * FCM project ID record.
     */
    private String fcmProjectId;

    /**
     * Type of FCM device identifier.
     */
    private FcmRegistrationType fcmRegistrationType;

    /**
     * HMS project ID record.
     */
    private String hmsProjectId;

}
